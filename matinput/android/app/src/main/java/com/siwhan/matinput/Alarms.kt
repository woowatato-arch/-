package com.siwhan.matinput

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray

// 자재별 투입 알람: 웹앱이 넘겨준 목록을 휴대폰 알람으로 예약한다 (화면이 꺼져 있어도 울림)
object Alarms {
    private const val PREF = "matinput_alarms"
    private const val MAX = 60
    const val CHANNEL = "matinput_alarm"

    fun save(ctx: Context, json: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("list", json).apply()
        scheduleAll(ctx)
    }

    fun scheduleAll(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val oldCount = sp.getInt("count", MAX)
        for (i in 0 until maxOf(oldCount, 1)) am.cancel(pi(ctx, i, null, null))
        val arr = try { JSONArray(sp.getString("list", "[]")) } catch (e: Exception) { JSONArray() }
        val now = System.currentTimeMillis()
        var n = 0
        for (i in 0 until arr.length()) {
            if (n >= MAX) break
            val o = arr.getJSONObject(i)
            val at = o.optLong("at")
            if (at <= now) continue
            val p = pi(ctx, n, o.optString("title"), o.optString("body"))
            try {
                val exactOk = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
                if (exactOk) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
            } catch (e: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
            }
            n++
        }
        sp.edit().putInt("count", n).apply()
    }

    private fun pi(ctx: Context, i: Int, title: String?, body: String?): PendingIntent {
        val it = Intent(ctx, AlarmReceiver::class.java)
            .putExtra("title", title).putExtra("body", body).putExtra("id", i)
        return PendingIntent.getBroadcast(ctx, 300 + i, it,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun channel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(CHANNEL, "자재 투입 알람", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "자재 투입 시간이 되면 울립니다"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        }
        nm.createNotificationChannel(ch)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Alarms.channel(ctx)
        val open = PendingIntent.getActivity(ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val body = intent.getStringExtra("body") ?: ""
        val n = NotificationCompat.Builder(ctx, Alarms.CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(intent.getStringExtra("title") ?: "자재 투입 시간입니다")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            .setVibrate(longArrayOf(0, 600, 300, 600, 300, 600))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setColor(0xFF0F766E.toInt())
            .build()
        try { NotificationManagerCompat.from(ctx).notify(500 + intent.getIntExtra("id", 0), n) } catch (e: SecurityException) { }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = Alarms.scheduleAll(ctx)
}
