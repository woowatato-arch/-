package com.siwhan.earphone

/**
 * 터치 신호 서명 — 터치할 때 300ms 안에 오는 69·45 알림 묶음에서
 * '0이 아닌 첫 45 상태'(앞 9바이트)만 쓴다. 69 값은 음량 단계라 바뀌므로 서명에서 뺀다(리뷰 4),
 * 0으로 돌아온 45 알림은 묶음에 들어와도 무시한다(리뷰 5).
 */
object TouchPattern {
    private fun nonZero45(frames: List<Pair<Int, ByteArray>>) =
        frames.firstOrNull { it.first == 0x45 && it.second.take(9).any { b -> b.toInt() != 0 } }?.second

    /** 69 알림이 있어야 터치로 본다 (사진·녹음 상태 45만 온 것은 터치 아님) */
    fun isTouch(frames: List<Pair<Int, ByteArray>>): Boolean =
        frames.any { it.first == 0x69 } && nonZero45(frames) != null

    fun signature(frames: List<Pair<Int, ByteArray>>): String =
        nonZero45(frames)?.let { d -> "45:" + d.take(9).joinToString("") { "%02X".format(it.toInt() and 0xFF) } } ?: ""

    fun matches(saved: String?, frames: List<Pair<Int, ByteArray>>): Boolean =
        !saved.isNullOrEmpty() && signature(frames) == saved
}
