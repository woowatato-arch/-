package com.siwhan.earphone

import java.io.ByteArrayOutputStream

/** 여러 조각으로 오는 JPEG(FF D8 FF … FF D9)를 모은다. 망가진 것은 버리고 broken을 센다 */
class JpegCatcher(private val maxBytes: Int = 2 * 1024 * 1024) {
    private var buf: ByteArrayOutputStream? = null
    private var prev = -1
    var broken = 0
        private set
    val open get() = buf != null

    /** 끊김·시간 초과: 열린 사진을 망가진 것으로 버린다 */
    fun reset() {
        if (buf != null) broken++
        buf = null; prev = -1
    }

    fun feed(b: ByteArray): ByteArray? {
        var i = 0
        while (i < b.size) {
            val c = b[i].toInt() and 0xFF
            val cur = buf
            if (cur == null) {
                if (prev == 0xFF && c == 0xD8 && i + 1 < b.size && (b[i + 1].toInt() and 0xFF) == 0xFF) {
                    buf = ByteArrayOutputStream().apply { write(0xFF); write(0xD8) }
                } else if (prev == 0xFF && c == 0xD9) {
                    broken++   // 시작 없이 끝만 옴
                }
            } else if (prev == 0xFF && c == 0xD8 && i + 1 < b.size && (b[i + 1].toInt() and 0xFF) == 0xFF) {
                broken++   // 끝나기 전에 새 사진이 시작됨 → 앞의 것은 버림
                buf = ByteArrayOutputStream().apply { write(0xFF); write(0xD8) }
            } else {
                cur.write(c)
                if (cur.size() > maxBytes) { buf = null; broken++ }
                else if (prev == 0xFF && c == 0xD9) { buf = null; prev = -1; return cur.toByteArray() }
            }
            prev = c
            i++
        }
        return null
    }
}
