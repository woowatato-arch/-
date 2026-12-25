package com.siwhan.picklecall

import kotlin.math.sqrt

/**
 * 인식된 문장에서 '지정이름'과 '전화줘'를 찾는다.
 * 한글을 자모(ㅍㅣㅋㅡㄹ)로 풀어 비교하므로 '비클', '피 클'처럼 조금 다르게 들려도 잡는다.
 */
object Match {
    /** cmd: null(이름만) / "call" / "callSpk"(스피커로 통화) / "micOn" / "micOff" / "hangup" / "spkOn" / "spkOff" */
    data class Hit(val nameFound: Boolean, val cmd: String?, val start: Int = -1, val extra: Int = 0, val dest: String? = null) {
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
        destIn(rest)?.let { return Hit(true, "nav", start, 0, it) }
        val (cmd, cmdEnd) = command(rest, callWord, callVars).let { withSpk(rest, it.first) to it.second }
        // 이름(·명령) 뒤에 남은 다른 말의 글자 수: 길면 대화나 TV 소리일 가능성이 높다
        val extra = if (cmd != null) rest.length - cmdEnd else rest.length
        return Hit(true, cmd, start, extra)
    }

    /** 명령 찾기: 가장 비슷한 명령 하나 (녹음 켜/꺼처럼 한 글자 차이도 구별) */
    fun command(raw: String, callWord: String, callVars: List<String>, loose: Boolean = false): Pair<String?, Int> {
        val t = norm(raw)
        if (t.isEmpty()) return null to -1
        val keys = mutableListOf<Pair<String, String>>()
        (listOf(callWord, "전화해", "전화해줘", "전화줘", "전화") + callVars)
            .forEach { keys += "call" to norm(it) }
        // 녹음 켜/꺼·끊어·스피커온/오프 명령은 사용자 요청으로 뺐다 (2026-12-21) — 통화('전화해')만 남김
        // 내비: 두 글자라 비슷한 말(대비·제비)이 많아서 똑같이 들릴 때만
        for (k in NAV_WORDS) { val i = t.indexOf(k); if (i >= 0) return "nav" to i + k.length }
        var bestK: String? = null; var bestS = 0f; var bestE = -1
        for ((k, key) in keys.filter { it.second.isNotEmpty() }) {
            val (sc, e) = best(t, key)
            if (sc > bestS + 0.001f) { bestS = sc; bestK = k; bestE = e }
        }
        if (bestS >= (if (loose) 0.7f else 0.75f)) return bestK to bestE
        val (lc, le) = best(t, "전화")
        if (lc >= (if (loose) 0.7f else 0.8f)) return "call" to le
        return null to -1
    }

    // ---------- 띵동 소리 걸러 내기 ----------
    /**
     * 말 구간이 앱이 낸 소리(from~until)와 겹치는지. 모두 실제 녹음 시각(ms).
     * 돌려주는 값: -1 = 버림, 0 = 그대로 씀, 양수 = 앞에서 이만큼(ms) 잘라 내고 씀
     */
    fun cutBeep(start: Long, end: Long, from: Long, until: Long): Long {
        if (end <= from || start >= until) return 0
        if (start < from) return 0                  // 띵동 전부터 하던 말은 살린다
        return if (end - until < 350) -1 else until - start
    }

    // ---------- 스피커로 전화해 ----------
    private val SPK_NOT = listOf("말고", "끄", "꺼", "없이", "빼고")
    /** '스피커로 전화해'처럼 통화 명령에 스피커가 붙었으면 "callSpk", 아니면 받은 명령 그대로 */
    fun withSpk(raw: String, cmd: String?): String? {
        if (cmd != "call") return cmd
        val t = norm(raw)
        return if (best(t, "스피커").first >= 0.75f && SPK_NOT.none { t.contains(it) }) "callSpk" else cmd
    }
    private val SPK_TAIL = Regex("^(폰)?(으로|로|를켜고|켜고|켜서|를)?")

    // ---------- 내비 ----------
    private val NAV_WORDS = listOf("내비게이션", "네비게이션", "내비", "네비", "길안내")
    private val GUIDE = Regex("^(.{2,24}?)(으로|까지)?(길안내|안내)(해줘|해주세요|해|시작해줘|시작해|시작)?$")
    private val GO = Regex("^(.{2,24}?)(으로|로|까지)?(가자|가줘|갈래|가고싶어|찾아가줘|데려다줘)$")
    private val CANCEL = listOf("취소", "그만", "됐어", "안가")
    private val NO = listOf("아니", "아냐", "아뇨", "안맞", "틀려", "틀렸", "다시")
    private val YES = listOf("맞아", "맞습니다", "맞어", "그래", "좋아", "출발", "가자", "오케이", "시작", "응응", "네네")
    private val YES1 = setOf("응", "네", "예", "어", "웅", "ok", "넵", "넹")

