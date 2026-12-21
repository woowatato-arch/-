package com.siwhan.glasses

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * 화면을 꺼도 안경 연결·AI 답변이 멈추지 않게 붙잡아 두는 알림 서비스 (v0.19).
 * 실제 일은 MainActivity가 하고, 이 서비스는 앱이 잠들지 않게 '연결 중' 알림만 띄운다.
 */
class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("keep", "안경 연결 유지", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val text = intent?.getStringExtra("text") ?: "안경과 연결돼 있어요 · 화면을 꺼도 대답해요"
        val n = Notification.Builder(this, "keep")
            .setSmallIcon(R.drawable.ic_glasses).setContentTitle("AI 안경").setContentText(text).setContentIntent(open).setOngoing(true).build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) else startForeground(7, n)
        } catch (e: Exception) { stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        fun start(c: Context, text: String? = null) = runCatching {
            val i = Intent(c, KeepAliveService::class.java).putExtra("text", text)
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        }
        fun stop(c: Context) = runCatching { c.stopService(Intent(c, KeepAliveService::class.java)) }
    }
}
