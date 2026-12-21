package com.siwhan.picklecall

import kotlin.math.sqrt

/**
 * 인식된 문장에서 '지정이름'과 '전화줘'를 찾는다.
 * 한글을 자모(ㅍㅣㅋㅡㄹ)로 풀어 비교하므로 '비클', '피 클'처럼 조금 다르게 들려도 잡는다.
 */
object Match {
    /** cmd: null(이름만) / "call" / "micOn" / "micOff" / "hangup" / "spkOn" / "spkOff" */
    data class Hit(val nameFound: Boolean, val cmd: String?, val start: Int = -1, val extra: Int = 0) {
        val call get() = cmd == "call"
    }

    private const val CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
    private const val JUNG = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
    private const val JONG = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"

    fun norm(s: String) = s.replace(Regex("[^가-힣a-zA-Z0-9]"), "").lowercase()

    fun jamo(s: String): String {
        val sb = StringBuilder()
        for (c in s) {
            if (c in '가'..'힣') {
                val i = c - '가'
                sb.append(CHO[i / 588]).append(JUNG[(i % 588) / 28])
                val j = i % 28
                if (j > 0) sb.append(JONG[j])
            } else sb.append(c)
        }
        return sb.toString()
    }

    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val t = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = t
            }
        }
        return d[b.length]
    }

    /** text 안에서 key 와 가장 비슷한 구간. 반환: (유사도 0~1, 구간 끝 글자 위치) */
    fun best(text: String, key: String): Pair<Float, Int> = bestAt(text, key).let { it.first to it.third }

    /** 반환: (유사도, 시작 위치, 끝 위치) */
    fun bestAt(text: String, key: String): Triple<Float, Int, Int> {
        if (key.isEmpty() || text.isEmpty()) return Triple(0f, -1, -1)
        val idx = text.indexOf(key)
        if (idx >= 0) return Triple(1f, idx, idx + key.length)
        val kj = jamo(key)
        var bestS = 0f; var bestEnd = -1; var bestSt = -1
        for (len in maxOf(1, key.length - 1)..key.length + 1) {
            for (st in 0..text.length - len) {
                if (st + len > text.length) break
                val wj = jamo(text.substring(st, st + len))
                val s = 1f - lev(wj, kj).toFloat() / maxOf(wj.length, kj.length)
                if (s > bestS) { bestS = s; bestEnd = st + len; bestSt = st }
            }
        }
        return Triple(bestS, bestSt, bestEnd)
    }

    /** loose: 제미나이가 한 번 더 확인할 때는 '비슷하게만' 들려도 후보로 본다 */
    fun find(raw: String, name: String, nameVars: List<String>, callWord: String, callVars: List<String>, loose: Boolean = false): Hit {
        val t = norm(raw)
        var nameS = 0f; var end = -1; var start = -1
        for (k in (listOf(name) + nameVars).map(::norm).filter { it.isNotEmpty() }.distinct()) {
            val (s, st, e) = bestAt(t, k)
            if (s > nameS) { nameS = s; end = e; start = st }
        }
        // 짧은 이름일수록 조금 더 엄격하게
        val need = (if (norm(name).length <= 2) 0.8f else 0.68f) - if (loose) 0.18f else 0f
        if (nameS < need) return Hit(false, null)
        val rest = if (end in 0..t.length) t.substring(end) else t
        val (cmd, cmdEnd) = command(rest, callWord, callVars)
        // 이름(·명령) 뒤에 남은 다른 말의 글자 수: 길면 대화나 TV 소리일 가능성이 높다
        val extra = if (cmd != null) rest.length - cmdEnd else rest.length
        return Hit(true, cmd, start, extra)
    }

    /** 명령 찾기: 가장 비슷한 명령 하나 (녹음 켜/꺼처럼 한 글자 차이도 구별) */
    fun command(raw: String, callWord: String, callVars: List<String>, loose: Boolean = false): Pair<String?, Int> {
        val t = norm(raw)
        if (t.isEmpty()) return null to -1
        val keys = mutableListOf<Pair<String, String>>()
        (listOf(callWord, "연락해", "연락해줘", "연락", "전화줘", "전화해", "전화") + callVars)
            .forEach { keys += "call" to norm(it) }
        listOf("녹음켜", "녹음켜줘", "녹음시작", "녹음해", "녹음해줘", "녹음켜기").forEach { keys += "micOn" to it }
        listOf("녹음꺼", "녹음꺼줘", "녹음중지", "녹음멈춰", "녹음끝", "녹음그만", "녹음끄기", "녹음종료").forEach { keys += "micOff" to it }
        listOf("스피커온", "스피커켜", "스피커켜줘", "스피커틀어", "스피커on").forEach { keys += "spkOn" to it }
        listOf("스피커오프", "스피커꺼", "스피커꺼줘", "스피커off").forEach { keys += "spkOff" to it }
        // 끊기는 '이름 + 끊어'로만 (예: 짱구야 끊어)
        listOf("끊어", "끊어줘").forEach { keys += "hangup" to it }
        var bestK: String? = null; var bestS = 0f; var bestE = -1
        for ((k, key) in keys.filter { it.second.isNotEmpty() }) {
            val (sc, e) = best(t, key)
            if (sc > bestS + 0.001f) { bestS = sc; bestK = k; bestE = e }
        }
        if (bestS >= (if (loose) 0.7f else 0.75f)) return bestK to bestE
        // 너그럽게: '녹음'과 비슷한 말이 있으면 🎤 (켜기·끄기는 같은 버튼이라 구별이 덜 중요)
        val (mic, me) = best(t, "녹음")
        if (mic >= (if (loose) 0.6f else 0.7f)) {
            val off = Regex("꺼|끄|끝|중지|멈|그만|종료|정지").containsMatchIn(t.substring(maxOf(0, me - 1)))
            return (if (off) "micOff" else "micOn") to t.length
        }
        val (lc, le) = best(t, "연락")
        if (lc >= (if (loose) 0.7f else 0.8f)) return "call" to le
        return null to -1
    }

    /** 등록 문장에서 이름 부분 / 전화 부분을 떼어 낸다 */
    fun splitCall(raw: String, callWord: String): Pair<String, String> {
        val t = norm(raw)
        var bestS = 0f; var bestStart = -1
        for (k in listOf(norm(callWord), "전화").distinct()) {
            val (s, e) = best(t, k)
            if (s > bestS) { bestS = s; bestStart = e - k.length }
        }
        if (bestS < 0.6f || bestStart <= 0) return t to ""
        return t.substring(0, bestStart) to t.substring(bestStart)
    }

    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size) return 0f
        var d = 0.0; var na = 0.0; var nb = 0.0
        for (i in a.indices) { d += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
        return if (na == 0.0 || nb == 0.0) 0f else (d / (sqrt(na) * sqrt(nb))).toFloat()
    }
}