    /** '인천공항 안내해'처럼 목적지까지 한 번에 말했으면 목적지, 아니면 null */
    fun destIn(raw: String): String? {
        val t = norm(raw)
        val m = GUIDE.find(t) ?: return null
        val d = m.groupValues[1]
        return if (d in NAV_WORDS || d in listOf("내비로", "네비로")) null else d
    }

    /** 목적지 대답에서 '~으로 가자', '~ 안내해 줘' 같은 꼬리말을 뗀다 */
    fun cleanDest(raw: String): String {
        val t = norm(raw)
        GUIDE.find(t)?.let { return it.groupValues[1] }
        GO.find(t)?.let { m ->
            val d = m.groupValues[1]
            // '종로 가자'의 '로'는 이름의 일부: 받침(ㄹ 제외) 뒤에는 '로'가 아니라 '으로'가 붙는다
            if (m.groupValues[2] == "로" && d.last() in '가'..'힣') {
                val j = (d.last() - '가') % 28
                if (j != 0 && j != 8) return d + "로"
            }
            return d
        }
        return t.removeSuffix("까지").let { if (it.length > 3) it.removeSuffix("으로") else it }
    }

    private val CANCEL_ONLY = Regex("취소(해|해줘|해라|요|할게|하자)?")
    /** 말 전체가 "취소"·"취소해"인지 */
    fun saidCancel(raw: String) = CANCEL_ONLY.matches(norm(raw))
    fun isCancel(raw: String) = norm(raw).let { t -> t.length <= 8 && CANCEL.any { t.contains(it) } }

    /** '맞나요?'에 대한 대답: yes / no / cancel / null(모름) */
    fun yesNo(raw: String): String? {
        val t = norm(raw)
        if (t.isEmpty() || t.length > 10) return null
        return when {
            isCancel(t) -> "cancel"
            NO.any { t.contains(it) } -> if (t.length <= 6) "no" else null   // '아니 김포공항으로'는 제미나이가 판단
            t in YES1 || YES.any { t.contains(it) } -> "yes"
            else -> null
        }
    }

    /** 휴대폰 엔진이 이름을 글자 그대로 또렷하게 들었는지 (비슷한 정도면 false → 제미나이가 확인) */
    fun exactName(raw: String, name: String, nameVars: List<String>): Boolean {
        val t = norm(raw)
        return (listOf(name) + nameVars).map(::norm).any { it.length >= 3 && t.startsWith(it) }
    }

