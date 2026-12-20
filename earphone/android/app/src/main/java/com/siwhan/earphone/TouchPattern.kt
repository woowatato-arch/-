package com.siwhan.earphone

/**
 * 터치 신호 서명 — 터치할 때 300ms 안에 오는 69·45 알림을 묶어 문자열로 만든다.
 * 69는 첫 데이터 바이트, 45는 앞 9바이트. 사용자가 '터치 등록'한 서명과 같을 때만 AI를 부른다.
 */
object TouchPattern {
    fun signature(frames: List<Pair<Int, ByteArray>>): String = frames.mapNotNull { (cmd, d) ->
        when (cmd) {
            0x69 -> "69:" + d.take(1).joinToString("") { "%02X".format(it.toInt() and 0xFF) }
            0x45 -> "45:" + d.take(9).joinToString("") { "%02X".format(it.toInt() and 0xFF) }
            else -> null
        }
    }.joinToString("|")

    fun matches(saved: String?, frames: List<Pair<Int, ByteArray>>): Boolean =
        !saved.isNullOrEmpty() && signature(frames) == saved
}
