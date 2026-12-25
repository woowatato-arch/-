package com.siwhan.picklecall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 내비 대화: "어디로 갈까요?" → 목적지 → "맞나요?" → 내비 열기.
 * 대화하는 동안만 마이크를 켜고, 끝나면 스스로 꺼진다. 말은 제미나이가 알아듣는다 (2026-12-25 항상 듣기를 없앰)
 */
class NavTalk : Service() {
    companion object {
        /** 대화 중인지 / 첫 질문을 시작했는지 / 이어폰으로 말하고 듣는 중인지 */
        @Volatile var busy = false
        @Volatile var asked = false
        @Volatile var earOn = false
        private const val STOP = "stop"
        private const val RATE = 16000

        fun start(ctx: Context, from: String): Boolean = try {
            asked = false
            ctx.startForegroundService(Intent(ctx, NavTalk::class.java).putExtra("from", from)); true
        } catch (_: Exception) { false }
    }

    private lateinit var p: Prefs
    private var worker: Thread? = null
    @Volatile private var quit = false
    private var earAlt = false
    private val am get() = getSystemService(AudioManager::class.java)

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); p = Prefs(this) }
    override fun onDestroy() { quit = true; super.onDestroy() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { quit = true; if (worker == null) stopSelf(); return START_NOT_STICKY }
        if (!foreground()) { log("마이크를 켤 수 없어 내비 대화를 시작하지 못했어요", false); stopSelf(); return START_NOT_STICKY }
        if (worker != null) return START_NOT_STICKY   // 이미 대화 중
        quit = false; busy = true
        val from = intent?.getStringExtra("from") ?: "내비"
        worker = Thread({
            val wl = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "picklecall:nav")
            wl.acquire(4 * 60_000L)
            val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build()).build()
            var go = false
            try { am.requestAudioFocus(focus); go = talk(from) }
            catch (e: Exception) { log("내비 대화가 멈췄어요 (${e.javaClass.simpleName})", false) }
            finally {
                dropEar()
                try { am.abandonAudioFocusRequest(focus) } catch (_: Exception) {}
                if (go) Actions.fire(applicationContext, "nav")
                busy = false; asked = true
                try { wl.release() } catch (_: Exception) {}
                android.os.Handler(mainLooper).post { worker = null; Speaker.close(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
                Bus.emit(JSONObject().put("type", "refresh"))
            }
        }, "pickle-nav").also { it.start() }
        return START_NOT_STICKY
    }

    private fun foreground(): Boolean = try {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("nav", "내비 대화", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, NavTalk::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "nav").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("목적지를 듣고 있어요").setContentText("그만두려면 “취소”라고 말해요").setOngoing(true)
            .addAction(Notification.Action.Builder(null, "그만두기", stop).build()).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1, n)
        true
    } catch (_: Exception) { false }

    // ---------- 대화 ----------
    /** 내비를 열어야 하면 true */
    private fun talk(from: String): Boolean {
        val a = Nav.current(this, p)
        log("$from · ${a.label}", true)
        if (!Nav.installed(this, a)) return fail("${a.label} 앱이 없어요. 내비 설정에서 다른 앱을 골라 주세요")
        if (!Nav.ready(p, a)) return fail("${a.label} 키가 없어요. 내비 설정에서 키를 넣어 주세요")
        if (p.geminiKey.isBlank()) return fail("제미나이 키가 없어요. 내비 설정에서 키를 넣어 주세요")
        takeEar()
        Actions.wakeBeep(this); Thread.sleep(Actions.WAKE_MS + 60)
        var q = "어디로 갈까요?"
        var found: Place? = null
        var miss = 0; var silent = 0; var broken = 0; var noise = 0; var ask = true
        for (turn in 1..16) {
            if (quit) break
            asked = true
            if (ask) say(q)
            ask = true
            val ep = listen()
            if (quit) break
            if (!ep.speaking) {
                // 이어폰에서 아무 소리도 안 들어오면 다른 방식으로, 그래도 안 되면 휴대폰 마이크로
                if (earOn && ep.peak == 0) {
                    if (!earAlt) { earAlt = true; log("이어폰 마이크에서 소리가 오지 않아 다른 방식으로 열어요", false) }
                    else { dropEar(); log("이어폰 마이크에서 소리가 오지 않아 휴대폰 마이크로 들어요", false) }
                    if (found == null) q = "다시 말해 주세요"
                    continue
                }
                if (++silent >= 2) return fail("대답이 없어서 그만둘게요")
                bad(); if (found == null) q = "목적지를 말해 주세요"
                continue
            }
            val seg = ep.speech()
            val r = Gemini.askNav(p, seg, found?.name)
            if (quit) break
            if (r == null) {
                log("제미나이가 대답하지 못했어요 (${Gemini.lastError})", false)
                if (++broken >= 2) return fail("제미나이에 연결하지 못했어요. 인터넷과 키를 확인해 주세요")
                bad(); q = "다시 한 번 말해 주세요"; continue
            }
            val info = "${seg.size * 10 / RATE / 10.0}초 말 · 제미나이 ${Gemini.lastMs / 100 / 10.0}초" + if (earOn) " · 이어폰 마이크" else ""
            // 안내 방송이나 소음이면 삑 하지 않고 이어서 듣는다 (세 번까지)
            if (r.kind == "none" && r.heard.isBlank() && ++noise <= 3) { log("말이 아닌 소리라 이어서 들어요 · $info", true); ask = false; continue }
            when {
                r.kind == "cancel" -> { log("내비를 취소했어요 · $info", true); Actions.wakeBeep(this); Thread.sleep(Actions.WAKE_MS); say("취소했어요"); return false }
                r.kind == "yes" && found != null -> { log("${a.label} 안내 시작 · $info", true); p.navPlace = found.json(); say("안내를 시작할게요"); return true }
                r.kind == "no" && found != null -> { log("다른 목적지를 다시 물어요 · $info", true); found = null; q = "그럼 어디로 갈까요?" }
                r.kind == "dest" && r.dest.length >= 2 -> {
                    val d = Nav.resolve(this, p, a, r.dest, r.destZh)
                    if (Nav.lastError.isNotEmpty()) log("장소 찾기 문제: ${Nav.lastError}", false)
                    if (d == null) {
                        found = null; log("장소를 못 찾았어요 · $info", false)
                        if (++miss > 3) return fail(GIVE_UP)
                        bad(); q = "장소를 못 찾았어요. 다시 말해 주세요"; continue
                    }
                    log("목적지를 알아들었어요 · $info", true)
                    if (!p.navConfirm) { p.navPlace = d.json(); say("${d.name}. 안내를 시작할게요"); return true }
                    found = d
                    // 중국어 주소는 한국어 목소리로 읽을 수 없어 이름만 말한다
                    q = d.name + (if (a.region == "kr" && d.addr.isNotBlank()) ", " + d.addr.split(" ").take(3).joinToString(" ") else "") + ". 맞나요?"
                }
                else -> {
                    log("못 알아들었어요 · $info", false)
                    if (++miss > 3) return fail(GIVE_UP)
                    bad(); q = if (found != null) "맞으면 응, 아니면 아니라고 말해 주세요" else "다시 한 번 말해 주세요"
                }
            }
        }
        if (quit) log("내비 대화를 그만뒀어요", true) else return fail(GIVE_UP)
        return false
    }
    private val GIVE_UP = "잘 못 알아들었어요. 처음부터 다시 불러 주세요"

    private fun log(t: String, ok: Boolean) { p.log("nav", t, null, ok); Bus.emit(JSONObject().put("type", "log")) }
    private fun bad() { Actions.failBeep(this); Thread.sleep(Actions.FAIL_MS + 120) }
    private fun fail(msg: String): Boolean { log(msg, false); Actions.failBeep(this, force = true); Thread.sleep(Actions.FAIL_MS + 120); say(msg); return false }

    /** 말이 끝날 때까지 기다린다. 괄호 안 한자는 읽지 않는다 */
    private fun say(text: String) {
        Bus.emit(JSONObject().put("type", "navsay").put("text", text))
        val l = CountDownLatch(1)
        Speaker.say(this, text.replace(Regex("\\s*\\([^)]*\\)"), "")) { l.countDown() }
        l.await(20, TimeUnit.SECONDS)
        Thread.sleep(200)   // 스피커에 남은 소리를 듣지 않게
    }

    // ---------- 듣기 ----------
    /** 9초 안에 말이 시작되지 않으면 그대로 돌려준다 (speaking = false) */
    private fun listen(): Endpoint {
        val ep = Endpoint()
        val ar = open() ?: throw IllegalStateException("mic")
        val ns = try { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(ar.audioSessionId)?.apply { enabled = true } else null } catch (_: Exception) { null }
        try {
            ar.startRecording()
            val b = ShortArray(Endpoint.N); val t0 = System.currentTimeMillis()
            while (!quit) {
                var n = 0
                while (n < b.size) { val k = ar.read(b, n, b.size - n); if (k <= 0) throw IllegalStateException("read $k"); n += k }
                if (ep.feed(b)) break
                if (!ep.speaking && System.currentTimeMillis() - t0 > 9000) break
            }
        } finally {
            try { ns?.release() } catch (_: Exception) {}
            try { ar.stop() } catch (_: Exception) {}
            ar.release()
        }
        return ep
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun open(): AudioRecord? = try {
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE)
        val src = if (earOn && earAlt) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val ar = AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        if (ar.state != AudioRecord.STATE_INITIALIZED) { ar.release(); null } else {
            if (earOn && Build.VERSION.SDK_INT >= 31) am.communicationDevice?.let { d ->
                am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == d.type }?.let { ar.preferredDevice = it } }
            ar
        }
    } catch (_: Exception) { null }

    // ---------- 이어폰 ----------
    /**
     * 음악 소리가 나가는 이어폰(차량 포함)이 있으면 그 마이크로 듣는다. 시계처럼 연결만 된 기기는 쓰지 않는다.
     * 무선은 통화용 연결을 켜야 마이크가 들어온다. 5초 안에 안 되면 휴대폰 마이크로 듣는다
     */
    private fun takeEar() {
        earAlt = false; earOn = false
        if (Build.VERSION.SDK_INT < 31) return
        val out = Actions.earDevice(this) ?: return
        val types = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
        val name = out.productName?.toString().orEmpty()
        try {
            val d = am.availableCommunicationDevices.firstOrNull { it.type in types && it.productName?.toString() == name } ?: return
            if (!am.setCommunicationDevice(d)) return
            val t0 = System.currentTimeMillis()
            while (!quit && System.currentTimeMillis() - t0 < 5000) {
                if (am.communicationDevice?.type == d.type) { Thread.sleep(500); earOn = true; log("이어폰 마이크로 들어요 ($name)", true); return }
                Thread.sleep(100)
            }
            am.clearCommunicationDevice(); log("이어폰 마이크가 연결되지 않아 휴대폰 마이크로 들어요 ($name)", false)
        } catch (_: Exception) {}
    }
    private fun dropEar() {
        earOn = false
        if (Build.VERSION.SDK_INT >= 31) try { am.clearCommunicationDevice() } catch (_: Exception) {}
    }
}
