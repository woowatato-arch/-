package com.shuoba.app

import android.app.AlarmManager
import android.app.Notification
import android.app.Service
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import android.media.RingtoneManager
import android.os.Build
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar

object Reminders {
    private const val PREF = "shuoba_reminder"
    const val CHANNEL = "daily"

    fun save(ctx: Context, on: Boolean, h: Int, m: Int, title: String, body: String) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean("on", on).putInt("h", h).putInt("m", m)
            .putString("title", title).putString("body", body).apply()

    private fun pi(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 7, Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.cancel(pi(ctx))
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (!p.getBoolean("on", false)) return
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, p.getInt("h", 20))
            set(Calendar.MINUTE, p.getInt("m", 0))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, c.timeInMillis, AlarmManager.INTERVAL_DAY, pi(ctx))
    }

    fun show(ctx: Context, title: String?, body: String?) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "매일 학습 알림", NotificationManager.IMPORTANCE_DEFAULT))
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val t = title ?: p.getString("title", null) ?: "Shuō吧 · 오늘의 중국어"
        val b = body ?: p.getString("body", null) ?: "오늘도 소리 내어 말해 봐요!"
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(t)
            .setContentText(b)
            .setStyle(NotificationCompat.BigTextStyle().bigText(b))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setColor(0xFF86A8FF.toInt())
            .build()
        try { NotificationManagerCompat.from(ctx).notify(77, n) } catch (e: SecurityException) { }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = Reminders.show(ctx, null, null)
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Reminders.schedule(ctx)
        CallSchedule.schedule(ctx)
    }
}

object CallSchedule {
    private const val PREF = "shuoba_call"
    const val CHANNEL = "call"
    const val NOTI_ID = 88

    fun save(ctx: Context, on: Boolean, h: Int, m: Int, days: String) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean("on", on).putInt("h", h).putInt("m", m).putString("days", days).apply()

    private fun pi(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 8, Intent(ctx, CallReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun next(ctx: Context): Long? {
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (!p.getBoolean("on", false)) return null
        val days = (p.getString("days", "") ?: "").split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        if (days.isEmpty()) return null
        val now = System.currentTimeMillis()
        for (d in 0..7) {
            val c = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, d)
                set(Calendar.HOUR_OF_DAY, p.getInt("h", 21))
                set(Calendar.MINUTE, p.getInt("m", 0))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (c.timeInMillis > now + 5000 && c.get(Calendar.DAY_OF_WEEK) in days) return c.timeInMillis
        }
        return null
    }

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.cancel(pi(ctx))
        val t = next(ctx) ?: return
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        try {
            if (exact) {
                val show = PendingIntent.getActivity(
                    ctx, 9, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(t, show), pi(ctx))
            } else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi(ctx))
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi(ctx))
        }
    }

    const val CH_SILENT = "call_ring2"

    fun notification(ctx: Context): Notification {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        // 소리·진동은 CallRingService가 알람 볼륨으로 직접 울리므로 채널 자체는 무음
        val ch = NotificationChannel(CH_SILENT, "전화중국어 수신", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "정해진 시간에 샤오린이 전화를 걸어요"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        nm.createNotificationChannel(ch)
        try { nm.deleteNotificationChannel(CHANNEL) } catch (e: Exception) { }
        fun act(mode: String, code: Int) = PendingIntent.getActivity(
            ctx, code,
            Intent(ctx, MainActivity::class.java).putExtra("call", mode)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val decline = PendingIntent.getBroadcast(
            ctx, 12, Intent(ctx, CallDeclineReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(ctx, CH_SILENT)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("📞 小林 샤오린")
            .setContentText("중국어 전화가 왔어요. 받아 보세요!")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setColor(0xFF86A8FF.toInt())
            .setContentIntent(act("ring", 10))
            .setFullScreenIntent(act("ring", 13), true)
            .addAction(0, "거절", decline)
            .addAction(0, "받기", act("answer", 11))
            .build()
    }

    fun test(ctx: Context, delay: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val p = PendingIntent.getBroadcast(ctx, 14, Intent(ctx, CallReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val show = PendingIntent.getActivity(ctx, 9, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        try { am.setAlarmClock(AlarmManager.AlarmClockInfo(System.currentTimeMillis() + delay, show), p) }
        catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delay, p) }
    }

    fun ring(ctx: Context) {
        try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, CallRingService::class.java))
        } catch (e: Exception) {
            // 서비스를 못 띄우면 알림만이라도 띄우고 소리는 별도로
            try { NotificationManagerCompat.from(ctx).notify(NOTI_ID, notification(ctx)) } catch (x: SecurityException) { }
            CallRingService.playOnce(ctx)
        }
    }

    fun stop(ctx: Context) {
        try { ctx.stopService(Intent(ctx, CallRingService::class.java)) } catch (e: Exception) { }
        ctx.getSystemService(NotificationManager::class.java).cancel(NOTI_ID)
    }
}

class CallRingService : Service() {
    private var player: MediaPlayer? = null
    private var vib: Vibrator? = null
    private val ui = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = CallSchedule.notification(this)
        try {
            ServiceCompat.startForeground(this, CallSchedule.NOTI_ID, n,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        } catch (e: Exception) {
            try { NotificationManagerCompat.from(this).notify(CallSchedule.NOTI_ID, n) } catch (x: SecurityException) { }
        }
        if (player == null) {
            player = start(this, true)
            vib = vibrate(this)
        }
        ui.removeCallbacksAndMessages(null)
        ui.postDelayed({ stopSelf() }, 60000)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        try { player?.stop() } catch (e: Exception) { }
        try { player?.release() } catch (e: Exception) { }
        player = null
        try { vib?.cancel() } catch (e: Exception) { }
        getSystemService(NotificationManager::class.java).cancel(CallSchedule.NOTI_ID)
        super.onDestroy()
    }

    companion object {
        fun ringUri(ctx: Context): Uri =
            RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

        // 알람 볼륨(USAGE_ALARM)으로 울려서 무음·진동 모드에서도 들리게
        fun start(ctx: Context, loop: Boolean): MediaPlayer? = try {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(ctx, ringUri(ctx))
                isLooping = loop
                prepare()
                start()
            }
        } catch (e: Exception) { null }

        fun vibrate(ctx: Context): Vibrator? = try {
            val v = ctx.getSystemService(Vibrator::class.java)
            v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 1200), 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            v
        } catch (e: Exception) { null }

        fun playOnce(ctx: Context) {
            val p = start(ctx, true) ?: return
            Handler(Looper.getMainLooper()).postDelayed({ try { p.stop(); p.release() } catch (e: Exception) { } }, 30000)
        }
    }
}

class CallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        CallSchedule.ring(ctx)
        CallSchedule.schedule(ctx)
    }
}

class CallDeclineReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        CallSchedule.stop(ctx)
    }
}
