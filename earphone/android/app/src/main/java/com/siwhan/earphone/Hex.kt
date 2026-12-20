package com.siwhan.earphone

/** 바이트 ↔ 헥스 글자 */
object Hex {
    fun of(b: ByteArray, max: Int = 64): String {
        val s = b.take(max).joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
        return if (b.size > max) "$s …(+${b.size - max})" else s
    }

    /** "ab 55", "AB,55", "AB55" 모두 허용. 잘못되면 null */
    fun parse(s: String): ByteArray? {
        val t = s.replace(Regex("[\\s,]"), "")
        if (t.isEmpty() || t.length % 2 != 0 || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return ByteArray(t.length / 2) { t.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}
