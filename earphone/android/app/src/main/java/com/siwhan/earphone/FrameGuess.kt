package com.siwhan.earphone

/** 받은 신호가 어떤 틀인지 짐작해 이름을 붙인다 (분석 도움용) */
object FrameGuess {
    private fun u(b: ByteArray, i: Int) = b[i].toInt() and 0xFF

    fun describe(b: ByteArray): String {
        if (b.size >= 5 && (u(b, 0) == 0xAB || u(b, 0) == 0xAC) && u(b, 1) == 0x55)
            return "%02X55 명령 %02X (안경 방식)".format(u(b, 0), u(b, 4))
        if (b.size >= 4 && u(b, 0) == 0x52 && u(b, 1) == 0x58 && u(b, b.size - 2) == 0x58 && u(b, b.size - 1) == 0x52)
            return "5258 사진 틀 (안경 방식)"
        val parts = mutableListOf<String>()
        for (i in 0 until b.size - 1) {
            if (u(b, i) == 0xFF && u(b, i + 1) == 0xD8) parts += "JPEG 시작"
            if (u(b, i) == 0xFF && u(b, i + 1) == 0xD9) parts += "JPEG 끝"
        }
        if (parts.isNotEmpty()) return parts.distinct().joinToString(", ")
        if (b.size >= 3 && b.all { val c = it.toInt() and 0xFF; c in 0x20..0x7E || c == 0 || c == 0x0A || c == 0x0D })
            return "글자: " + String(b.filter { it.toInt() != 0 }.toByteArray(), Charsets.US_ASCII).trim()
        return "모름"
    }
}
