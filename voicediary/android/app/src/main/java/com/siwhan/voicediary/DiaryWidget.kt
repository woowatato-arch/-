package com.siwhan.voicediary

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.util.Calendar

/** 홈 화면 위젯: 오늘 날짜 · 오늘 쓴 일기 수 · 마이크(바로 말로 쓰기) · 글로 쓰기 */
class DiaryWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { mgr.updateAppWidget(it, views(ctx)) }
    }

    companion object {
        private val WD = arrayOf("일", "월", "화", "수", "목", "금", "토")

        fun todayKey(): String {
            val c = Calendar.getInstance()
            return "%04d-%02d-%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        }

        private fun open(ctx: Context, action: String?, code: Int): PendingIntent {
            val i = Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (action != null) i.putExtra("action", action)
            return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        fun views(ctx: Context): RemoteViews {
            val c = Calendar.getInstance()
            val p = ctx.getSharedPreferences("vd", Context.MODE_PRIVATE)
            val isToday = p.getString("day", "") == todayKey()
            val n = if (isToday) p.getInt("count", 0) else 0
            val streak = p.getInt("streak", 0)
            val v = RemoteViews(ctx.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_date, "${c.get(Calendar.MONTH) + 1}월 ${c.get(Calendar.DAY_OF_MONTH)}일 ${WD[c.get(Calendar.DAY_OF_WEEK) - 1]}요일")
            v.setTextViewText(R.id.w_sub, when {
                n > 0 && streak > 1 -> "오늘 일기 ${n}편 · ${streak}일 연속"
                n > 0 -> "오늘 일기 ${n}편 썼어요"
                else -> "마이크를 누르고 오늘을 말해 보세요"
            })
            v.setOnClickPendingIntent(R.id.w_root, open(ctx, null, 1))
            v.setOnClickPendingIntent(R.id.w_mic, open(ctx, "record", 2))
            v.setOnClickPendingIntent(R.id.w_write, open(ctx, "write", 3))
            return v
        }

        fun updateAll(ctx: Context) {
            try {
                val m = AppWidgetManager.getInstance(ctx)
                val ids = m.getAppWidgetIds(ComponentName(ctx, DiaryWidget::class.java))
                ids.forEach { m.updateAppWidget(it, views(ctx)) }
            } catch (e: Exception) { }
        }
    }
}
