package com.pennote.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray

object Reminders {
    private const val PREF = "pennote_reminders"
    private const val MAX = 8
    const val CHANNEL = "dose"

    fun save(ctx: Context, json: String) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("list", json).apply()

    fun scheduleAll(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        for (i in 0 until MAX) am.cancel(pi(ctx, i, null, null))
        val arr = try { JSONArray(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("list", "[]")) } catch (e: Exception) { JSONArray() }
        val now = System.currentTimeMillis()
        for (i in 0 until minOf(arr.length(), MAX)) {
            val o = arr.getJSONObject(i)
            val at = o.getLong("at")
            if (at <= now) continue
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx, i, o.optString("title"), o.optString("body")))
        }
    }

    private fun pi(ctx: Context, i: Int, title: String?, body: String?): PendingIntent {
        val it = Intent(ctx, ReminderReceiver::class.java).putExtra("title", title).putExtra("body", body).putExtra("id", i)
        return PendingIntent.getBroadcast(ctx, 100 + i, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun channel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "투약 알림", NotificationManager.IMPORTANCE_HIGH))
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Reminders.channel(ctx)
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(intent.getStringExtra("title") ?: "시환의 다이어트일기")
            .setContentText(intent.getStringExtra("body") ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(intent.getStringExtra("body") ?: ""))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setColor(0xFF0E6B63.toInt())
            .build()
        try { NotificationManagerCompat.from(ctx).notify(200 + intent.getIntExtra("id", 0), n) } catch (e: SecurityException) { }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = Reminders.scheduleAll(ctx)
}
