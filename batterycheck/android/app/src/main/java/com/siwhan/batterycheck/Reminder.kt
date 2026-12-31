package com.siwhan.batterycheck

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * 아이패드 자료 정기 점검 알림 (매월 1일·15일)
 * - 매일 오전 9시쯤 한 번 깨어나 오늘이 점검일(또는 그 뒤 2일 안)인지, 이미 업데이트했는지 본다
 * - 업데이트 전이면 알림, 이미 했거나 3일이 지나면 조용히 넘어간다
 */
object Reminder {
    const val CH = "ipad_check"
    private const val REQ = 41
    fun sp(c: Context) = c.getSharedPreferences("reminder", Context.MODE_PRIVATE)

    fun ymd(cal: Calendar) = String.format("%04d-%02d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))

    /** 다음 오전 9시 */
    fun next9(): Calendar = Calendar.getInstance().apply {
        val now = timeInMillis
        set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= now) add(Calendar.DAY_OF_MONTH, 1)
    }

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(c, REQ, Intent(c, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val t = next9()
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, t.timeInMillis, AlarmManager.INTERVAL_DAY, pi)
        sp(c).edit().putString("nextCheck", ymd(t) + " 09:00").apply()
    }

    fun channel(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH, "아이패드 정기 점검", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "매월 1일·15일 아이패드 배터리 자료 업데이트 알림" })
    }

    fun enabled(c: Context): Boolean = c.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true

    fun notify(c: Context, title: String, text: String) {
        channel(c)
        val open = Intent(c, MainActivity::class.java).putExtra("tab", "ipad")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(c, 7, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(c, CH)
                else @Suppress("DEPRECATION") android.app.Notification.Builder(c)
        val n = b.setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java)?.notify(1, n)
    }

    /** force=true 이면 조건과 상관없이 오늘 기준 알림 내용을 보여 준다 (개발자 화면 점검용) */
    fun check(c: Context, force: Boolean): String {
        val cal = Calendar.getInstance()
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val slotDay = if (day >= 15) 15 else 1
        val since = day - slotDay
        val slotCal = (cal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, slotDay) }
        val slot = ymd(slotCal)
        val last = sp(c).getString("ipadLast", "") ?: ""
        val label = "${slotCal.get(Calendar.MONTH) + 1}월 ${slotDay}일"
        val r: String
        if (!force && last >= slot) { r = "$label 점검은 이미 업데이트함 ($last)"; log(c, "점검 판단", r, true); return r }
        if (!force && since > 2) { r = "$label 점검일 뒤 3일이 지나 알리지 않음"; log(c, "점검 판단", r, true); return r }
        if (!enabled(c)) { r = "알림 권한이 꺼져 있어 보내지 못함"; log(c, "점검 판단", r, false); return r }
        val title = if (since == 0) "오늘은 아이패드 배터리 점검일이에요" else "아이패드 배터리 자료를 아직 안 넣었어요"
        val text = if (since == 0) "$label 정기 점검이에요. 아이패드 분석 파일을 앱에 넣어 주세요."
                   else "$label 점검이 ${since}일 지났어요. 아이패드 분석 파일을 넣으면 건강 상태 그래프가 이어져요."
        notify(c, title, text)
        r = (if (force) "[시험] " else "") + "알림 보냄: $title"
        log(c, "점검 알림", r, true); return r
    }

    const val API = "https://mzhratkvmopaeoimprcv.supabase.co/functions/v1/batterycheck"

    /** 서버에서 가장 최근에 받은 날짜를 읽어 ipadLast 를 앞으로만 옮긴다 (원본 파일은 없음, 숫자 기록만) */
    fun syncLast(c: Context) {
        val k = sp(c).getString("key", null) ?: return
        val con = java.net.URL("$API?k=$k").openConnection() as java.net.HttpURLConnection
        con.connectTimeout = 15000; con.readTimeout = 15000
        try {
            if (con.responseCode != 200) { log(c, "서버 확인", "응답 ${con.responseCode}", false); return }
            val rs = JSONObject(con.inputStream.bufferedReader().readText()).optJSONArray("records") ?: JSONArray()
            var best = ""
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.KOREA)
            val iso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            for (n in 0 until rs.length()) {
                val ca = rs.getJSONObject(n).optString("created_at", "")
                val d = try { fmt.format(iso.parse(ca.take(19))!!) } catch (e: Exception) { "" }
                if (d > best) best = d
            }
            val cur = sp(c).getString("ipadLast", "") ?: ""
            if (best > cur) sp(c).edit().putString("ipadLast", best).apply()
            log(c, "서버 확인", "기록 ${rs.length()}개, 마지막 업데이트 ${if (best > cur) best else cur}", true)
        } finally { con.disconnect() }
    }

    @Synchronized fun log(c: Context, k: String, x: String, ok: Boolean) {
        val old = logs(c)
        val out = JSONArray().put(JSONObject().put("t", System.currentTimeMillis()).put("k", k.take(40)).put("x", x.take(400)).put("ok", ok))
        for (i in 0 until minOf(old.length(), 149)) out.put(old.get(i))
        sp(c).edit().putString("logs", out.toString()).apply()
    }
    fun logs(c: Context): JSONArray = try { JSONArray(sp(c).getString("logs", "[]")) } catch (e: Exception) { JSONArray() }
    fun clearLogs(c: Context) { sp(c).edit().remove("logs").apply() }
}

/** 매일 오전 9시 알람 (외부 앱이 부를 수 없게 exported=false)
 *  단축어로 보낸 기록이 있는지 먼저 서버에서 확인한 뒤 알릴지 정한다 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pr = goAsync()
        Thread {
            try { Reminder.syncLast(c) } catch (e: Exception) { Reminder.log(c, "서버 확인", e.javaClass.simpleName, false) }
            try { Reminder.check(c, false) } finally { pr.finish() }
        }.start()
    }
}

/** 휴대폰을 켜거나 앱을 업데이트하면 알람을 다시 건다 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Reminder.schedule(c); Reminder.log(c, "알람 다시 걸기", i.action ?: "", true)
        }
    }
}
