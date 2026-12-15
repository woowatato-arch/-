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

    fun fire(ctx: Context, call: Boolean) {
        val p = Prefs(ctx)
        if (p.beep) feedback(ctx)
        if (p.targetPkg.isEmpty() || ctx.packageManager.getLaunchIntentForPackage(p.targetPkg) == null) {
            p.log("error", "실행할 앱이 정해지지 않았어요", null, false)
            ListenService.emit(JSONObject().put("type", "log"))
            return
        }
        if (call) TapService.arm(ctx, p.targetPkg, p.tapTexts)

        // 꺼진 화면도 잠깐 켠다
        try {
            @Suppress("DEPRECATION")
            val wl = ctx.getSystemService(PowerManager::class.java).newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "picklecall:wake")
            wl.acquire(4000)
        } catch (_: Exception) {}

        val wake = Intent(ctx, WakeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("call", call)
        // 보조 통로: 바로 열지 못하는 기기에서는 알림(전체 화면)으로 연다
        val pi = PendingIntent.getActivity(ctx, 3, wake,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, "alert")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(if (call) "${p.targetLabel.ifEmpty { "앱" }} 통화하기" else "${p.targetLabel.ifEmpty { "앱" }} 열기")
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

    private fun feedback(ctx: Context) {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tg.startTone(ToneGenerator.TONE_PROP_ACK, 180)
            android.os.Handler(ctx.mainLooper).postDelayed({ tg.release() }, 400)
        } catch (_: Exception) {}
        try {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
                ?.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
    }
}