    /**
     * "하이 빅스비"를 부른 말인지. 소리가 하이피클과 비슷해 이 앱이 가로채곤 했다 (2026-12-24 17:41~18:05 로그의 실제 표기로 만듦)
     * 앞의 '하이/아이'를 떼고, 남은 말이 빅스비 쪽에 더 가까운지 본다
     */
    fun bixby(raw: String, name: String): Boolean {
        val t = norm(raw).take(7)
        if (t.length < 3 || "빅스" in norm(name)) return false
        if ("빅스" in t || "빅쓰" in t || "빅시비" in t) return true
        val b = BIXBY.maxOf { nameLike(t, it) }
        val n = nameLike(t, name)
        return b >= 0.62f && b > n + 0.04f
    }
    private val BIXBY = listOf("하이빅스비", "하이비스빅", "아이비스빅", "하이비익스빅", "하이비쓰릭")
    /** "분홍이 (실행해줘)": 듣기를 끄라는 말. 듣는 중에는 빅스비가 깨어나지 못할 때가 있어 이 앱이 직접 알아듣는다 */
    fun isOff(raw: String) = "분홍" in norm(raw)
    /** "하이 빅스비 → 띵동" 뒤의 말이 끄는 말인지. 이때는 이미 듣는 중이라 "초록이"만 빼고 "실행해줘"면 끈다 */
    /** 연락처 '피클'(통화)·'피클스피커'(스피커 통화)에 넣는 번호. 010-0으로 시작하는 번호는 쓰는 사람이 없다 */
    const val NUM_CALL = "01000000000"
    const val NUM_SPK = "01000000001"
    /** 이 앱이 가로챌 번호인지. 해외에서는 앞에 82나 0082가 붙으므로 끝 10자리를 본다 */
    fun pickleNumber(raw: String): String? {
        val d = raw.filter { it.isDigit() }
        if (d.length !in 10..16) return null
        return when (d.takeLast(10)) { NUM_CALL.drop(1) -> "call"; NUM_SPK.drop(1) -> "callSpk"; else -> null }
    }
    /** "엄마한테 전화해줘"처럼 피클이 아닌 사람에게 거는 말인지. 이런 말은 빅스비에게 맡긴다 */
    fun toOther(raw: String): Boolean {
        val t = norm(raw)
        val i = listOf("한테", "에게").map { t.indexOf(it) }.filter { it > 0 }.minOrNull() ?: return false
        val who = t.substring(0, i)
        return "스피" !in who && (2..minOf(3, who.length)).none { nameLike(who.takeLast(it), "피클") >= 0.55f }
    }
    /** 빅스비에게 하듯 한 말 가운데 이 앱이 바로 할 수 있는 것: "피클과 통화해줘"·"노랑이" → call, "네비게이션 켜줘" → nav */
    fun direct(raw: String): String? {
        val t = norm(raw)
        if (toOther(t)) return null
        return when {
            listOf("네비", "내비", "파랑", "파란", "바랑이").any { it in t } -> "nav"
            "주황" in t -> "callSpk"
            listOf("노랑", "노란", "통화", "전화").any { it in t } -> if ("스피" in t) "callSpk" else "call"
            else -> null
        }
    }
    fun offAfterBeep(raw: String): Boolean {
        val t = norm(raw)
        if (direct(t) != null) return false
        return isOff(t) || (listOf("실행", "시래", "시행").any { it in t } && "초록" !in t && "조로" !in t)
    }

    /** 띵동 뒤에 온 말이 빅스비에게 한 부탁인지 ("초록이 실행해줘"). 이 앱의 명령에는 '실행'이 없다 */
    fun forBixby(raw: String) = norm(raw).let { t -> listOf("실행", "시래기", "빅스", "초록이", "분홍이").any { it in t } }

    /**
     * 배워 둔 다른 발음 가운데 쓸 수 있는 것만. 길이나 소리가 너무 다르면 버린다.
     * (2026-12-24: 이어폰 등록 때 잘못 들은 "어"·"오"가 이름으로 저장돼, 부르지 않아도 반응했다)
     */
    fun cleanVars(vars: List<String>, word: String): List<String> {
        val w = norm(word)
        // 이름이 길면 더 엄격하게. "하이튼"처럼 평소 쓰는 말이 이름으로 저장되면 대화 중에 반응한다 (2026-12-25 이어폰 등록 로그)
        val min = if (w.length >= 4) 0.6f else 0.5f
        return vars.map(::norm).distinct().filter { it.length in maxOf(2, w.length - 1)..w.length + 2 && nameLike(it, w) >= min && it !in COMMON && !bixby(it, w) }
    }
    private val COMMON = setOf("하이튼", "하이트", "하이힐", "하이킥", "하이킹", "하이패스", "하이라이트", "하이닉스", "마이클", "바이클", "사이클")

    /** 말 전체가 이름과 비슷한지 (0~1). "에피클"·"아이비클"처럼 휴대폰 엔진이 늘 조금 다르게 듣는 발음용 */
    fun nameLike(raw: String, name: String): Float {
        val a = jamo(norm(raw)); val b = jamo(norm(name))
        if (a.isEmpty() || b.isEmpty()) return 0f
        return 1f - lev(a, b).toFloat() / maxOf(a.length, b.length)
    }

    /** 짧고 또렷한 명령이면 "nav"/"call"/"callSpk". 다른 말이 섞였거나 목적지가 있으면 null → 제미나이가 판단 */
    fun exactCmd(raw: String, callWord: String): String? {
        val t = norm(raw)
        if (destIn(t) != null) return null
        // '스피커로'를 떼고 남은 말이 또렷한 통화 명령인지 본다
        val (ss, st, se) = bestAt(t, "스피커")
        if (ss >= 0.75f && st in 0..1) return if (exactCmd(t.substring(se).replace(SPK_TAIL, ""), callWord) == "call") "callSpk" else null
        for ((k, w) in NAV_WORDS.map { "nav" to it } + listOf("call" to norm(callWord), "call" to "전화해", "call" to "전화줘")) {
            val i = if (w.isEmpty()) -1 else t.indexOf(w)
            if (i in 0..1 && t.length - w.length <= 3) return k
        }
        return null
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
