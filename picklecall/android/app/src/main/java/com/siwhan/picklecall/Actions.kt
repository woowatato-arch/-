package com.siwhan.picklecall

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.audiofx.LoudnessEnhancer
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import org.json.JSONObject

/** 이름을 알아들었을 때 할 일: 응답음 → 대상 앱 열기 → (전화줘면) 버튼 자동 누르기 */
object Actions {
    const val NOTI_ID = 7

    /** kind: "open"(앱 열기) / "call"(📞) / "callSpk"(📞 연결되면 스피커 켜기) / "micOn"·"micOff"(🎤) / "hangup"(📵 끊기) */
    fun fire(ctx: Context, asked: String) {
        val withSpk = asked == "callSpk"
        val kind = if (withSpk) "call" else asked
        val call = kind == "call"
        val p = Prefs(ctx)
        // 통화 명령은 이름을 알아들었을 때와 같은 띵동으로 답한다 (2026-12-25)
        if (call) wakeBeep(ctx) else if (p.beep) feedback(ctx)
        if (kind == "spkOn" || kind == "spkOff") { speaker(ctx, kind == "spkOn"); return }
        val nav = if (kind == "nav") Nav.current(ctx, p) else null
        if (nav == null && (p.targetPkg.isEmpty() || ctx.packageManager.getLaunchIntentForPackage(p.targetPkg) == null)) {
            p.log("error", "실행할 앱이 정해지지 않았어요", null, false)
            ListenService.emit(JSONObject().put("type", "log"))
            return
        }
        when (kind) {
            "call" -> TapService.arm(ctx, p.targetPkg, "call", p.tapTexts, speakerOn = withSpk)
            // 카카오내비·구글 지도는 스스로 안내를 시작한다. 나머지는 '안내 시작' 버튼을 찾아 눌러 준다
            "nav" -> if (p.navAutoTap && nav!!.id !in listOf("kakaonavi", "google") && TapService.enabled(ctx)) TapService.arm(ctx, nav.pkg, "nav", "")
            "micOn" -> TapService.arm(ctx, p.targetPkg, "mic", "")
            "micOff" -> TapService.arm(ctx, p.targetPkg, "mic", "", cleanName = p.name)
            "hangup" -> TapService.arm(ctx, p.targetPkg, "end", "")
        }

        // 꺼진 화면도 잠깐 켠다
        try {
            @Suppress("DEPRECATION")
            val wl = ctx.getSystemService(PowerManager::class.java).newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "picklecall:wake")
            wl.acquire(4000)
        } catch (_: Exception) {}

