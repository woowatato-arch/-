package com.siwhan.picklecall

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

/**
 * 얼굴 인식 테스트 10초 타이머
 * 앱 안 타이머는 화면이 꺼지면 삼성이 앱을 잠재워 울리지 않을 수 있다 → 휴대폰 시스템 알람으로 깨운다
 */
class FaceTestAlarm : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        Prefs(ctx).log("open", "얼굴 인식 테스트: 10초 지나 화면을 켜요", null, true)
        // 접힘 판단에 0.4초쯤 걸리므로 그동안 앱이 다시 잠들지 않게 붙잡아 둔다
        val r = goAsync()
        Actions.fire(ctx.applicationContext, "open", faceTest = true)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ try { r.finish() } catch (_: Exception) {} }, 2000)
    }

    companion object {
        fun schedule(ctx: Context, sec: Int) {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(ctx, 41, Intent(ctx, FaceTestAlarm::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val at = SystemClock.elapsedRealtime() + sec * 1000L
            val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
            Prefs(ctx).log("open", "얼굴 인식 테스트 예약 (${if (exact) "정확한 알람" else "일반 알람 · 몇 초 늦을 수 있음"})", null, true)
        }
    }
}
