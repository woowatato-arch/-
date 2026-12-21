package com.siwhan.earphone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** 카메라 위치 조정 화면: 16:9 사진 위에 3×3 격자와 가운데 십자 표시 (v0.7.2) */
class AimOverlay(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#88FFFFFF"); strokeWidth = 1f * d }
    private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFFF9F43"); strokeWidth = 2.5f * d; style = Paint.Style.STROKE }

    override fun onDraw(c: Canvas) {
        // 이미지(FIT_CENTER, 320×180)가 그려지는 영역 계산
        var w = width.toFloat(); var h = w * 9f / 16f
        if (h > height) { h = height.toFloat(); w = h * 16f / 9f }
        val l = (width - w) / 2f; val t = (height - h) / 2f
        for (i in 1..2) {
            c.drawLine(l + w * i / 3f, t, l + w * i / 3f, t + h, grid)
            c.drawLine(l, t + h * i / 3f, l + w, t + h * i / 3f, grid)
        }
        val cx = l + w / 2f; val cy = t + h / 2f; val r = 14 * d
        c.drawCircle(cx, cy, r, cross)
        c.drawLine(cx - r * 2, cy, cx - r * 0.5f, cy, cross); c.drawLine(cx + r * 0.5f, cy, cx + r * 2, cy, cross)
        c.drawLine(cx, cy - r * 2, cx, cy - r * 0.5f, cross); c.drawLine(cx, cy + r * 0.5f, cx, cy + r * 2, cross)
    }
}