        val wake = Intent(ctx, WakeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("call", kind != "open").putExtra("kind", kind)
        // 보조 통로: 바로 열지 못하는 기기에서는 알림(전체 화면)으로 연다
        val pi = PendingIntent.getActivity(ctx, 3, wake,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, "alert")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("${nav?.label ?: p.targetLabel.ifEmpty { "앱" }} " + when (kind) {
                "call" -> "통화하기"; "micOn" -> "녹음 켜기"; "micOff" -> "녹음 끄기"; "hangup" -> "통화 끊기"; else -> "열기" })
            .setContentText("눌러서 열기")
            .setCategory(Notification.CATEGORY_CALL)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .setTimeoutAfter(15000)
            .build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(NOTI_ID, n) } catch (_: Exception) {}
        // 플립이 접혀 있으면 안쪽 화면은 꺼져 있어 호출 화면(카메라)이 보이지 않는다 → 커버 화면에 띄운다
        Fold.start(ctx)
        val cover = Fold.coverId(ctx)
        if (cover == null) { startWake(ctx, wake, null); return }
        // 경첩 각도를 모르면 화면이 켜질 때까지 잠깐 기다렸다가 어느 화면이 켜졌는지 보고 정한다
        val delay = if (Fold.angle >= 0f) 0L else 400L
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            startWake(ctx, wake, if (Fold.folded(ctx)) cover else null)
        }, delay)
    }

    private fun startWake(ctx: Context, wake: Intent, display: Int?) {
        if (display != null) {
            Prefs(ctx).log("open", "접힌 상태 → 커버 화면에 호출 화면을 띄워요", null, true)
            try {
                val o = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(display)
                ctx.startActivity(wake, o.toBundle()); return
            } catch (e: Exception) {
                Prefs(ctx).log("error", "커버 화면에 띄우지 못했어요 (${e.javaClass.simpleName}) · 굿락 멀티스타 → 런처 위젯에 ‘피클 호출’도 켜 주세요", null, false)
            }
        }
        try { ctx.startActivity(wake) } catch (_: Exception) {}
    }

    /**
     * 통화 스피커 켜기/끄기: ① 휴대폰 소리 경로를 직접 바꿔 보고 ② 안 바뀌면 피클 통화 화면의 🔊 버튼을 누른다
     */
    fun speaker(ctx: Context, on: Boolean) {
        // 휴대폰 소리 경로를 직접 바꾸면 '바뀌었다'고만 하고 실제 통화 소리는 안 바뀌는 경우가 있어,
        // 지금 떠 있는 통화 화면(피클 또는 전화 앱)의 🔊 스피커 버튼을 바로 누른다
        TapService.arm(ctx, Prefs(ctx).targetPkg, "spk", "", spkWant = on)
    }

    private val EAR_TYPES = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET, 26 /* BLE_HEADSET */)

    /** 연결된 이어폰(블루투스·유선) — 없으면 null */
    fun earDevice(ctx: Context): AudioDeviceInfo? = try {
        ctx.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type in EAR_TYPES }
    } catch (_: Exception) { null }

    private fun speakerDevice(ctx: Context): AudioDeviceInfo? = try {
        ctx.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
    } catch (_: Exception) { null }

    /** '띵동' 길이(ms). 이 시간 동안은 마이크가 자기 소리를 듣지 않게 한다 */
    const val WAKE_MS = 560L

    /** 실행할 때 짧은 '띡' */
    private fun feedback(ctx: Context) {
        play(ctx, chime(listOf(1568.0 to 0.13)))
        vibrate(ctx, longArrayOf(0, 60))
    }

    /** 이름을 알아들었을 때 '띵동' (명령을 기다려요). 무음·진동 모드에서도 들리게 미디어 음량으로 */
    fun wakeBeep(ctx: Context, force: Boolean = false) {
        if (!force && !Prefs(ctx).beep) return
        play(ctx, chime(listOf(1318.5 to 0.20, 1046.5 to 0.34)))
        vibrate(ctx, longArrayOf(0, 70, 80, 70))
    }

    /** 못 알아들었을 때 길게 이어지는 '삐이익' (2026-12-25 사용자 선택). 띵동은 두 음이 울리다 사라지고, 이것은 한 음이 끊기지 않는다. 길이는 WAKE_MS 안쪽 */
    fun failBeep(ctx: Context, force: Boolean = false) {
        if (!force && !Prefs(ctx).beep) return
        play(ctx, buzz())
        vibrate(ctx, longArrayOf(0, 320))
    }

    private const val SR = 44100

    /** 삐이익: 0.52초 동안 크기가 줄지 않고, 끝에서 살짝 내려가며 끊긴다 */
    private fun buzz(): FloatArray {
        val n = (SR * 0.52).toInt(); var w = 0.0
        return FloatArray(n) { i ->
            val t = i.toDouble() / SR
            val f = if (t < 0.36) 880.0 else 880.0 - (t - 0.36) / 0.16 * 190.0
            w += 2 * Math.PI * f / SR
            val env = minOf(1.0, t / 0.012, (0.52 - t) / 0.02).coerceAtLeast(0.0)
            // 홀수 배음을 섞어 종소리와 다른 '삐' 소리로
            ((kotlin.math.sin(w) + 0.38 * kotlin.math.sin(3 * w) + 0.16 * kotlin.math.sin(5 * w)) / 1.4 * 0.8 * env).toFloat()
        }
    }

    /** 종소리 같은 음 만들기: (주파수, 길이초) 차례로. 배음을 섞어 작은 스피커에서도 또렷하게 */
    private fun chime(notes: List<Pair<Double, Double>>): FloatArray {
        val total = notes.sumOf { (SR * it.second).toInt() }
        val out = FloatArray(total); var off = 0
        for ((f, sec) in notes) {
            val n = (SR * sec).toInt()
            for (i in 0 until n) {
                val t = i.toDouble() / SR
                val env = minOf(1.0, i / (SR * 0.004)) * kotlin.math.exp(-t * 5.5)
                val w = 2 * Math.PI * f * t
                val v = kotlin.math.sin(w) + 0.45 * kotlin.math.sin(2 * w) + 0.2 * kotlin.math.sin(3 * w)
                out[off + i] += (v * env / 1.65).toFloat()
            }
            off += n
        }
        return out
    }

    /**
     * 소리 내기: ① 크기(%) ② 증폭(dB) — 소리를 압축해 평균 크기를 올리고(찌그러짐 없이),
     * 안드로이드 음량 증폭기(LoudnessEnhancer)로 미디어 음량 최대보다 더 키운다
     */
    private fun play(ctx: Context, wave: FloatArray) {
        val p = Prefs(ctx)
        val vol = p.beepVol / 100f
        val boostDb = p.beepBoost
        val drive = Math.pow(10.0, boostDb / 20.0).toFloat()          // 0dB→1배, 15dB→5.6배
        val norm = kotlin.math.tanh(drive.toDouble()).toFloat()
        val pcm = ShortArray(wave.size) {
            val x = kotlin.math.tanh((wave[it] * drive).toDouble()).toFloat() / norm
            (x * vol * 32000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        // 이어폰 마이크로 듣는 동안에는 통화용 소리로 내야 이어폰에서 들린다
        val viaEar = ListenService.earOn && p.beepRoute != "phone"
        Thread {
            var track: AudioTrack? = null; var le: LoudnessEnhancer? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(if (viaEar) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SR)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2).build()
                track.write(pcm, 0, pcm.size)
                // 호출음 나오는 곳 고르기
                if (!viaEar) when (p.beepRoute) {
                    "phone" -> speakerDevice(ctx)?.let { track.setPreferredDevice(it) }
                    "ear" -> (earDevice(ctx) ?: speakerDevice(ctx))?.let { track.setPreferredDevice(it) }
                }
                if (boostDb > 0) try {
                    le = LoudnessEnhancer(track.audioSessionId).apply {
                        setTargetGain(boostDb * 100); enabled = true }
                } catch (_: Exception) {}
                track.play()
                Thread.sleep(pcm.size * 1000L / SR + 150)
            } catch (_: Exception) {
            } finally {
                try { le?.release() } catch (_: Exception) {}
                try { track?.release() } catch (_: Exception) {}
            }
        }.start()
    }

    private fun vibrate(ctx: Context, vib: LongArray) {
        try {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(vib, -1))
        } catch (_: Exception) {}
    }
}
