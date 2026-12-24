package com.siwhan.picklecall

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager

/**
 * 신뢰 기기(시계)로 '잠금 해제 유지'가 되고 있는지 지켜본다.
 * - 유지 자체는 휴대폰(안드로이드)이 한다. 한 번 풀면 최대 4시간이고, 앱이 늘리거나 대신 풀 수는 없다
 * - 이 앱은 유지가 끝난 순간을 알려 주고, 실제로 얼마나 유지됐는지 기록한다
 */
object Keep {
    private const val NOTI = 12
    private var wasLocked: Boolean? = null
    private var offAt = 0L
    private var last = 0L

    fun span(ms: Long): String { val m = ms / 60000; return if (m >= 60) "${m / 60}시간 ${m % 60}분" else "${m}분" }

    /** 듣기 서비스가 자주 부른다. 10초에 한 번만 확인한다 */
    fun tick(ctx: Context) {
        val now = System.currentTimeMillis()
        if (now - last < 10_000) return
        last = now
        try { check(ctx, now) } catch (_: Exception) {}
    }

    private fun check(ctx: Context, now: Long) {
        val km = ctx.getSystemService(KeyguardManager::class.java) ?: return
        if (!km.isDeviceSecure) return
        val p = Prefs(ctx)
        val locked = km.isDeviceLocked
        if (ctx.getSystemService(PowerManager::class.java).isInteractive) offAt = 0L else if (offAt == 0L) offAt = now
        if (!locked && wasLocked != false) {
            if (wasLocked == true || p.keepFrom == 0L) p.keepFrom = now
            ctx.getSystemService(NotificationManager::class.java).cancel(NOTI)
        }
        // 화면이 꺼지고 20초가 지나도 잠기지 않으면 유지되고 있는 것
        if (!locked && !p.keepOn && offAt > 0 && now - offAt > 20_000) {
            p.keepOn = true
            log(ctx, p, "잠금 해제 유지 중 · 화면이 꺼져도 잠기지 않아요", true)
        }
        if (locked && p.keepOn) {
            val d = now - p.keepFrom
            p.keepOn = false; p.keepLast = d
            log(ctx, p, "잠금 해제 유지가 끝났어요 · ${span(d)} 동안 유지됨", false)
            if (p.keepNotify) notify(ctx, d)
        }
        wasLocked = locked
    }

    private fun log(ctx: Context, p: Prefs, t: String, ok: Boolean) {
        p.log("open", t, null, ok)
        ListenService.emit(org.json.JSONObject().put("type", "log"))
    }

    private fun notify(ctx: Context, d: Long) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("keep", "잠금 해제 유지 끝남", NotificationManager.IMPORTANCE_DEFAULT))
        // 밤(22시~7시)에는 소리·진동 없이 조용히 남긴다
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val ch = if (hour >= 22 || hour < 7) "listen" else "keep"
        val pi = PendingIntent.getActivity(ctx, 12, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTI, Notification.Builder(ctx, ch)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("휴대폰을 한 번 풀어 주세요")
            .setContentText("잠금 해제 유지가 끝났어요 (${span(d)}). 지문이나 비밀번호로 풀면 다시 이어져요")
            .setContentIntent(pi).setAutoCancel(true).build())
    }
}
