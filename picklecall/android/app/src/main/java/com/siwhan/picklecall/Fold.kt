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

    /** 켜진 화면으로 본 상태: 안쪽이 켜졌으면 false(펼침), 커버만 켜졌으면 true(접힘), 둘 다 꺼졌으면 null */
    fun byScreen(ctx: Context): Boolean? = try {
        val dm = ctx.getSystemService(DisplayManager::class.java)
        if (dm.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_ON) false
        else if (dm.displays.any { it.displayId != Display.DEFAULT_DISPLAY && it.state == Display.STATE_ON }) true else null
    } catch (_: Exception) { null }

    /**
     * 접혀 있으면 true. 모르면 false. 켜진 화면을 먼저 믿고, 화면이 모두 꺼졌을 때만 각도를 쓴다.
     * (2026-12-25 16:42: 각도 0°, 켜진 화면 1번인데도 '펼침'이라고 판단함. coverId가 이 휴대폰의 커버 화면을 걸러 내 null이었다
     *  → 접힘을 볼 때는 coverId를 쓰지 않는다)
     */
    fun folded(ctx: Context): Boolean {
        return byScreen(ctx) ?: (angle in 0f..60f)
    }
    /** 기록용 */
    fun note(ctx: Context) = "${if (folded(ctx)) "접힘" else "펼침"}(켜진 화면 ${when (byScreen(ctx)) { true -> "커버"; false -> "안쪽"; else -> "없음" }}, 각도 ${if (angle >= 0f) "${angle.toInt()}°" else "모름"})"
}
