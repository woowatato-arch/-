package com.siwhan.earphone

/** 받은 신호가 어떤 틀인지 짐작해 이름을 붙인다 (분석 도움용) */
object FrameGuess {
        val CMD = mapOf(0x17 to "배터리", 0x22 to "촬영", 0x23 to "녹음 시작", 0x24 to "녹음 끝", 0x25 to "Wi-Fi 이름", 0x34 to "영상",
            0x39 to "Wi-Fi 켜기", 0x40 to "파일 개수", 0x42 to "파일 개수 응답", 0x44 to "Wi-Fi 끄기", 0x45 to "상태", 0x46 to "마이크 음성(Opus)",
            0x48 to "설정", 0x53 to "배터리 알림", 0x55 to "55", 0x56 to "AI 대화 끝", 0x59 to "시간 동기화", 0x64 to "기기 정보",
            0x69 to "음량 보고", 0x95 to "95", 0x97 to "마이크 켜짐(Hi Luma)", 0xF8 to "버튼")

    private fun u(b: ByteArray, i: Int) = b[i].toInt() and 0xFF

    fun describe(b: ByteArray): String {
        if (b.size >= 5 && (u(b, 0) == 0xAB || u(b, 0) == 0xAC) && u(b, 1) == 0x55)
            return "%02X55 명령 %02X %s".format(u(b, 0), u(b, 4), CMD[u(b, 4)] ?: "")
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
