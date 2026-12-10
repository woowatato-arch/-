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
    const val CHANNEL = "daily2"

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
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi(ctx))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi(ctx))
        } catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi(ctx)) }
    }

    fun show(ctx: Context, title: String?, body: String?) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "매일 학습 알림", NotificationManager.IMPORTANCE_HIGH).apply {
            // 알람 볼륨으로 소리 내기 (무음·진동 모드에서도 들리게)
            setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
        })
        try { nm.deleteNotificationChannel("daily") } catch (e: Exception) { }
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
    override fun onReceive(ctx: Context, intent: Intent) {
        Reminders.show(ctx, null, null)
        Reminders.schedule(ctx)
    }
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
    private var player: Sound? = null
    private var vib: Vibrator? = null
    private val ui = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = true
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
        running = false
        ui.removeCallbacksAndMessages(null)
        player?.stop()
        player = null
        try { vib?.cancel() } catch (e: Exception) { }
        getSystemService(NotificationManager::class.java).cancel(CallSchedule.NOTI_ID)
        super.onDestroy()
    }

    companion object {
        @Volatile var running = false

        // 삼성 등에서 내 벨소리 파일을 직접 못 읽는 경우가 있어 여러 소리를 차례로 시도
        private fun uris(ctx: Context): List<Uri> = listOfNotNull(
            Uri.parse("android.resource://" + ctx.packageName + "/" + R.raw.ring),
            android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI,
            android.provider.Settings.System.DEFAULT_RINGTONE_URI,
            RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE),
            android.provider.Settings.System.DEFAULT_NOTIFICATION_URI
        )

        private var ALARM_ATTR: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        private var STREAM = android.media.AudioManager.STREAM_ALARM

        // 설정에서 '미디어 볼륨'을 고르면 음악과 같은 볼륨으로 울림
        private fun pickStream(ctx: Context) {
            val media = ctx.getSharedPreferences("shuoba_call", Context.MODE_PRIVATE).getBoolean("media", false)
            STREAM = if (media) android.media.AudioManager.STREAM_MUSIC else android.media.AudioManager.STREAM_ALARM
            ALARM_ATTR = AudioAttributes.Builder()
                .setUsage(if (media) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_ALARM)
                .setContentType(if (media) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        }

        // 알람 볼륨(USAGE_ALARM)으로 울려서 무음·진동 모드에서도 들리게
        fun diag(ctx: Context, msg: String) {
            ctx.getSharedPreferences("shuoba_call", Context.MODE_PRIVATE).edit().putString("diag", msg).apply()
        }

        // 알람 볼륨이 너무 작거나 0이면 잠깐 올렸다가 끝나면 되돌림
        private fun boost(ctx: Context): Int {
            val am = ctx.getSystemService(android.media.AudioManager::class.java)
            val st = STREAM
            val cur = am.getStreamVolume(st); val max = am.getStreamMaxVolume(st)
            val want = max  // 울리는 동안은 최대 볼륨, 끝나면 원래대로
            if (cur < want) try { am.setStreamVolume(st, want, 0) } catch (e: Exception) { }
            try {
                am.requestAudioFocus(android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(ALARM_ATTR).build())
            } catch (e: Exception) { }
            return cur
        }

        fun restore(ctx: Context, vol: Int) {
            if (vol < 0) return
            try { ctx.getSystemService(android.media.AudioManager::class.java).setStreamVolume(STREAM, vol, 0) } catch (e: Exception) { }
        }

        fun start(ctx: Context, loop: Boolean): Sound? {
            pickStream(ctx)
            val am = ctx.getSystemService(android.media.AudioManager::class.java)
            val before = am.getStreamVolume(STREAM)
            val old = boost(ctx)
            val after = am.getStreamVolume(STREAM)
            val info = "${if (STREAM == android.media.AudioManager.STREAM_MUSIC) "미디어" else "알람"}볼륨 ${before}→${after}/${am.getStreamMaxVolume(STREAM)}, 알람볼륨 ${am.getStreamVolume(android.media.AudioManager.STREAM_ALARM)}, 벨소리볼륨 ${am.getStreamVolume(android.media.AudioManager.STREAM_RING)}, 미디어볼륨 ${am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)}, 모드 ${am.ringerMode}, 방해금지 ${ctx.getSystemService(NotificationManager::class.java).currentInterruptionFilter}"
            val errs = StringBuilder()
            val snd = start0(ctx, loop, errs)
            snd?.oldVol = if (old != after) old else -1
            diag(ctx, "${java.text.SimpleDateFormat("MM-dd HH:mm:ss").format(java.util.Date())} · ${snd?.src ?: "소리 재생 실패"} · $info${if (errs.isNotEmpty()) " · 오류: " + errs.toString().take(300) else ""}")
            snd?.ctx = ctx.applicationContext
            return snd
        }

        private fun start0(ctx: Context, loop: Boolean, errs: StringBuilder): Sound? {
            for (u in uris(ctx)) {
                try {
                    val mp = MediaPlayer()
                    try {
                        mp.setAudioAttributes(ALARM_ATTR)
                        mp.setDataSource(ctx, u)
                        mp.isLooping = loop
                        mp.prepare()
                        mp.start()
                        val fx = try { android.media.audiofx.LoudnessEnhancer(mp.audioSessionId).apply { setTargetGain(1200); enabled = true } } catch (e: Exception) { null }
                        return Sound(mp, null).also { it.src = "MediaPlayer " + u.lastPathSegment; it.fx = fx }
                    } catch (e: Exception) { errs.append(u.lastPathSegment).append(':').append(e.javaClass.simpleName).append(' '); mp.release() }
                } catch (e: Exception) { }
            }
            for (u in uris(ctx)) {
                try {
                    val r = RingtoneManager.getRingtone(ctx, u) ?: continue
                    r.audioAttributes = ALARM_ATTR
                    if (Build.VERSION.SDK_INT >= 28) r.isLooping = loop
                    r.play()
                    return Sound(null, r).also { it.src = "Ringtone " + u.lastPathSegment }
                } catch (e: Exception) { }
            }
            return try {
                val tg = android.media.ToneGenerator(STREAM, 100)
                tg.startTone(android.media.ToneGenerator.TONE_SUP_RINGTONE, 60000)
                Sound(null, null, tg).also { it.src = "ToneGenerator" }
            } catch (e: Exception) { null }
        }

        fun vibrate(ctx: Context): Vibrator? = try {
            val v = ctx.getSystemService(Vibrator::class.java)
            v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 1200), 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            v
        } catch (e: Exception) { null }

        fun playOnce(ctx: Context) {
            val p = start(ctx, true) ?: return
            Handler(Looper.getMainLooper()).postDelayed({ p.stop() }, 30000)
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

class Sound(private val mp: MediaPlayer?, private val rt: android.media.Ringtone?, private val tg: android.media.ToneGenerator? = null) {
    var src = ""
    var fx: android.media.audiofx.LoudnessEnhancer? = null
    var oldVol = -1
    var ctx: Context? = null
    fun stop() {
        ctx?.let { CallRingService.restore(it, oldVol) }; oldVol = -1
        try { fx?.release() } catch (e: Exception) { }
        try { mp?.stop() } catch (e: Exception) { }
        try { mp?.release() } catch (e: Exception) { }
        try { rt?.stop() } catch (e: Exception) { }
        try { tg?.stopTone(); tg?.release() } catch (e: Exception) { }
    }
}
