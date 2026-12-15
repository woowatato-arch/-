package com.siwhan.picklecall

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import org.json.JSONObject

/** 이름을 알아들었을 때 할 일: 응답음 → 대상 앱 열기 → (전화줘면) 버튼 자동 누르기 */
object Actions {
    const val NOTI_ID = 7

    /** kind: "open"(앱 열기) / "call"(📞) / "micOn"·"micOff"(🎤) */
    fun fire(ctx: Context, kind: String) {
        val call = kind == "call"
        val p = Prefs(ctx)
        if (p.beep) feedback(ctx)
        if (p.targetPkg.isEmpty() || ctx.packageManager.getLaunchIntentForPackage(p.targetPkg) == null) {
            p.log("error", "실행할 앱이 정해지지 않았어요", null, false)
            ListenService.emit(JSONObject().put("type", "log"))
            return
        }
        when (kind) {
            "call" -> TapService.arm(ctx, p.targetPkg, "call", p.tapTexts)
            "micOn", "micOff" -> TapService.arm(ctx, p.targetPkg, "mic", "")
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
            .putExtra("call", kind != "open")
        // 보조 통로: 바로 열지 못하는 기기에서는 알림(전체 화면)으로 연다
        val pi = PendingIntent.getActivity(ctx, 3, wake,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, "alert")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("${p.targetLabel.ifEmpty { "앱" }} " + when (kind) {
                "call" -> "통화하기"; "micOn" -> "녹음 켜기"; "micOff" -> "녹음 끄기"; else -> "열기" })
            .setContentText("눌러서 열기")
            .setCategory(Notification.CATEGORY_CALL)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .setTimeoutAfter(15000)
            .build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(NOTI_ID, n) } catch (_: Exception) {}
        try { ctx.startActivity(wake) } catch (_: Exception) {}
    }

    /** 실행할 때 짧은 '띡' */
    private fun feedback(ctx: Context) = tone(ctx, ToneGenerator.TONE_PROP_ACK, 160, longArrayOf(0, 60))

    /** 이름을 알아들었을 때 '띵동' (명령을 기다려요). 무음·진동 모드에서도 들리게 미디어 음량으로 */
    fun wakeBeep(ctx: Context) {
        if (!Prefs(ctx).beep) return
        tone(ctx, ToneGenerator.TONE_PROP_BEEP2, 260, longArrayOf(0, 70, 80, 70))
    }

    private fun tone(ctx: Context, t: Int, ms: Int, vib: LongArray) {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 90)
            tg.startTone(t, ms)
            android.os.Handler(ctx.mainLooper).postDelayed({ tg.release() }, ms + 300L)
        } catch (_: Exception) {}
        try {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(vib, -1))
        } catch (_: Exception) {}
    }
}
