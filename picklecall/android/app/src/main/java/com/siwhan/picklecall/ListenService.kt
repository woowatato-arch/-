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
        const val ACT_NAV = "nav"
        const val ACT_TRIAL = "trial"
        const val ACT_TRIAL_END = "trial_end"
        const val ACT_CALIB = "calib"
        const val ACT_CALIB_END = "calib_end"
        /** 장소 인식값 테스트 중 */
        @Volatile var calibrating = false
        /** 테스트 결과: (알아들음, 목소리 일치, 가까움 dB) */
        val calibSamples = mutableListOf<Triple<Boolean, Float?, Double>>()
        /** 휴대폰이 이 앱 마이크를 막고 있음 (진단) */
        @Volatile var micBlocked = false
        /** 지금 주변 소음 (dBFS) */
        @Volatile var noiseDb = -70.0
        /** 이 앱 마이크의 세션 번호 (다른 앱이 녹음 중인지 가릴 때) */
        @Volatile var mySession = 0
        /** 이름 시험 중이면 그 이름 */
        @Volatile var trialName: String? = null
        private const val RATE = 16000
        /** 명령을 못 알아들었을 때 "재시도"를 말하는 최대 횟수 */
        private const val MAX_RETRY = 3

        @Volatile var alive = false
        @Volatile var ready = false
        @Volatile var enrolling = false
        /** 이어폰 목소리를 등록하는 중 / 그때 확인된 이어폰 이름 */
        @Volatile var enrollEar = false
        @Volatile var enrollEarName = ""
        /** 지금 이어폰 마이크로 듣는 중 */
        @Volatile var earOn = false
        /** 마이크에서 실제로 소리가 들어오기 시작했는지 (켜기 안내에서 '이제 불러 주세요'를 띄울 때) */
        @Volatile var hearing = false
        /** 초록이를 다시 눌렀을 때: 마이크를 새로 연다 */
        @Volatile var refresh = false
        /** 기록용: 초록이를 누르기 전까지 들은 말소리 수, 마지막 시각, 지금 소리 크기(dBFS) */
        @Volatile var segCount = 0
        @Volatile var lastSegAt = 0L
        @Volatile var levelNow = -90.0
        @Volatile var pausedUntil = 0L
        @Volatile var lastHeard = ""
        /** 이름만 불렀을 때 이어서 명령을 기다리는 시간 */
        @Volatile var commandUntil = 0L
        /** 이름만 불렀고, 명령이 없으면 시간이 끝날 때 앱을 연다 */
        @Volatile var pendingOpen = false
        @Volatile var ignoreUntil = 0L
        /** 통화 중: '이름 + 끊어'만 듣는다 */
        @Volatile var callOn = false
        @Volatile private var cmdZeroFrames = 0
        @Volatile private var cmdLoudest = 0.0
        /** 화면의 '말로 시험' 버튼: 다음 순간 내비 대화를 시작한다 */
        @Volatile var navRequest = false
        /** 어디서 시작했는지 (네비게이션 아이콘이면 그 이름, 말로 시험이면 null) */
        @Volatile var navFrom: String? = null
        @Volatile var navAt = 0L
        /** 듣기가 꺼져 있을 때 내비 때문에만 잠깐 켠 것: 대화가 끝나면 다시 끈다 */
        @Volatile var navOnce = false
        /** 통화·내비를 마지막으로 시작한 시각. 빅스비와 이 앱이 같은 말을 함께 들었을 때 두 번 시작하지 않게 */
        @Volatile var lastDirect = 0L
        val enrollSamples = mutableListOf<Pair<String, FloatArray?>>()

        /** 화면(WebView)으로 소식을 보내는 통로 */
        @Volatile var ui: ((JSONObject) -> Unit)? = null
        fun emit(o: JSONObject) { try { ui?.invoke(o) } catch (_: Exception) {} }


        fun send(ctx: Context, action: String, name: String? = null) {
            val i = Intent(ctx, ListenService::class.java).setAction(action)
            if (name != null) i.putExtra("name", name)
            if (action == ACT_STOP) ctx.startService(i) else ctx.startForegroundService(i)
        }
    }

    // ---------- 내비 대화 ----------
    /** 0 없음 / 1 목적지를 기다림 / 2 '맞나요?' 대답을 기다림 */
    @Volatile private var navStage = 0
    @Volatile private var navUntil = Long.MAX_VALUE
    /** 안내 말이 끝난 뒤 이 시각에 그동안 들은 소리(자기 목소리)를 버리고 새로 듣는다 */
    @Volatile private var flushAt = 0L
    /** 지금 처리하는 소리가 실제로 녹음된 시각. 제미나이를 기다리는 동안 밀린 소리는 과거 시각이 된다 */
    private var audioNow = 0L
    /** 이 시각부터 ignoreUntil 까지의 소리만 버린다 (0 = 그 전의 밀린 소리도 모두 버림) */
    private var ignoreFrom = 0L
    private var navTries = 0
    private var navFound: Place? = null

    // 명령·목적지를 기다리는 동안 마이크가 막혔는지
    private var zeroRun = 0
    /** 평소 듣는 중에 소리가 끊겼는지 살핀다 */
    private val zero by lazy { ZeroWatch(p.quietZero) }
    private var quietNoted = false
    private var deadLogAt = 0L
    private var micTries = 0
    /** 다시 열어도 소리가 없으면 다른 방식의 마이크로 연다 */
    private var altMic = false
    /** 못 알아들은 뒤 한 번 더 말할 시간을 줬는지 (기다림마다 한 번) */
    private var moreGiven = false
    private var sawSilenced = false
    private var reopenMic = false

    // ---------- 이어폰 마이크 ----------
    private val ear by lazy { EarMic(this, p) { t, ok -> p.log("mic", t, null, ok); emit(JSONObject().put("type", "log")) } }
    @Volatile private var earRetry = false
    /** 이어폰 마이크로 소리가 들어오는 것을 확인했는지 / 두 번째 방식으로 여는지 */
    private var earOk = false
    private var earAlt = false
    private var openedAt = 0L
    private var earWas = false
    /** 지금 마이크에 맞는 내 목소리 (이어폰을 거친 목소리는 조금 다르다) */
    private fun myVecs(): List<FloatArray> = (if (earOn) p.earVecs(ear.name) else emptyList()).ifEmpty { p.voiceVecs }
    /** 기록에 붙이는 표시 */
    private val via get() = if (earOn) " · 이어폰 마이크" else ""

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
    @Volatile private var noiseFloor = 200.0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        Fold.start(this)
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
                if (!enrolling && trialName == null && !calibrating) shutdown()
                status(); return START_NOT_STICKY
            }
            ACT_ENROLL -> {
                synchronized(enrollSamples) { enrollSamples.clear() }
                enrollEar = intent.getStringExtra("name") == "ear"; enrollEarName = ""; earRetry = true; earShown = ""
                enrolling = true
            }
            ACT_ENROLL_END -> {
                enrolling = false; enrollEar = false
                if (!p.wantRunning && trialName == null && !calibrating) { shutdown(); status(); return START_NOT_STICKY }
            }
            ACT_NAV -> { if (!p.wantRunning) navOnce = true; navRequest = true }
            ACT_TRIAL -> trialName = intent.getStringExtra("name")
            ACT_CALIB -> { synchronized(calibSamples) { calibSamples.clear() }; calibrating = true }
            ACT_CALIB_END -> {
                calibrating = false
                if (!p.wantRunning && !enrolling && trialName == null) { shutdown(); status(); return START_NOT_STICKY }
            }
            ACT_TRIAL_END -> {
                trialName = null
                if (!p.wantRunning && !enrolling && !calibrating) { shutdown(); status(); return START_NOT_STICKY }
            }
            else -> p.wantRunning = true   // ACT_START, 또는 시스템이 다시 살린 경우
        }
        goForeground()
        if (worker == null) {
            quit = false; hearing = false
            val my = ++gen
            worker = Thread({ loop(my) }, "pickle-listen").also { it.start() }
        }
        alive = true
        status()
        return if (p.wantRunning) START_STICKY else START_NOT_STICKY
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
        alive = false; hearing = false
        cpuLock?.let { if (it.isHeld) it.release() }; cpuLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        quit = true; alive = false; hearing = false; navStage = 0; Speaker.close()
        cpuLock?.let { if (it.isHeld) it.release() }; cpuLock = null
        super.onDestroy()
    }

    private fun status(extra: String? = null) {
        val o = JSONObject().put("type", "status").put("running", alive && p.wantRunning)
            .put("ready", ready).put("enrolling", enrolling)
        if (extra != null) o.put("msg", extra)
        emit(o)
    }

    // ---------- 음성 모델 준비 ----------
    private fun prepare(): Boolean {
        if (Engine.ready) return true
        return try {
            status("음성 모델 준비 중… (10초쯤)")
            Engine.load(this)
        } catch (e: Throwable) {
            emit(JSONObject().put("type", "error").put("msg", "음성 모델을 불러오지 못했어요: ${e.message}"))
            false
        }
    }

    // ---------- 듣기 ----------
    private fun openMic(comm: Boolean = false): AudioRecord? {
        return try {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            // 강하게: 통화용 마이크 처리(휴대폰 자체 소음 제거·에코 제거)를 쓴다
            // 통화 중: 에코 제거가 되는 통화용 마이크 → 스피커로 나오는 피클 목소리는 덜 듣는다
            val src = if (altMic) MediaRecorder.AudioSource.MIC
                      else if (ear.on) (if (earAlt) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION)
                      else if (p.noiseStrong || comm) MediaRecorder.AudioSource.VOICE_COMMUNICATION
                      else MediaRecorder.AudioSource.VOICE_RECOGNITION
            // 제미나이 답을 기다리는 동안 한 말도 놓치지 않게 12초까지 담아 둔다
            var ar = if (ear.on && earAlt && Build.VERSION.SDK_INT >= 30)
                // 통화용 방식은 다른 앱의 마이크를 막을 수 있어, 막지 않도록 정해서 연다
                AudioRecord.Builder().setAudioSource(src).setPrivacySensitive(false)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                    .setBufferSizeInBytes(maxOf(min, RATE * 2 * 12)).build()
            else AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE * 2 * 12))
            if (ar.state != AudioRecord.STATE_INITIALIZED) {
                ar.release()
                ar = AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE))
            }
            if (ar.state != AudioRecord.STATE_INITIALIZED) { ar.release(); return null }
            releaseFx()
            try {
                if (NoiseSuppressor.isAvailable()) ns = NoiseSuppressor.create(ar.audioSessionId)?.apply { enabled = true }
                // 자동 음량 키우기는 멀리 있는 소리까지 키우므로 끈다
                if (AutomaticGainControl.isAvailable()) agc = AutomaticGainControl.create(ar.audioSessionId)?.apply { enabled = false }
            } catch (_: Exception) {}
            hx1 = 0.0; hx2 = 0.0; hy1 = 0.0; hy2 = 0.0
            if (ear.on) ear.input()?.let { ar.preferredDevice = it }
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
        navStage = 0; flushAt = 0L; ignoreFrom = 0L; ignoreUntil = 0L   // 지난번에 말하던 중 꺼졌어도 다시 들을 수 있게
        val vad = Engine.newVad(this)
        val am = getSystemService(AudioManager::class.java)
        var ar: AudioRecord? = null
        val buf = ShortArray(1600)                 // 0.1초
        val pend = FloatArray(512); var pn = 0     // VAD 한 번에 0.032초
        val pre = ArrayDeque<FloatArray>()         // 쉬는 동안 직전 0.5초
        // 말 앞부분 살리기: VAD에 넣은 소리를 2초 동안 기억해 두고, 말 구간 앞 0.3초를 붙인다 (첫소리 '짱' 잘림 방지)
        val ring = FloatArray(32000); var fed = 0L
        var quietFrames = 0
        var strong = p.noiseStrong
        var comm = false                            // 통화 중이라 통화용 마이크(에코 제거)로 듣는 중
        var callZero = 0; var callWarned = false
        var lastSilCheck = 0L; var silencedSince = 0L; var silWarned = false

        var lastCallCheck = 0L; var pickleCall = true; var lastCallLog: Boolean? = null
        while (!quit && my == gen) {
            Keep.tick(this)
            // 일반 전화 통화 중이면 멈춘다.
            // 통화 모드(MODE_IN_COMMUNICATION)는 피클이 켜져만 있어도 잡고 있을 수 있다 →
            // 피클 화면에 통화 끊기 버튼이 보일 때(실제 피클 통화)만 멈추고, 아니면 계속 듣는다
            val inCall = when (am.mode) {
                AudioManager.MODE_IN_CALL -> true
                AudioManager.MODE_IN_COMMUNICATION -> {
                    val now = System.currentTimeMillis()
                    if (now - lastCallCheck > 1000) {
                        lastCallCheck = now
                        val r = TapService.targetInCall(p.targetPkg)
                        pickleCall = r ?: true      // 알 수 없으면 예전처럼 통화로 본다
                        if (r != lastCallLog) {
                            lastCallLog = r
                            p.log("open", when (r) {
                                true -> "피클 통화 중 → 통화가 끝날 때까지 호출을 듣지 않아요"
                                false -> "피클이 켜져 있지만 통화 중은 아니에요 → 계속 들어요"
                                null -> "통화 모드인데 버튼 자동 누르기가 꺼져 있어 피클 통화인지 알 수 없어 잠시 멈춰요"
                            }, null, r != null)
                            emit(JSONObject().put("type", "log"))
                        }
                    }
                    pickleCall
                }
                else -> { lastCallLog = null; false }
            }
            val busy = enrolling || trialName != null || calibrating
            // 통화 중에도 '끊어'를 듣는다 (끄면 예전처럼 통화 중엔 마이크를 내려놓음)
            val nowCall = !busy && inCall && p.hangupListen
            if (nowCall != callOn) {
                callOn = nowCall; callZero = 0; callWarned = false
                if (!nowCall) {
                    commandUntil = 0
                    // 통화가 끝나면 이 앱이 바꾼 스피커 설정을 되돌린다
                    if (android.os.Build.VERSION.SDK_INT >= 31) try { am.clearCommunicationDevice() } catch (_: Exception) {}
                }
                emit(JSONObject().put("type", "status"))
            }
            val paused = !busy && ((inCall && !p.hangupListen) || System.currentTimeMillis() < pausedUntil)
            // 이어폰 마이크: 끼고 있고 음악이 없으면 켜고, 통화·음악이면 놓는다
            if (earRetry) { earRetry = false; ear.retryNow() }
            if (ear.tick(enroll = enrolling && enrollEar, hold = pendingOpen || navStage > 0 || flushAt != 0L,
                    blocked = paused || callOn || (busy && !enrollEar))) { reopenMic = true; earAlt = false }
            if (enrolling && enrollEar) emitEarState()
            if (refresh) {
                refresh = false
                if (!pendingOpen && navStage == 0 && !callOn) { reopenMic = true; altMic = false; zero.reset() }
            }
            if (paused || (ar != null && (strong != p.noiseStrong || comm != callOn || reopenMic))) {
                reopenMic = false
                // 통화 중이거나 방금 실행했으면 마이크를 내려놓는다 (피클 통화와 겹치지 않게)
                ar?.let { try { it.stop() } catch (_: Exception) {}; it.release() }; ar = null
                releaseFx(); earOn = false; earOk = false
                if (paused) { Thread.sleep(500); continue }
            }
            if (ar == null) {
                strong = p.noiseStrong; comm = callOn
                ar = openMic(comm)
                mySession = ar?.audioSessionId ?: 0
                (ar != null && ear.on).let { if (it != earWas) noiseFloor = 200.0; earOn = it; earWas = it }
                earOk = false; openedAt = System.currentTimeMillis()
                if (ar == null) { Thread.sleep(1500); continue }
                vad.reset(); pn = 0; pre.clear(); quietFrames = 0; fed = 0L
                audioNow = System.currentTimeMillis()
            }
            val rt = android.os.SystemClock.elapsedRealtime()
            val n = ar.read(buf, 0, buf.size)
            if (n <= 0) {
                // 이어폰이 갑자기 끊기면 읽기가 계속 실패할 수 있다 → 잠깐 쉬고 다시 연다
                if (n < 0) { Thread.sleep(200); reopenMic = true }
                continue
            }
            // 소리가 전부 0이면 마이크가 열려 있어도 안 들리는 것이다 (이어폰은 조용할 때 0을 보내기도 해서 빼고 본다)
            var dead = true
            for (k in 0 until n) if (buf[k].toInt() != 0) { dead = false; break }
            if (!hearing && !refresh && my == gen && !ear.linking && (earOn || !dead)) hearing = true
            if (earOn && !earOk) {
                val open = System.currentTimeMillis() - openedAt
                if (open > 600 && (ar.routedDevice?.type ?: -1) in EarMic.TYPES) { earOk = true; ear.confirmed() }
                else if (open > 3500) {
                    if (!earAlt) earAlt = true else { earAlt = false; ear.fail("이어폰 마이크로 바뀌지 않음") }
                    reopenMic = true; continue
                }
            }
            // 읽기가 기다렸으면 지금 막 녹음된 소리, 곧바로 돌아왔으면 밀려 있던 소리다
            val wall = System.currentTimeMillis()
            audioNow = if (android.os.SystemClock.elapsedRealtime() - rt > 25) wall else minOf(wall, audioNow + n * 1000L / RATE)
            highPass(buf, n)
            val level = rms(buf, n)
            levelNow = 20 * log10(maxOf(level, 1.0) / 32768.0)
            // 평소 듣는 중에 소리가 끊기면 마이크를 다시 연다. 조용해서 0인 것과는 ZeroWatch가 가린다 (2026-12-24)
            if (!earOn && !callOn && !pendingOpen && navStage == 0) {
                val again = zero.tick(dead) { mySilenced() }
                if (zero.quiet && !quietNoted && !p.quietZero) {
                    quietNoted = true; p.quietZero = true
                    p.log("mic", "조용할 때 소리를 0으로 보내는 휴대폰이라 끊김으로 보지 않아요", null, true)
                    emit(JSONObject().put("type", "log"))
                }
                if (again) {
                    if (System.currentTimeMillis() - deadLogAt > 600000) {
                        deadLogAt = System.currentTimeMillis()
                        p.log("mic", "듣는 중에 마이크 소리가 끊겨 다시 열어요 (${zero.lastSec}초 · ${modeName(am.mode)})", null, false)
                        emit(JSONObject().put("type", "log"))
                    }
                    reopenMic = true
                    continue
                }
            }
            // 진단: 휴대폰이 이 앱 마이크를 막았는지 (다른 앱이 마이크를 독점할 때)
            val tNow = System.currentTimeMillis()
            if (tNow - lastSilCheck > 3000) {
                lastSilCheck = tNow
                val sil = mySilenced()
                if (sil) {
                    if (silencedSince == 0L) silencedSince = tNow
                    if (!silWarned && tNow - silencedSince > 5000) {
                        silWarned = true; micBlocked = true
                        p.log("cmd", "⚠ 다른 앱이 마이크를 쓰는 중이라 이 앱에는 소리가 안 들어와요 (${modeName(am.mode)}) · 그동안은 ‘${p.name}’를 못 들어요", null, false)
                        emit(JSONObject().put("type", "log")); emit(JSONObject().put("type", "status"))
                    }
                } else if (silencedSince != 0L) {
                    if (silWarned) {
                        p.log("cmd", "✓ 마이크가 다시 들어와요", null, true)
                        emit(JSONObject().put("type", "log")); emit(JSONObject().put("type", "status"))
                    }
                    silencedSince = 0L; silWarned = false; micBlocked = false
                }
            }
            // 통화 중 마이크가 계속 0이면: 휴대폰이 마이크를 피클에만 주고 있다
            if (callOn && !callWarned) {
                callZero = if (level < 1.0) callZero + 1 else 0
                if (callZero > 60) {
                    callWarned = true
                    p.log("cmd", "통화 중에는 이 휴대폰이 마이크를 피클에만 줘서 ‘끊어’를 못 들어요 · 통화 화면의 끊기 버튼을 직접 눌러 주세요", null, false)
                    emit(JSONObject().put("type", "log"))
                }
            }
            // 명령이나 목적지를 기다리는데 소리가 전혀 안 들어오면 마이크를 다시 연다 (3번까지, 두 번째는 다른 방식으로)
            // (안드로이드는 나중에 녹음을 시작한 앱에 마이크를 주는 경우가 많아, 다시 열면 되찾을 수 있다)
            // 이어폰은 조용할 때 소리를 아예 0으로 보내기도 해서, 이어폰 마이크에는 이 판단을 쓰지 않는다
            if (!earOn && (pendingOpen || (navStage > 0 && navUntil != Long.MAX_VALUE))) {
                zeroRun = if (level < 1.0) zeroRun + 1 else 0
                if (zeroRun >= (if (zero.quiet) 20 else if (micTries == 0) 5 else 8) && micTries < 3) {
                    val lost = zeroRun * 100L + 300
                    micTries++; zeroRun = 0; reopenMic = true; altMic = micTries == 2
                    val sil = mySilenced(); sawSilenced = sawSilenced || sil
                    if (pendingOpen) commandUntil += lost else navUntil += lost
                    p.log("cmd", "마이크 소리가 끊겨 다시 열었어요 (${micTries}번째 · ${if (sil) "휴대폰이 다른 앱에 마이크를 줌" else "다른 앱 때문은 아님"} · ${modeName(am.mode)})", null, false)
                    emit(JSONObject().put("type", "log"))
                    continue
                }
            } else {
                zeroRun = 0; micTries = 0; sawSilenced = false
                if (altMic) { altMic = false; reopenMic = true }   // 평소 마이크 방식으로 되돌린다
            }
            if (pendingOpen) {
                if (level < 1.0 && !earOn) cmdZeroFrames++
                if (level > cmdLoudest) cmdLoudest = level
                if (audioNow > commandUntil && (!vad.isSpeechDetected() || audioNow > commandUntil + 6000)) {   // 말하는 중이면 끝까지 듣는다
                    val again = retries > 0   // 재시도 중에는 아무 말이 없어도 실패로 센다. 처음부터 말이 없으면 예전처럼 피클만 연다
                    if (!again) pendingOpen = false
                    if (cmdZeroFrames > 20) {
                        p.log("cmd", "명령을 기다리는 동안 마이크 소리가 안 들어왔어요 (${cmdZeroFrames / 10.0}초${if (sawSilenced || mySilenced()) " · 다른 앱이 마이크 사용 중" else ""})", null, false)
                    }
                    if (again) missed("명령이 들리지 않았어요") else act("open", "(명령 없음 · 앱 열기)")
                }
            }
            if (flushAt != 0L && audioNow >= flushAt) {
                flushAt = 0L; ignoreUntil = 0L
                vad.reset(); pn = 0; pre.clear(); quietFrames = 0; fed = 0L
            }
            if (busy) { navStage = 0; navRequest = false }
            else if (navRequest && navFrom != null && !(earOn && earOk) && ear.expected() && System.currentTimeMillis() - navAt < 7000) {
                // 이어폰 마이크가 연결될 때까지 기다린다. 질문을 먼저 하면 대화 내내 휴대폰 마이크로 듣게 된다 (2026-12-25 10:28)
            } else if (navRequest) {
                navRequest = false
                val f = navFrom; navFrom = null
                if (f != null) act("nav", f) else beginNav("말로 시험", null, null)
            } else if (navOnce && navStage == 0 && flushAt == 0L && ignoreUntil != Long.MAX_VALUE) {
                navOnce = false
                if (!p.wantRunning) { p.log("mic", "내비 대화가 끝나 듣기를 다시 껐어요", null, true); try { send(this, ACT_STOP) } catch (_: Exception) {} }
            }
            val speaking = vad.isSpeechDetected()
            if (navStage > 0 && !speaking && audioNow > navUntil) endNav("대답이 없어서 내비를 취소했어요")
            if (!speaking) {
                noiseFloor = noiseFloor * 0.97 + minOf(level, noiseFloor * 3) * 0.03
                noiseDb = 20 * log10(maxOf(noiseFloor, 1.0) / 32768.0)
            }

            val f = FloatArray(n) { buf[it] / 32768f }
            // 절전: 오래 조용하면 VAD도 쉬고, 소리가 나면 직전 0.5초부터 넣는다
            val gate = maxOf(noiseFloor * 1.4, 80.0)
            if (p.saver && !busy && !speaking) {
                quietFrames = if (level < gate) quietFrames + 1 else 0
                if (quietFrames > 30) {
                    pre.addLast(f); if (pre.size > 5) pre.removeFirst()
                    continue
                }
            }
            val chunks = ArrayList<FloatArray>()
            while (pre.isNotEmpty()) chunks.add(pre.removeFirst())
            chunks.add(f)
            for (c in chunks) for (x in c) {
                ring[(fed % ring.size).toInt()] = x; fed++
                pend[pn++] = x
                if (pn == 512) { vad.acceptWaveform(pend.copyOf()); pn = 0 }
            }
            while (!vad.empty()) {
                val sg = vad.front()
                val st = sg.start.toLong()
                val padN = minOf(4800L, st, maxOf(0L, st - (fed - ring.size))).toInt().coerceAtLeast(0)
                val seg = if (padN > 0) FloatArray(padN + sg.samples.size).also { out ->
                    for (k in 0 until padN) out[k] = ring[((st - padN + k) % ring.size).toInt()]
                    System.arraycopy(sg.samples, 0, out, padN, sg.samples.size)
                } else sg.samples
                vad.pop()
                // 이 말이 실제로 녹음된 시각. 말이 끝난 것은 0.6초 뒤에야 알 수 있으므로 지금 시각으로 판단하면 안 된다
                // (예전에는 띵동 소리가 그대로 명령으로 넘어갔다)
                val segStart = audioNow - (fed - (st - padN)) * 1000 / RATE
                val segEnd = audioNow - (fed - (st + sg.samples.size)) * 1000 / RATE
                val cut = Match.cutBeep(segStart, segEnd, ignoreFrom, ignoreUntil)
                if (cut < 0) continue
                val use = if (cut > 0) seg.copyOfRange((cut * RATE / 1000).toInt().coerceIn(0, seg.size), seg.size) else seg
                uncut = if (cut > 0) seg else null; cutMs = cut
                try { handleSegment(use) } catch (e: Throwable) {
                    emit(JSONObject().put("type", "error").put("msg", "인식 오류: ${e.message}"))
                }
            }
        }
        ar?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        releaseFx(); ear.release(); earOn = false
        vad.release()
    }

    private var lastMiss = 0L
    private fun soundsName(t: String) = !Match.bixby(t, p.name) && Match.find(t, p.name, p.nameVariants, p.callWord, p.callVariants, loose = true).nameFound
    /** "하이 빅스비"를 들은 뒤 끄는 말을 기다리는 시각 */
    private var bixbyUntil = 0L
    /** 띵동과 겹쳐 앞을 잘라 낸 말이면 자르기 전 소리와 잘라 낸 길이(ms) */
    private var uncut: FloatArray? = null
    private var cutMs = 0L
    private var offText = ""
    /**
     * "하이 빅스비 → 띵동" 뒤에는 "실행해줘"만 들려도 끄는 말로 본다. 띵동이 끝나기 전에 말하면 앞의 "분홍"이 잘린다
     * (2026-12-24 시험: 앞이 0.3초 잘리면 "분홍" 0/10, "실행" 9/10, 다른 말을 "실행"으로 들은 것 0/24)
     */
    private fun heardOff(seg: FloatArray, dur: Float, oneBreath: Boolean): String? {
        offText = ""
        if (dur !in 0.4f..4f) return null
        val waiting = audioNow < bixbyUntil && commandUntil == 0L
        val kind: (String) -> String? = { t ->
            (if (waiting || oneBreath) Match.direct(t) else null) ?: if (if (waiting) Match.offAfterBeep(t) else Match.isOff(t)) "off" else null }
        val w = Engine.offWords(p.name, p.callWord)
        val hit: (String) -> Boolean = { kind(it) != null }
        val full = uncut?.takeIf { waiting }?.let { Engine.recognizeName(it, w, hit) } ?: ""
        val t = if (full.isNotEmpty() && (hit(full) || "초록" in full)) full else Engine.recognizeName(seg, w, hit)
        offText = t
        return kind(t)?.takeIf { voiceOk(seg, "mic", t, relaxed = true) }
    }
    /** 끄기·통화·내비 가운데 들은 대로 한다 */
    private fun runHeard(kind: String, dest: String? = null, zh: String? = null) {
        if (kind == "off") { turnOff(); return }
        bixbyUntil = 0L
        if (System.currentTimeMillis() - lastDirect < 12000) {
            p.log("mic", "빅스비가 방금 시작한 일이라 넘어가요 (“$offText”)$via", null, true); emit(JSONObject().put("type", "log")); return
        }
        act(kind, "하이 빅스비 → “$offText”를 직접 들음", dest, zh)
    }
    /** 말로 듣기 끄기: 알려 주고 스스로 꺼진다 */
    private fun turnOff() {
        pendingOpen = false; commandUntil = 0; bixbyUntil = 0L
        ignoreFrom = 0L; ignoreUntil = Long.MAX_VALUE
        p.log("mic", "“분홍이”를 직접 듣고 듣기를 껐어요" + (if (offText.isNotEmpty()) " (“$offText”)" else "") + cutNote() + via, lastScore, true)
        emit(JSONObject().put("type", "log"))
        Speaker.say(this, "듣기를 껐어요") { try { send(this, ACT_STOP) } catch (_: Exception) { ignoreUntil = 0L } }
    }
    private fun cutNote() = if (cutMs > 0) " · 띵동과 ${cutMs / 100 / 10.0}초 겹침" else ""
    /** 띵동 하고 끄는 말을 10초 기다린다 */
    private var offTries = 2
    private fun offBeep(again: Boolean = false) {
        if (again) Actions.failBeep(this) else Actions.wakeBeep(this)
        ignoreFrom = System.currentTimeMillis()
        ignoreUntil = ignoreFrom + (if (again) Actions.FAIL_MS else Actions.WAKE_MS) + (if (earOn) 450 else 200)
        bixbyUntil = ignoreUntil + 10000
    }
    private fun otherCall() {
        bixbyUntil = 0L
        p.log("mic", "다른 사람에게 거는 전화라 빅스비에게 맡겨요$via", null, true); emit(JSONObject().put("type", "log"))
    }
    /** 띵동 뒤의 끄는 말을 휴대폰이 놓쳤을 때: 내 목소리면 제미나이에게 한 번 더 확인한다 (한 번 부를 때 두 번까지) */
    private fun offByGemini(seg: FloatArray, dur: Float, text: String): Boolean {
        if (offTries >= 2 || dur !in 0.4f..4f) return false
        // "엄마한테 전화해줘"는 빅스비의 일이다. 삑 소리로 끼어들거나 피클에 걸지 않는다
        if (Match.toOther(offText) || Match.toOther(text)) { otherCall(); return true }
        offTries++
        // 띵동 뒤에 한 말이므로 명령과 똑같이 글자를 남긴다
        val said = offText.ifEmpty { text }
        val what = if (said.isEmpty()) "빈칸" else "“$said”"
        val r = if (p.geminiReady && voiceOk(seg, "mic", "띵동 뒤의 말", relaxed = true)) Gemini.ask(p, uncut ?: seg, wake = false) else null
        if (r != null) {
            offText = "✦ ${r.heard}"
            if (Match.toOther(r.heard)) { otherCall(); return true }
            val k = r.cmd?.takeIf { it == "call" || it == "callSpk" || it == "nav" } ?: Match.direct(r.heard) ?: if (Match.offAfterBeep(r.heard)) "off" else null
            if (k != null) { runHeard(k, r.dest.ifBlank { null }, r.destZh); return true }
        }
        p.log("mic", "빅스비 뒤의 말을 못 알아들었어요: $what · ${soundInfo(seg, dur)}" + (if (r != null) " · 제미나이: “${r.heard}”" else "") + cutNote() +
            (if (offTries < 2) " · 삑 하고 한 번 더 기다려요" else "") + via, null, false)
        emit(JSONObject().put("type", "log"))
        if (offTries < 2) offBeep(again = true) else { failSound(); bixbyUntil = 0L }
        return true
    }
    /** 빅스비를 부르거나 빅스비에게 시킨 말: 기다리던 명령을 그만두고 피클도 열지 않는다 */
    private fun leaveToBixby(heard: String, seg: FloatArray) {
        bixbyUntil = audioNow + 10000   // 이어서 "분홍이 실행해줘"라고 하면 빅스비가 못 들었어도 이 앱이 끈다
        val waiting = pendingOpen
        pendingOpen = false; commandUntil = 0
        p.log("mic", "빅스비에게 한 말이라 " + (if (waiting) "피클을 열지 않아요" else "넘어가요") + " (“$heard”)$via", null, true)
        // 부른 것만으로 끝났으면 띵동으로 답한다. 조용히 기다리면 못 알아들은 것처럼 느껴진다 (2026-12-24)
        if (Match.bixby(heard, p.name) && !Match.norm(heard).contains("실행") && voiceOk(seg, "mic", heard, relaxed = true)) {
            offTries = 0; offBeep()
            p.log("mic", "띵동 · “통화해줘·네비 켜줘·분홍이”를 기다려요 (10초)$via", lastScore, true)
        }
        emit(JSONObject().put("type", "log"))
    }
    /** 기록용: 길이·크기·소리 폭 */
    private fun soundInfo(seg: FloatArray, dur: Float) = "${Math.round(dur * 10) / 10.0}초 · 소리 ${Engine.levelDb(seg).toInt()}dB · " +
        (if (Engine.narrow(seg)) "좁은 소리" else "넓은 소리") + "(${Engine.highDb(seg).toInt()})"
    @Volatile private var earShown = ""
    /** 등록 화면에 이어폰 마이크가 연결됐는지 알린다 (바뀔 때만) */
    private fun emitEarState() {
        val s = if (earOn && earOk) "ok" else "wait"
        if (s == "ok") enrollEarName = ear.name   // 이미 이어폰으로 듣던 중에 다시 등록할 때도 이름을 안다
        val k = s + enrollEarName
        if (k == earShown) return
        earShown = k
        emit(JSONObject().put("type", "enrollmic").put("ok", s == "ok").put("name", enrollEarName))
    }

    /** 말소리 구간 하나를 처리 */
    private fun handleSegment(seg: FloatArray) {
        val dur = seg.size / RATE.toFloat()
        if (dur < 0.25f) return
        segCount++; lastSegAt = System.currentTimeMillis()
        // 가장 큰 0.1초 구간의 크기 (가까이서 말할수록 크다)
        var peak = 0.0
        var i = 0
        while (i + 1600 <= seg.size) {
            var sum = 0.0
            for (k in i until i + 1600) { val v = seg[k] * 32768.0; sum += v * v }
            peak = maxOf(peak, sqrt(sum / 1600)); i += 1600
        }
        val hot = Engine.hotwords(p.name, p.callWord)

        // 장소 인식값 테스트: 이 장소에서 '이름'을 몇 번 알아듣고, 목소리 일치·가까움이 얼마인지
        if (calibrating) {
            val t = Engine.recognize(seg, hot)
            val ok = t.isNotEmpty() && Match.find(t, p.name, p.nameVariants, p.callWord, p.callVariants).nameFound
            val vecs = p.voiceVecs
            val sc = if (vecs.isNotEmpty() && dur >= 0.5f) Engine.embed(seg)?.let { v ->
                vecs.map { Match.cosine(v, it) }.sortedDescending().take(3).average().toFloat() } else null
            val snr = 20 * log10(peak / maxOf(noiseFloor, 30.0))
            val idx: Int
            synchronized(calibSamples) { calibSamples.add(Triple(ok, sc, snr)); idx = calibSamples.size - 1 }
            val o = JSONObject().put("type", "calib").put("idx", idx).put("ok", ok)
                .put("text", t.ifEmpty { "(알아듣지 못함)" }).put("snr", snr.toInt()).put("noise", noiseDb.toInt())
            if (sc != null) o.put("score", sc.toDouble())
            emit(o)
            return
        }
        // 이름 시험: 이 이름을 얼마나 잘 알아듣는지
        trialName?.let { tn ->
            val t = Engine.recognize(seg, Engine.hotwords(tn, p.callWord))
            val ok = t.isNotEmpty() && Match.find(t, tn, emptyList(), p.callWord, emptyList()).nameFound
            emit(JSONObject().put("type", "trial").put("name", tn).put("text", t.ifEmpty { "(알아듣지 못함)" }).put("ok", ok))
            return
        }

        if (enrolling) {
            if (enrollEar && !(earOn && earOk)) return   // 아직 휴대폰 마이크로 들은 소리는 등록하지 않는다
            val text = if (enrollEar) Engine.recognizeName(seg, hot, ::soundsName) else Engine.recognize(seg, hot)
            val vec = if (dur >= 0.5f) Engine.embed(seg) else null
            // 이름이 비슷하게라도 들렸는지. 화면은 이 값이 거짓이면 세지 않는다
            val hit = text.isNotEmpty() && soundsName(text)
            // 글자는 다르게 들렸어도, 앞서 알아들은 말과 같은 목소리면 목소리로는 쓸 수 있다
            val same = enrollEar && !hit && vec != null && dur in 0.7f..3f && Engine.levelDb(seg) > -32 && Engine.highDb(seg) < -10 &&
                synchronized(enrollSamples) { enrollSamples.mapNotNull { (t, v) -> v?.takeIf { soundsName(t) } } }
                    .let { l -> l.size >= 2 && l.map { Match.cosine(vec, it) }.sortedDescending().take(3).average() >= 0.5 }
            if (enrollEar) p.log("mic", "이어폰 등록(${ear.name}) · 들은 말: “${text.ifEmpty { "-" }}”${if (same) " · 같은 목소리" else ""} · ${soundInfo(seg, dur)}", null, hit || same)
            val idx: Int
            synchronized(enrollSamples) { enrollSamples.add(text to vec); idx = enrollSamples.size - 1 }
            emit(JSONObject().put("type", "enroll").put("idx", idx).put("text", text.ifEmpty { "(알아듣지 못함)" })
                .put("spk", vec != null).put("hit", hit).put("same", same).put("db", Engine.levelDb(seg).toInt()).put("sec", (dur * 10).toInt() / 10.0))
            return
        }
        if (navStage > 0) {
            try { handleNav(seg, dur) } catch (e: Throwable) { endNav("문제가 생겨 내비를 취소했어요") }
            return
        }
        // 길게 이어지는 말(대화·TV)은 부르는 소리가 아니다
        if (p.startOnly && dur > 4.5f) return

        val cmdMode = pendingOpen || audioNow < commandUntil
        // 명령을 기다릴 때 내 목소리가 아닌 소리(잡음·TV)는 제미나이에 보내지 않고 계속 기다린다
        // (보내면 답이 올 때까지 2~6초 동안 진짜 명령 처리가 밀린다. 기준은 명령 확인 때와 같다)
        if (pendingOpen && p.threshold > 0f && myVecs().isNotEmpty()) {
            val s = Engine.embed(seg)?.let { v -> myVecs().map { Match.cosine(v, it) }.sortedDescending().take(3).average().toFloat() }
            if (s == null || s < p.threshold - 0.1f) {
                p.log("cmd", "내 목소리가 아닌 소리라 건너뛰고 계속 들어요 (${Math.round(dur * 10) / 10.0}초)$via", s, false)
                emit(JSONObject().put("type", "log")); return
            }
        }
        val hw = Engine.hotwords(p.name, p.callWord, cmdMode, callOn)
        // 이어폰: 이름은 이름으로, 띵동 뒤에는 명령으로 들릴 때까지 세 가지 방식으로 듣는다
        // (2026-12-24 시험: 명령 22/40 → 36/40, 다른 말·잡음을 명령으로 들은 것 0/56)
        val text = if (earOn && dur in 0.4f..2.8f) Engine.recognizeName(seg, hw, if (cmdMode) { t -> Match.exactCmd(t, p.callWord) != null } else ::soundsName)
                   else Engine.recognize(seg, hw)
        // 끄는 말: "하이 빅스비" 뒤(이어서 한 말 포함)나 띵동 뒤에만 살핀다. 뚜렷한 명령(전화해·내비)이면 살피지 않는다
        if ((cmdMode && Match.exactCmd(text, p.callWord) == null) || audioNow < bixbyUntil ||
            Match.isOff(text) || (Match.bixby(text, p.name) && dur > 1.6f)) {
            heardOff(seg, dur, oneBreath = !cmdMode && Match.bixby(text, p.name) && dur > 1.6f)?.let { runHeard(it); return }
            // 다른 대화일 수 있으므로 글자는 적지 않는다
            if (audioNow < bixbyUntil && !cmdMode && !Match.bixby(text, p.name) && !soundsName(text) && offByGemini(seg, dur, text)) return
        }
        // "하이 빅스비"는 하이피클과 소리가 비슷하다 → 빅스비에게 맡긴다 (2026-12-24: 가로채서 피클을 열던 문제)
        if (text.isNotEmpty() && (Match.bixby(text, p.name) ||
                (cmdMode && Match.forBixby(text) && Match.command(text, p.callWord, p.callVariants).first == null))) { leaveToBixby(text, seg); return }
        // 이어폰으로 짧게 말했는데 이름으로 안 들렸으면 까닭을 남긴다 (예전에는 아무 기록도 없었다)
        // 다른 대화 내용은 적지 않도록, 이름과 조금이라도 비슷하거나 빈칸일 때만 글자를 남긴다
        if (earOn && !cmdMode && dur in 0.5f..2.5f && System.currentTimeMillis() - lastMiss > 4000 &&
            !(text.isNotEmpty() && Match.find(text, p.name, p.nameVariants, p.callWord, p.callVariants, loose = true).nameFound)) {
            lastMiss = System.currentTimeMillis()
            val w = if (text.isEmpty()) "빈칸" else if (Match.nameLike(text, p.name) >= 0.35f) "“$text”" else "다른 말"
            p.log("mic", "이름으로 안 들림: $w · ${soundInfo(seg, dur)}", null, false)
            emit(JSONObject().put("type", "log"))
        }
        // 휴대폰 마이크도 이름과 비슷한데 놓친 말은 남긴다. 다른 대화는 글자도 횟수도 적지 않는다
        if (!earOn && !cmdMode && text.isNotEmpty() && dur in 0.5f..2.5f && System.currentTimeMillis() - lastMiss > 4000 &&
            Match.nameLike(text, p.name) >= 0.45f && !Match.find(text, p.name, p.nameVariants, p.callWord, p.callVariants, loose = true).nameFound) {
            lastMiss = System.currentTimeMillis()
            p.log("mic", "이름으로 안 들림: “$text” · ${soundInfo(seg, dur)}", null, false)
            emit(JSONObject().put("type", "log"))
        }
        val gem = p.geminiReady
        // 빠른 길을 못 탄 까닭을 알 수 있게, 휴대폰 엔진이 들은 말과 길이를 기록에 붙인다
        val own = " · 휴대폰: “${text.ifEmpty { "-" }}” ${Math.round(dur * 10) / 10.0}초"

        // 빠른 길: 휴대폰 엔진이 짧고 또렷하게 들은 "내비"·"전화해"는 제미나이를 기다리지 않는다
        if (cmdMode) {
            val quick = Match.exactCmd(text, p.callWord)
            if (quick != null) {
                emit(JSONObject().put("type", "heard").put("text", text).put("hit", true))
                if (!voiceOk(seg, quick, text, relaxed = true)) { missed("목소리가 달라 명령을 받지 않았어요"); return }
                commandUntil = 0; pendingOpen = false
                act(quick, "$text · 휴대폰이 바로 확인"); return
            }
        }

        // ✦ 제미나이: 띵동 뒤 명령
        if (cmdMode && gem) {
            val r = Gemini.ask(p, seg, wake = false)
            if (r != null) {
                emit(JSONObject().put("type", "heard").put("text", "✦ ${r.heard}").put("hit", r.cmd != null))
                val c = r.cmd
                // '끊어'·'녹음 꺼'는 이름과 한 번에 말할 때만
                val ok = c != null && (c != "hangup" && c != "micOff" || r.name)
                if (ok && c != null) {
                    if (!voiceOk(seg, c, "✦ ${r.heard}", relaxed = true)) { missed("목소리가 달라 명령을 받지 않았어요"); return }
                    commandUntil = 0; pendingOpen = false
                    act(c, "✦ ${r.heard} · 제미나이 ${Gemini.lastMs / 100 / 10.0}초$own", r.dest, r.destZh); return
                }
                if (Match.bixby(r.heard, p.name) || Match.forBixby(r.heard)) { leaveToBixby("✦ ${r.heard}", seg); return }
                // 이름만 한 번 더 불렀으면 피클을 열지 않고 명령을 다시 기다린다
                if (r.name && voiceOk(seg, "open", "✦ ${r.heard}", relaxed = true)) { beginWait("✦ ${r.heard} · 다시 부름"); return }
                // “00:00”처럼 한글이 하나도 없으면 말이 아니라 잡음이다 → 실패로 적지 않고 계속 기다린다
                if (r.heard.none { it in '가'..'힣' } && !(p.threshold > 0f && dur >= 0.5f && Engine.levelDb(seg) > -30)) {
                    p.log("cmd", "말이 아닌 소리라 계속 기다려요 (${Math.round(dur * 10) / 10.0}초 · 소리 ${Engine.levelDb(seg).toInt()}dB)$via", null, false)
                    giveMore(); emit(JSONObject().put("type", "log")); return
                }
                missed("명령을 못 알아들었어요 (제미나이: “${r.heard.ifEmpty { "들리지 않음" }}”, ${Gemini.lastMs / 100 / 10.0}초$own)")
                emit(JSONObject().put("type", "log")); return
            }
            p.log("cmd", "제미나이 없이 처리 (${Gemini.lastError})", null, false); emit(JSONObject().put("type", "log"))
        }

        // ✦ 제미나이: '이름'이 비슷하게만 들려도 → 내 목소리 확인 → 제미나이가 이름·명령 판단
        if (!cmdMode && gem && text.isNotEmpty()) {
            val loose = Match.find(text, p.name, p.nameVariants, p.callWord, p.callVariants, loose = true)
            if (loose.nameFound) {
                val k0 = loose.cmd ?: "open"
                if (p.startOnly && loose.start > 3) { reject(k0, "$text · 대화 속 이름이라 무시", null); return }
                val snr0 = 20 * log10(peak / maxOf(noiseFloor, 30.0))
                if (p.nearDb > 0f && snr0 < p.nearDb) { reject(k0, "$text · 멀리서 들린 소리(${snr0.toInt()}dB)라 무시", null); return }
                if (!voiceOk(seg, k0, text, relaxed = false)) { nearMiss(text); return }
                // 빠른 길: 이름을 글자 그대로 또렷하게 들었고 내 목소리도 맞으면 제미나이를 기다리지 않는다.
                // 이름만 들렸는데 말이 길면(1.5초 넘게) 뒤에 명령이 있었을 수 있으니 제미나이에게 묻는다
                // 조금 다르게 들렸어도(에피클·아이비클) 내 목소리가 확실하면(기준 + 20%) 같은 빠른 길로 간다
                val sure = p.threshold > 0f && (lastScore ?: 0f) >= p.threshold + 0.2f
                if (Match.exactName(text, p.name, p.nameVariants) || sure) {
                    val s = Match.find(text, p.name, p.nameVariants, p.callWord, p.callVariants)
                    if (s.nameFound && s.dest == null && s.cmd != null && s.extra <= 2) { pendingOpen = false; act(s.cmd, "$text · 휴대폰이 바로 확인"); return }
                    if (s.nameFound && s.dest == null && s.cmd == null && s.extra == 0 && dur <= 1.5f) { beginWait("$text · 휴대폰이 바로 확인"); return }
                    if (sure && dur <= 1.5f && Match.nameLike(text, p.name) >= 0.64f) { beginWait("$text · 휴대폰이 바로 확인"); return }
                }
                val r = Gemini.ask(p, seg, wake = true)
                if (r != null) {
                    emit(JSONObject().put("type", "heard").put("text", "✦ ${r.heard}").put("hit", r.name))
                    if (Match.bixby(r.heard, p.name)) { leaveToBixby("✦ ${r.heard}", seg); return }
                    // 제미나이가 이름이라고 해도, 받아 적은 말에 이름과 비슷한 소리가 없으면 믿지 않는다
                    if (!r.name || !Match.find(r.heard, p.name, emptyList(), p.callWord, emptyList(), loose = true).nameFound) { reject(k0, "$text · 제미나이: 호출 아님(“${r.heard}”, ${Gemini.lastMs / 100 / 10.0}초)", lastScore); return }
                    // 제미나이가 이름이라고 확인한 발음을 외워 둔다 → 다음부터는 바로 반응
                    val t = Match.norm(text)
                    if (p.learn && r.cmd == null && dur <= 1.5f && Match.norm(r.heard) == Match.norm(p.name) &&
                        t.length in 3..Match.norm(p.name).length + 1 && t !in p.nameVariants && Match.nameLike(t, p.name) >= 0.55f)
                        p.nameVariants = (p.nameVariants + t).takeLast(12)
                    val c = r.cmd
                    if (c != null) { pendingOpen = false; act(c, "✦ ${r.heard} · 제미나이 ${Gemini.lastMs / 100 / 10.0}초$own", r.dest, r.destZh); return }
                    beginWait("✦ ${r.heard} · 제미나이 ${Gemini.lastMs / 100 / 10.0}초$own"); return
                }
                p.log("cmd", "제미나이 없이 처리 (${Gemini.lastError})", null, false); emit(JSONObject().put("type", "log"))
                // 실패 → 아래 휴대폰 엔진(엄격한 기준)으로. 목소리는 이미 확인함
                val hitS = Match.find(text, p.name, p.nameVariants, p.callWord, p.callVariants)
                if (!hitS.nameFound) return
                if (p.startOnly && (hitS.start > 2 || hitS.extra > 4)) { reject(hitS.cmd ?: "open", "$text · 대화 속 이름이라 무시", null); return }
                if (hitS.cmd != null) { pendingOpen = false; act(hitS.cmd, text, hitS.dest); return }
                beginWait(text); return
            }
            return
        }
        if (text.isEmpty()) {
            if (cmdMode) {
                val what = "명령을 못 알아들었어요 (소리 ${Engine.levelDb(seg).toInt()}dB)"
                if (dur >= 0.5f && Engine.levelDb(seg) > -35) missed(what) else { giveMore(); p.log("cmd", what, null, false); emit(JSONObject().put("type", "log")) }
            }
            return
        }
        lastHeard = text

        // 두 단계 호출: 이름을 부른 뒤 정해 둔 시간 안에 하는 명령 ('연락줘', '녹음 켜/꺼')
        if (cmdMode) {
            val dest = Match.destIn(text)
            val cmd = if (dest != null) "nav" else Match.command(text, p.callWord, p.callVariants, loose = true).first
            // '끊어'는 띵동 뒤에 따로 말하면 안 받는다: 반드시 '짱구야 끊어'를 한 번에
            // '녹음 꺼'도 '짱구야 녹음꺼'를 한 번에 말할 때만
            if (cmd != null && cmd != "hangup" && cmd != "micOff") {
                emit(JSONObject().put("type", "heard").put("text", text).put("hit", true))
                if (!voiceOk(seg, cmd, text, relaxed = true)) { missed("목소리가 달라 명령을 받지 않았어요"); return }
                commandUntil = 0; pendingOpen = false
                act(cmd, text, dest)
                return
            }
        }

        val hit = Match.find(text, p.name, p.nameVariants, p.callWord, p.callVariants)
        emit(JSONObject().put("type", "heard").put("text", text).put("hit", hit.nameFound))
        if (!hit.nameFound) {
            if (cmdMode) missed("명령을 못 알아들었어요: “$text”")
            return
        }
        val kind = hit.cmd ?: "open"
        // 피클은 음성 대화 뒤에도 휴대폰을 '통화 중' 상태로 둘 때가 있어, 통화 중이라고 '연락해'를 막지 않는다.
        // 진짜 통화 중이면 통화 버튼이 화면에 없으니, 자리 짐작 없이 글자·배운 버튼으로만 찾는다 (TapService)

        // 1) 문장 맨 앞에서 짧게 불렀는지 (TV·남의 대화 속 이름은 무시)
        if (p.startOnly && (hit.start > 2 || hit.extra > 4)) {
            reject(kind, "$text · 대화 속 이름이라 무시", null); return
        }
        // 2) 가까이서 또렷하게 말했는지
        val snr = 20 * log10(peak / maxOf(noiseFloor, 30.0))
        if (p.nearDb > 0f && snr < p.nearDb) {
            reject(kind, "$text · 멀리서 들린 소리(${snr.toInt()}dB)라 무시", null); return
        }
        // 3) 내 목소리인지
        if (!voiceOk(seg, kind, text, relaxed = false)) { nearMiss(text); return }
        if (hit.cmd != null) { pendingOpen = false; act(kind, text, hit.dest); return }
        beginWait(text)
    }

    /**
     * 이름만 불렀으면: '띵동' → 정해 둔 시간(기본 5초) 동안 명령을 먼저 듣고, 없으면 앱만 연다
     * (앱을 먼저 열면 화면 전환 중 마이크를 놓치거나 다른 앱이 마이크를 가져갈 수 있어서)
     */
    private fun beginWait(text: String) {
        Actions.wakeBeep(this)
        ignoreFrom = System.currentTimeMillis()   // 띵동 전에 이미 한 말(밀린 소리)은 명령으로 듣는다
        ignoreUntil = System.currentTimeMillis() + Actions.WAKE_MS + (if (earOn) 450 else 200)   // 띵동 소리는 듣지 않기 (무선 이어폰은 소리가 늦게 나온다)
        cmdZeroFrames = 0; cmdLoudest = 0.0; moreGiven = false; retries = 0; waitId++
        // 무선 이어폰은 띵동도 말소리도 늦게 오가므로 2초 더 기다린다
        val wait = p.cmdWaitSec + if (earOn) 2 else 0
        commandUntil = System.currentTimeMillis() + Actions.WAKE_MS + wait * 1000L
        pendingOpen = true
        p.log("open", "$text · 명령을 기다려요 (${wait}초)$via", lastScore, true)
        emit(JSONObject().put("type", "cmdmode")).also { emit(JSONObject().put("type", "log")) }
    }

    /** 내 목소리였는데 못 알아들었으면, 한 번 더 말할 수 있게 지금부터 3초를 더 기다린다 (한 번만) */
    private fun giveMore() {
        if (!pendingOpen || moreGiven) return
        moreGiven = true
        commandUntil = maxOf(commandUntil, System.currentTimeMillis() + 3000)
    }

    /** 못 알아들었다는 '삑'. 그 소리는 듣지 않는다 */
    private fun failSound() {
        Actions.failBeep(this)
        ignoreFrom = System.currentTimeMillis()
        ignoreUntil = ignoreFrom + Actions.FAIL_MS + (if (earOn) 450 else 200)
    }
    /** 이름은 또렷했는데 목소리 일치가 조금 모자라 넘겼을 때도 알린다. 많이 다르면 다른 사람이므로 조용히 넘긴다 */
    private fun nearMiss(text: String) {
        val s = lastScore ?: return
        if (p.threshold > 0f && s >= p.threshold - 0.15f && Match.exactName(text, p.name, p.nameVariants)) failSound()
    }
    /** 지금까지 "재시도"를 말한 횟수와, 늦게 끝난 안내가 새 기다림을 건드리지 않게 하는 번호 */
    private var retries = 0
    @Volatile private var waitId = 0
    /**
     * 띵동 뒤의 명령(전화해·내비)을 못 알아들었을 때 (2026-12-25 사용자 지정):
     * 삑 → "재시도" → 다시 기다림. 재시도 세 번도 실패하면 "호출 실패"를 알리고 처음(이름 부르기)으로 돌아간다. 피클은 열지 않는다
     */
    private fun missed(why: String) {
        if (!pendingOpen) return
        val id = ++waitId
        val last = retries >= MAX_RETRY
        val wait = p.cmdWaitSec + if (earOn) 2 else 0
        if (last) { pendingOpen = false; commandUntil = 0 }
        else { retries++; commandUntil = System.currentTimeMillis() + 60000L; moreGiven = false }   // 안내가 끝나면 아래에서 다시 정한다
        ignoreFrom = 0L; ignoreUntil = Long.MAX_VALUE   // 안내하는 동안의 소리는 듣지 않는다
        p.log("cmd", "$why · " + (if (last) "재시도 ${MAX_RETRY}번 모두 실패 → 처음부터" else "재시도 $retries/$MAX_RETRY (${wait}초)") + via, null, false)
        emit(JSONObject().put("type", "log"))
        Actions.failBeep(this)
        Thread.sleep(Actions.FAIL_MS + 120)
        Speaker.say(this, if (last) "호출 실패. 처음부터 다시 호출해 주세요" else "재시도") {
            if (id != waitId) return@say
            val now = System.currentTimeMillis()
            ignoreUntil = now + (if (earOn) 450 else 200)
            if (!last && pendingOpen) { cmdZeroFrames = 0; cmdLoudest = 0.0; commandUntil = ignoreUntil + wait * 1000L }
        }
    }

    private var lastScore: Float? = null

    /** 등록한 목소리 중 가장 비슷한 3개의 평균으로 내 목소리인지 확인 */
    private fun voiceOk(seg: FloatArray, kind: String, text: String, relaxed: Boolean): Boolean {
        lastScore = null
        if (p.threshold <= 0f) return true
        val th = p.threshold - if (relaxed) 0.1f else 0f
        val vecs = myVecs()
        if (vecs.isEmpty()) { reject(kind, "$text · 목소리 미등록", null); return false }
        val v = Engine.embed(seg)
        if (v == null) { reject(kind, "$text · 목소리 확인 불가(너무 짧음)", null); return false }
        val score = vecs.map { Match.cosine(v, it) }.sortedDescending().take(3).average().toFloat()
        lastScore = score
        if (score < th) { reject(kind, "$text · 다른 목소리", score); return false }
        if (!relaxed && p.learn && score >= th + 0.1f) {
            val list = vecs.toMutableList(); list.add(v)
            while (list.size > 15) list.removeAt(5)
            if (earOn && p.earVecs(ear.name).isNotEmpty()) p.setEarVecs(ear.name, list) else p.voiceVecs = list
        }
        return true
    }

    /** 이 앱 마이크가 휴대폰에 의해 막혔는지 (안드로이드 10+) */
    private fun mySilenced(): Boolean = try {
        if (android.os.Build.VERSION.SDK_INT < 29) false
        else getSystemService(AudioManager::class.java).activeRecordingConfigurations
            .any { it.clientAudioSessionId == mySession && it.isClientSilenced }
    } catch (_: Exception) { false }

    private fun modeName(m: Int) = when (m) {
        AudioManager.MODE_IN_CALL -> "전화 통화 중"
        AudioManager.MODE_IN_COMMUNICATION -> "앱이 통화 모드를 쓰는 중"
        else -> "일반 상태"
    }

    /** 이 앱 말고 다른 앱(피클)이 지금 마이크로 녹음 중인지. 알 수 없으면 null */
    private fun otherRecording(): Boolean? = try {
        val list = getSystemService(AudioManager::class.java).activeRecordingConfigurations
        if (list.isEmpty()) null else list.any { it.clientAudioSessionId != mySession }
    } catch (_: Exception) { null }

    // ---------- 내비 대화: 어디로 갈까요? → (장소) 맞나요? → 내비 열기 ----------
    /** 말하는 동안은 듣지 않고, 말이 끝나면 소리를 비운 뒤 다시 듣는다 */
    private fun say(text: String, then: () -> Unit = {}) {
        navUntil = Long.MAX_VALUE
        ignoreFrom = 0L; ignoreUntil = Long.MAX_VALUE
        emit(JSONObject().put("type", "navsay").put("text", text))
        Speaker.say(this, text.replace(Regex("\\s*\\([^)]*\\)"), "")) {   // 괄호 안 한자는 읽지 않는다
             flushAt = System.currentTimeMillis() + 250; then() }
    }
    private fun navLog(text: String, ok: Boolean, score: Float? = null) { p.log("nav", text, score, ok); emit(JSONObject().put("type", "log")) }
    private fun navListen() { navUntil = System.currentTimeMillis() + 9000L }

    private fun beginNav(text: String, dest: String?, zh: String?) {
        commandUntil = 0; pendingOpen = false; navTries = 0; navFound = null
        val a = Nav.current(this, p)
        navLog("$text · ${a.label}", true, lastScore)
        if (!Nav.installed(this, a)) { endNav("${a.label} 앱이 없어요. 피클 호출의 내비 설정에서 다른 앱을 골라 주세요"); return }
        if (!Nav.ready(p, a)) { endNav("${a.label} 키가 없어요. 피클 호출의 내비 설정에서 키를 넣어 주세요"); return }
        if (dest.isNullOrBlank()) askDest("어디로 갈까요?") else findPlace(dest, zh)
    }

    private fun askDest(q: String) { navStage = 1; say(q) { navListen() } }

    private fun endNav(msg: String) {
        navStage = 0; navFound = null
        navLog(msg, false); say(msg)
    }

    /** "취소"·"취소해": 내비를 그만두고 이름 부르기를 기다리는 처음 상태로 돌아간다 */
    private fun cancelNav(heard: String) {
        navStage = 0; navFound = null; navTries = 0
        pendingOpen = false; commandUntil = 0; waitId++
        navLog("내비를 취소했어요 (“$heard”) → ‘${p.name}’ 부르기를 기다려요$via", true, lastScore)
        ignoreFrom = 0L; ignoreUntil = Long.MAX_VALUE
        Actions.wakeBeep(this); Thread.sleep(Actions.WAKE_MS)
        say("취소했어요")
    }

    /** 못 알아들었으면 두 번까지 다시 묻는다 */
    private fun again(q: String) {
        if (++navTries > 2) endNav("잘 못 알아들어서 내비를 취소했어요") else say(q) { navListen() }
    }

    private fun findPlace(ko: String, zh: String?) {
        val a = Nav.current(this, p)
        val d = Nav.resolve(this, p, a, ko, zh)
        if (d == null) {
            navLog("장소를 못 찾았어요" + if (Nav.lastError.isNotEmpty()) " (${Nav.lastError})" else "", false)
            navStage = 1; again("장소를 못 찾았어요. 다시 말해 주세요"); return
        }
        if (Nav.lastError.isNotEmpty()) navLog("장소 찾기 문제: ${Nav.lastError}", false)
        navFound = d
        if (!p.navConfirm) { goNav(); return }
        navStage = 2
        // 중국어 주소는 한국어 목소리로 읽을 수 없어 이름만 말한다
        val where = if (a.region == "kr" && d.addr.isNotBlank()) ", " + d.addr.split(" ").take(3).joinToString(" ") else ""
        say("${d.name}$where. 맞나요?") { navListen() }
    }

    private fun goNav() {
        val d = navFound ?: return
        navStage = 0; navFound = null
        p.navPlace = d.json()
        navLog("${Nav.current(this, p).label} 안내 시작", true)
        say("안내를 시작할게요")
        Actions.fire(this, "nav")
    }

    private fun handleNav(seg: FloatArray, dur: Float) {
        // "취소"는 짧아서 이어폰으로는 자주 놓친다 → 취소만 따로 세 가지 방식으로 듣는다
        // (2026-12-25 시험: 이어폰 흉내 6/20 → 19/20, 휴대폰 17/20 → 20/20, 장소 이름을 취소로 들은 것 0/40)
        val off = if (dur in 0.3f..2.5f) Engine.recognizeName(seg, Engine.cancelWords(), Match::saidCancel) else ""
        // 취소는 목소리가 덜 맞아도 받는다. 시끄러운 곳에서 그만둘 수 없으면 곤란하고, 잘못 받아도 다시 부르면 된다
        if (Match.saidCancel(off)) { cancelNav(off); return }
        val local = Engine.recognize(seg, "")
        // '응'처럼 아주 짧은 대답은 목소리 특징을 잴 수 없어 확인을 건너뛴다
        if (dur >= 1.0f && !voiceOk(seg, "nav", "내비 대답", relaxed = true)) return
        navUntil = Long.MAX_VALUE
        emit(JSONObject().put("type", "heard").put("text", local.ifEmpty { "…" }).put("hit", true))
        if (navStage == 2) {
            var ans = Match.yesNo(local); var ko = ""; var zh = ""
            if (ans == null && p.geminiReady) Gemini.askNav(p, seg, navFound?.name ?: "")?.let { ans = it.kind; ko = it.dest; zh = it.destZh }
            when (ans) {
                "yes" -> goNav()
                "no" -> askDest("그럼 어디로 갈까요?")
                "dest" -> if (ko.isNotBlank()) findPlace(ko, zh) else askDest("그럼 어디로 갈까요?")
                "cancel" -> cancelNav(local.ifEmpty { "✦ 취소" })
                else -> again("맞으면 응, 아니면 아니라고 말해 주세요")
            }
            return
        }
        if (Match.isCancel(local)) { cancelNav(local); return }
        val r = if (p.geminiReady) Gemini.askNav(p, seg, null) else null
        if (r?.kind == "cancel") { cancelNav("✦ ${r.heard}"); return }
        // 제미나이가 '목적지 없음'이라고 하면 믿고, 연결이 안 됐을 때만 휴대폰 엔진이 들은 말을 쓴다
        val ko = if (r != null) r.dest else Match.cleanDest(local)
        if (ko.length < 2) again("다시 한 번 말해 주세요") else findPlace(ko, r?.destZh)
    }

    private fun act(kind: String, text: String, dest: String? = null, zh: String? = null) {
        ignoreFrom = 0L
        waitId++
        if (kind == "nav" || kind == "call" || kind == "callSpk") lastDirect = System.currentTimeMillis()
        if (kind == "nav") {
            Actions.wakeBeep(this); ignoreUntil = Long.MAX_VALUE; Thread.sleep(Actions.WAKE_MS)   // 띵동이 끝난 뒤에 묻는다
            ignoreUntil = 0L; beginNav(text, dest, zh); return
        }
        // '녹음 꺼': 녹음 중이 아니면 🎤를 누르지 않는다 (같은 버튼이라 누르면 오히려 녹음이 켜짐)
        if (kind == "micOff") {
            val rec = if (callOn) null else otherRecording()
            val recording = rec ?: p.micState
            if (!recording) {
                reject(kind, "$text · 녹음 중이 아니라서 🎤를 누르지 않았어요", lastScore)
                ignoreUntil = System.currentTimeMillis() + 800L
                return
            }
        }
        if (kind == "micOn") {
            val rec = if (callOn) null else otherRecording()
            if (rec == true && p.micState) {
                reject(kind, "$text · 이미 녹음 중이라 🎤를 누르지 않았어요", lastScore)
                ignoreUntil = System.currentTimeMillis() + 800L
                return
            }
        }
        if (kind == "micOn") p.micState = true
        if (kind == "micOff") p.micState = false
        p.log(kind, text + via, lastScore, true)
        emit(JSONObject().put("type", "log"))
        // 통화만 마이크를 잠시 내려놓는다 (피클 통화와 겹치지 않게). 나머지는 계속 듣는다
        if (kind == "call" || kind == "callSpk") pausedUntil = System.currentTimeMillis() + 8000L
        else ignoreUntil = System.currentTimeMillis() + 1200L
        Actions.fire(this, kind)
    }

    private fun reject(kind: String, why: String, score: Float?) {
        p.log(kind, why + via, score, false)
        emit(JSONObject().put("type", "log"))
    }
}
