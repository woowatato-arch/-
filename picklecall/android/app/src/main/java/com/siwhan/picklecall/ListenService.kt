package com.siwhan.picklecall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.PowerManager
import android.os.Build
import android.os.IBinder
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * 화면이 꺼져 있어도 마이크로 '지정이름'을 기다리는 서비스.
 * Vosk(무료·오프라인)로 말을 글자로 바꾸고, 함께 나오는 목소리 벡터로 '내 목소리'인지 확인한다.
 */
class ListenService : Service() {

    companion object {
        const val ACT_START = "start"
        const val ACT_STOP = "stop"
        const val ACT_ENROLL = "enroll"
        const val ACT_ENROLL_END = "enroll_end"
        private const val RATE = 16000

        @Volatile var alive = false
        @Volatile var ready = false
        @Volatile var enrolling = false
        @Volatile var pausedUntil = 0L
        @Volatile var lastHeard = ""
        val enrollSamples = mutableListOf<Pair<String, FloatArray?>>()

        /** 화면(WebView)으로 소식을 보내는 통로 */
        @Volatile var ui: ((JSONObject) -> Unit)? = null
        fun emit(o: JSONObject) { try { ui?.invoke(o) } catch (_: Exception) {} }

        private var model: Model? = null
        private var spkModel: SpeakerModel? = null

        fun send(ctx: Context, action: String) {
            val i = Intent(ctx, ListenService::class.java).setAction(action)
            if (action == ACT_STOP) ctx.startService(i) else ctx.startForegroundService(i)
        }
    }

