package com.siwhan.picklecall

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display

/**
 * 플립 접힘 상태 알아내기
 * - 경첩 각도 센서(있으면)를 계속 듣고 있다가 각도가 작으면 '접힘'
 * - 센서가 없으면: 안쪽 큰 화면이 꺼져 있고 다른 화면(커버)이 켜져 있으면 '접힘'
 */
object Fold : SensorEventListener {
    /** 마지막 경첩 각도 (모르면 -1) */
    @Volatile var angle = -1f
    private var sm: SensorManager? = null

    fun start(ctx: Context) {
        if (sm != null) return
        try {
            val m = ctx.getSystemService(SensorManager::class.java) ?: return
            val s = m.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) ?: return
            m.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL)
            sm = m
        } catch (_: Exception) {}
    }

    fun stop() { try { sm?.unregisterListener(this) } catch (_: Exception) {}; sm = null }

    override fun onSensorChanged(e: SensorEvent) { angle = e.values.firstOrNull() ?: -1f }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    /** 커버 화면 번호 (안쪽 화면이 아닌 첫 번째 내장 화면) */
    fun coverId(ctx: Context): Int? = try {
        ctx.getSystemService(DisplayManager::class.java)?.displays
            ?.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && (it.flags and Display.FLAG_PRESENTATION) == 0 }?.displayId
    } catch (_: Exception) { null }

    /** 접혀 있으면 true. 모르면 false */
    fun folded(ctx: Context): Boolean {
        if (coverId(ctx) == null) return false
        if (angle >= 0f) return angle < 60f
        return try {
            val dm = ctx.getSystemService(DisplayManager::class.java)
            val main = dm.getDisplay(Display.DEFAULT_DISPLAY)
            val cover = coverId(ctx)?.let { dm.getDisplay(it) }
            (main == null || main.state != Display.STATE_ON) && cover?.state == Display.STATE_ON
        } catch (_: Exception) { false }
    }
}
