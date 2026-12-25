package com.siwhan.picklecall

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 말의 시작과 끝을 소리 크기로 가려낸다 (0.02초씩, 16kHz).
 * 주변 소음보다 뚜렷이 큰 소리가 이어지면 시작, 0.7초 조용하면 끝. 무슨 말인지는 제미나이가 판단한다
 */
class Endpoint {
    companion object { const val N = 320; private const val MAX = 350 }   // 0.02초, 가장 길게 7초
    private val frames = ArrayList<FloatArray>()
    private val hist = ArrayDeque<Double>()     // 말하기 전 1.5초의 크기
    private val loud = ArrayDeque<Boolean>()
    private var floor = 60.0
    private var from = -1
    private var quiet = 0
    private var voiced = 0
    /** 들어온 가장 큰 값. 끝까지 0이면 마이크에서 소리가 오지 않은 것 */
    var peak = 0; private set
    // 120Hz 아래 웅웅거리는 소리를 깎는다 (2차 버터워스)
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0

    val speaking get() = from >= 0

    /** 말이 끝났으면 true */
    fun feed(b: ShortArray): Boolean {
        val f = FloatArray(N); var sum = 0.0
        for (i in 0 until N) {
            val x = b[i].toDouble(); peak = max(peak, kotlin.math.abs(b[i].toInt()))
            val y = 0.96722 * x - 1.93444 * x1 + 0.96722 * x2 + 1.93337 * y1 - 0.93551 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            f[i] = (y / 32768.0).toFloat(); sum += y * y
        }
        val r = sqrt(sum / N)
        frames.add(f)
        if (from < 0) {
            hist.addLast(r); if (hist.size > 75) hist.removeFirst()
            floor = hist.sorted()[hist.size / 5]
            // 묻자마자 대답하면 첫 소리부터 말일 수 있다 → 처음 0.4초는 소음을 크게 잡지 않는다
            if (hist.size < 20) floor = min(floor, 150.0)
            loud.addLast(r > max(floor * 2.1, 90.0)); if (loud.size > 10) loud.removeFirst()
            if (loud.count { it } >= 5) { from = max(0, frames.size - 10 - 15); quiet = 0; voiced = 6 }
            return false
        }
        if (r > max(floor * 1.6, 70.0)) { quiet = 0; voiced++ } else quiet++
        if (quiet >= 35 && voiced < 8) { from = -1; loud.clear(); return false }   // 딱 소리 같은 짧은 잡음
        return quiet >= 35 || frames.size - from >= MAX
    }

    fun speech(): FloatArray {
        val a = max(from, 0); val out = FloatArray((frames.size - a) * N)
        for (i in a until frames.size) frames[i].copyInto(out, (i - a) * N)
        return out
    }
}
