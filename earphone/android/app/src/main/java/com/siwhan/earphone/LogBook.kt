package com.siwhan.earphone

import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** 모든 신호를 파일에 남기고, 화면용으로 최근 500줄만 들고 있는다 */
class LogBook(private val file: File) {
    private val tf = SimpleDateFormat("HH:mm:ss.SSS", Locale.KOREA)
    private val shown = ArrayDeque<String>()
    var count = 0
        private set

    @Synchronized private fun put(line: String) {
        val l = "${tf.format(System.currentTimeMillis())} $line"
        file.appendText(l + "\n")
        shown.addLast(l)
        while (shown.size > 500) shown.removeFirst()
        count++
    }

    fun add(src: String, uuid: String, b: ByteArray) =
        put("[$src] ${uuid.takeLast(4).ifEmpty { uuid }} | ${Hex.of(b)} | ${FrameGuess.describe(b)}")

    fun note(text: String) = put(text)

    @Synchronized fun recent(): List<String> = shown.toList()
}