    private var worker: Thread? = null
    @Volatile private var quit = false
    @Volatile private var gen = 0
    private lateinit var p: Prefs
    private var cpuLock: PowerManager.WakeLock? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    // 저음 잡음(웅웅·에어컨·차 소리) 거르는 120Hz 고역 필터 상태
    private var hx1 = 0.0; private var hx2 = 0.0; private var hy1 = 0.0; private var hy2 = 0.0
    // 지금 말하는 구간의 가장 큰 소리와 주변 소음 크기
    @Volatile private var uttPeak = 0.0
    @Volatile private var noiseFloor = 200.0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        p = Prefs(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("listen", "호출 대기", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("alert", "호출 실행", NotificationManager.IMPORTANCE_HIGH))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACT_STOP -> {
                p.wantRunning = false
                if (!enrolling) shutdown()
                status(); return START_NOT_STICKY
            }
            ACT_ENROLL -> {
                synchronized(enrollSamples) { enrollSamples.clear() }
                enrolling = true
            }
            ACT_ENROLL_END -> {
                enrolling = false
                if (!p.wantRunning) { shutdown(); status(); return START_NOT_STICKY }
            }
            else -> p.wantRunning = true   // ACT_START, 또는 시스템이 다시 살린 경우
        }
        goForeground()
        if (worker == null) {
            quit = false
            val my = ++gen
            worker = Thread({ loop(my) }, "pickle-listen").also { it.start() }
        }
        alive = true
        status()
        return START_STICKY
    }

    private fun goForeground() {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, ListenService::class.java).setAction(ACT_STOP), PendingIntent.FLAG_IMMUTABLE)
        val text = if (enrolling) "목소리 등록 중" else "‘${p.name}’ 부르기를 기다리는 중"
        val n = Notification.Builder(this, "listen")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("피클 호출")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "끄기", stop).build())
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(1, n)
        } catch (e: Exception) {
            // 시스템이 뒤에서 다시 살릴 때는 마이크 서비스를 못 켜는 경우가 있다 → 알림으로 다시 켜게 한다
            val again = PendingIntent.getActivity(this, 5, Intent(this, MainActivity::class.java)
                .putExtra("autostart", true), PendingIntent.FLAG_IMMUTABLE)
            getSystemService(NotificationManager::class.java).notify(9, Notification.Builder(this, "alert")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("피클 호출이 멈췄어요")
                .setContentText("눌러서 다시 듣기 시작")
                .setContentIntent(again).setAutoCancel(true).build())
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java).cancel(9)
        // 화면이 꺼져도 CPU가 잠들지 않게
        if (cpuLock == null) {
            cpuLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "picklecall:listen").apply {
                    setReferenceCounted(false); acquire()
                }
        }
    }

    private fun shutdown() {
        quit = true
        gen++
        worker = null
        alive = false
        cpuLock?.let { if (it.isHeld) it.release() }; cpuLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        quit = true; alive = false
        cpuLock?.let { if (it.isHeld) it.release() }; cpuLock = null
        super.onDestroy()
    }

    private fun status(extra: String? = null) {
        val o = JSONObject().put("type", "status").put("running", alive && p.wantRunning)
            .put("ready", ready).put("enrolling", enrolling)
        if (extra != null) o.put("msg", extra)
        emit(o)
    }

    // ---------- 음성 모델 준비 (처음 한 번 압축 풀기) ----------
    private fun unzipAsset(asset: String, dir: File) {
        val done = File(dir, ".ok")
        if (done.exists()) return
        dir.deleteRecursively(); dir.mkdirs()
        ZipInputStream(assets.open(asset).buffered()).use { z ->
            var e = z.nextEntry
            while (e != null) {
                // 맨 앞 폴더 이름(vosk-model-...)은 떼어 낸다
                val rel = e.name.substringAfter('/', "")
                if (rel.isNotEmpty() && !rel.contains("..")) {
                    val f = File(dir, rel)
                    if (e.isDirectory) f.mkdirs()
                    else { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
                }
                e = z.nextEntry
            }
        }
        done.writeText("1")
    }

    private fun prepare(): Boolean {
        if (model != null && spkModel != null) return true
        return try {
            status("음성 모델 준비 중… (처음 한 번 30초쯤)")
            val ko = File(filesDir, "model-ko"); val spk = File(filesDir, "model-spk")
            unzipAsset("model-ko.zip", ko)
            unzipAsset("model-spk.zip", spk)
            model = Model(ko.absolutePath)
            spkModel = SpeakerModel(spk.absolutePath)
            true
        } catch (e: Exception) {
            emit(JSONObject().put("type", "error").put("msg", "음성 모델을 불러오지 못했어요: ${e.message}"))
            false
        }
    }

    // ---------- 듣기 ----------
    private fun openMic(): AudioRecord? {
        return try {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            // 강하게: 통화용 마이크 처리(휴대폰 자체 소음 제거·에코 제거)를 쓴다
            val src = if (p.noiseStrong) MediaRecorder.AudioSource.VOICE_COMMUNICATION
                      else MediaRecorder.AudioSource.VOICE_RECOGNITION
            val ar = AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE))
            if (ar.state != AudioRecord.STATE_INITIALIZED) { ar.release(); return null }
            releaseFx()
            try {
                if (NoiseSuppressor.isAvailable()) ns = NoiseSuppressor.create(ar.audioSessionId)?.apply { enabled = true }
                // 자동 음량 키우기는 멀리 있는 소리까지 키우므로 끈다
                if (AutomaticGainControl.isAvailable()) agc = AutomaticGainControl.create(ar.audioSessionId)?.apply { enabled = false }
            } catch (_: Exception) {}
            hx1 = 0.0; hx2 = 0.0; hy1 = 0.0; hy2 = 0.0
            ar.startRecording(); ar
        } catch (e: SecurityException) {
            emit(JSONObject().put("type", "error").put("msg", "마이크 권한이 필요해요")); null
        } catch (e: Exception) { null }
    }

    private fun releaseFx() {
        try { ns?.release() } catch (_: Exception) {}
        try { agc?.release() } catch (_: Exception) {}
        ns = null; agc = null
    }

    /** 120Hz 아래 저음 잡음을 깎는다 (2차 버터워스 고역 필터, 16kHz) */
    private fun highPass(b: ShortArray, n: Int) {
        val b0 = 0.96722; val b1 = -1.93444; val b2 = 0.96722
        val a1 = -1.93337; val a2 = 0.93551
        for (i in 0 until n) {
            val x = b[i].toDouble()
            val y = b0 * x + b1 * hx1 + b2 * hx2 - a1 * hy1 - a2 * hy2
            hx2 = hx1; hx1 = x; hy2 = hy1; hy1 = y
            b[i] = y.coerceIn(-32768.0, 32767.0).toInt().toShort()
        }
    }

    private fun rms(b: ShortArray, n: Int): Double {
        var s = 0.0
        for (i in 0 until n) s += b[i].toDouble() * b[i]
        return sqrt(s / maxOf(n, 1))
    }

    private fun loop(my: Int) {
        if (!prepare()) { ready = false; android.os.Handler(mainLooper).post { p.wantRunning = false; enrolling = false; shutdown(); status() }; return }
        ready = true; status()
        val rec = Recognizer(model, RATE.toFloat(), spkModel)
        val am = getSystemService(AudioManager::class.java)
        var ar: AudioRecord? = null
        val buf = ShortArray(1600)             // 0.1초
        val pre = ArrayDeque<ShortArray>()      // 말 시작 직전 0.6초
        var active = false; var silent = 0
        var strong = p.noiseStrong

        while (!quit && my == gen) {
            val inCall = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION
            val paused = !enrolling && (inCall || System.currentTimeMillis() < pausedUntil)
            if (paused || (ar != null && strong != p.noiseStrong)) {
                // 통화 중이거나 방금 실행했으면 마이크를 내려놓는다 (피클 통화와 겹치지 않게)
                ar?.let { try { it.stop() } catch (_: Exception) {}; it.release() }; ar = null
                releaseFx()
                if (paused) { Thread.sleep(500); continue }
            }
            if (ar == null) {
                strong = p.noiseStrong
                ar = openMic()
                if (ar == null) { Thread.sleep(1500); continue }
                rec.finalResult; active = false; silent = 0; pre.clear(); uttPeak = 0.0
            }
            val n = ar.read(buf, 0, buf.size)
            if (n <= 0) continue
            highPass(buf, n)
            val level = rms(buf, n)
            val gate = maxOf(noiseFloor * 2.2, 350.0)
            if (level > gate) { if (level > uttPeak) uttPeak = level }
            else if (!active) noiseFloor = noiseFloor * 0.98 + level * 0.02
            else noiseFloor = noiseFloor * 0.999 + level * 0.001

            if (!p.saver || enrolling) {
                if (rec.acceptWaveForm(buf, n)) handle(rec.result)
                continue
            }
            // 절전: 조용할 때는 인식기를 쉬게 하고, 소리가 나면 직전 0.6초부터 넣는다
            if (!active) {
                if (level > gate) {
                    active = true; silent = 0
                    for (f in pre) rec.acceptWaveForm(f, f.size)
                    pre.clear()
                    if (rec.acceptWaveForm(buf, n)) handle(rec.result)
                } else {
                    pre.addLast(buf.copyOf(n)); if (pre.size > 6) pre.removeFirst()
                }
            } else {
                if (rec.acceptWaveForm(buf, n)) handle(rec.result)
                silent = if (level < gate) silent + 1 else 0
                if (silent >= 10) { handle(rec.finalResult); active = false; silent = 0 }
            }
        }
        ar?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        releaseFx()
        rec.close()
    }

    private fun handle(json: String) {
        val peak = uttPeak; uttPeak = 0.0
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        val text = o.optString("text").trim()
        if (text.isEmpty()) return
        val spk = o.optJSONArray("spk")?.let { a -> FloatArray(a.length()) { a.getDouble(it).toFloat() } }
        val spkFrames = o.optInt("spk_frames", 0)
        lastHeard = text

        if (enrolling) {
            val idx: Int
            val good = spk != null && spkFrames >= 15
            synchronized(enrollSamples) { enrollSamples.add(text to (if (good) spk else null)); idx = enrollSamples.size - 1 }
            emit(JSONObject().put("type", "enroll").put("idx", idx).put("text", text).put("spk", good))
            return
        }

        val hit = Match.find(text, p.name, p.nameVariants, p.callWord, p.callVariants)
        emit(JSONObject().put("type", "heard").put("text", text).put("hit", hit.nameFound))
        if (!hit.nameFound) return
        val kind = if (hit.call) "call" else "open"

        // 1) 문장 맨 앞에서 짧게 불렀는지 (TV·남의 대화 속 '피클'은 무시)
        if (p.startOnly && (hit.start > 2 || hit.extra > 4)) {
            reject(kind, "$text · 대화 속 이름이라 무시", null); return
        }
        // 2) 가까이서 또렷하게 말했는지 (멀리서 나는 소리·TV는 주변 소음과 크기 차이가 작다)
        val snr = if (peak > 0) 20 * log10(peak / maxOf(noiseFloor, 50.0)) else 0.0
        if (p.nearDb > 0f && snr < p.nearDb) {
            reject(kind, "$text · 멀리서 들린 소리(${snr.toInt()}dB)라 무시", null); return
        }
        // 3) 내 목소리인지 (등록한 목소리 중 가장 비슷한 3개의 평균)
        val th = p.threshold
        var score: Float? = null
        if (th > 0f) {
            val vecs = p.voiceVecs
            if (vecs.isEmpty()) { reject(kind, "$text · 목소리 미등록", null); return }
            if (spk == null || spkFrames < 15) { reject(kind, "$text · 목소리 확인 불가(너무 짧음)", null); return }
            val sims = vecs.map { Match.cosine(spk, it) }.sortedDescending()
            score = sims.take(3).average().toFloat()
            if (score < th) { reject(kind, "$text · 다른 목소리", score); return }
            // 확실한 내 목소리면 배워 둔다 (처음 등록한 5개는 남기고, 최근 것 최대 10개)
            if (p.learn && score >= th + 0.08f) {
                val list = vecs.toMutableList(); list.add(spk)
                while (list.size > 15) list.removeAt(5)
                p.voiceVecs = list
            }
        }
        p.log(kind, text, score, true)
        emit(JSONObject().put("type", "log"))
        pausedUntil = System.currentTimeMillis() + if (hit.call) 8000 else 4000
        Actions.fire(this, hit.call)
    }

    private fun reject(kind: String, why: String, score: Float?) {
        p.log(kind, why, score, false)
        emit(JSONObject().put("type", "log"))
    }
}
