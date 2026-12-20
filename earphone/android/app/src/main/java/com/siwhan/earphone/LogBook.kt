package com.siwhan.earphone

import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** 모든 신호를 파일에 남기고, 화면용으로 최근 500줄만 들고 있는다 */
class LogBook(private val file: File) {
    private val tf = SimpleDateFormat("HH:mm:ss.SSS", Locale.KOREA)
    private val shown = ArrayDeque<String>()
    @Volatile var count = 0
        private set

    /** fileLine: 파일에 남길 전체 줄, screenLine: 화면용 (없으면 같음) */
    @Synchronized private fun put(fileLine: String, screenLine: String = fileLine) {
        val t = tf.format(System.currentTimeMillis())
        file.appendText("$t $fileLine\n")
        val l = "$t $screenLine"
        shown.addLast(l)
        while (shown.size > 500) shown.removeFirst()
        count++
    }

    fun add(src: String, uuid: String, b: ByteArray) {
        val head = "[$src] $uuid (${b.size}B)"
        val guess = FrameGuess.describe(b)
        put("$head | ${Hex.of(b, Int.MAX_VALUE)} | $guess", "$head | ${Hex.of(b)} | $guess")
    }

    fun note(text: String) = put(text)

    @Synchronized fun recent(): List<String> = shown.toList()
}
