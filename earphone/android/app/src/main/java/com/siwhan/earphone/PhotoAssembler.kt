package com.siwhan.earphone

import java.io.ByteArrayOutputStream

/**
 * 사진 통로(AA15) 조각 모으기 — 안경과 같은 포장
 *  52 58 [길이 2B] [97|98|99] … [합계] 58 52
 *  97: 전체 크기 4B, 98: 위치 4B + 데이터, 99: 끝
 */
class PhotoAssembler {
    private var size = -1
    private var buf = ByteArrayOutputStream()
    var chunks = 0
        private set

    fun feed(frame: ByteArray): ByteArray? {
        if (frame.size < 6 || frame[0] != 0x52.toByte() || frame[1] != 0x58.toByte()) return null
        val len = ((frame[2].toInt() and 0xFF) shl 8) or (frame[3].toInt() and 0xFF)
        if (len < 2 || 4 + len > frame.size) return null
        val body = frame.copyOfRange(4, 4 + len)
        when (body[0].toInt() and 0xFF) {
            0x97 -> {
                if (body.size < 5) return null
                size = ((body[1].toInt() and 0xFF) shl 24) or ((body[2].toInt() and 0xFF) shl 16) or
                    ((body[3].toInt() and 0xFF) shl 8) or (body[4].toInt() and 0xFF)
                buf = ByteArrayOutputStream(); chunks = 0
            }
            0x98 -> if (size >= 0 && body.size > 6) { buf.write(body, 5, body.size - 6); chunks++ }
            0x99 -> {
                if (size < 0) return null
                val all = buf.toByteArray()
                val out = if (size in 1..all.size) all.copyOf(size) else all
                size = -1; buf = ByteArrayOutputStream()
                return out
            }
        }
        return null
    }
}
