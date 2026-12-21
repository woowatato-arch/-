package com.siwhan.earphone

import java.io.IOException

/** 실시간 검색이 필요한 질문을 어디로 보낼지 (v0.7) */
object SearchRoute {
    const val GEMINI = 0; const val PICKLE = 1; const val DUET = 2
    val NAMES = listOf("제미나이", "피클", "Claude Duet")
    enum class Route { GEMINI_PLAIN, GEMINI_SEARCH, HANDOFF }

    /** 실시간 질문이 아니면 늘 앱 안 제미나이. 실시간이면 고른 앱(앱을 아직 안 골랐으면 제미나이 검색) */
    fun route(realtime: Boolean, app: Int, pkg: String?): Route = when {
        !realtime -> Route.GEMINI_PLAIN
        app == GEMINI || pkg.isNullOrEmpty() -> Route.GEMINI_SEARCH
        else -> Route.HANDOFF
    }
}

/** 다른 앱으로 질문 넘기기: 공유로 받을 수 있으면 공유, 아니면 클립보드에 복사하고 앱만 켬 */
object Handoff {
    enum class Mode { SHARE, CLIPBOARD_LAUNCH, NONE }
    fun mode(canShare: Boolean, canLaunch: Boolean): Mode =
        if (canShare) Mode.SHARE else if (canLaunch) Mode.CLIPBOARD_LAUNCH else Mode.NONE
}

/** 인터넷이 잠깐 끊겨 실패하면 연결될 때까지(최대 maxWaitMs) 기다렸다가 딱 1번 다시 */
object NetRetry {
    fun <T> run(isOnline: () -> Boolean, sleep: (Long) -> Unit, onWait: () -> Unit, maxWaitMs: Long = 10_000, block: () -> T): T {
        try { return block() } catch (e: IOException) {
            onWait()
            var waited = 0L
            while (!isOnline() && waited < maxWaitMs) { sleep(500); waited += 500 }
            return block()
        }
    }
}

/** 3탭(이전 곡) = AI 부르기. 누를 때(첫 신호)만, 1.5초 안 중복은 무시 */
class TapCall(private val gapMs: Long = 1500) {
    private var last = -1L
    fun isAiCall(keyCode: Int, down: Boolean, repeat: Int, now: Long): Boolean {
        if (keyCode != KEY_PREVIOUS || !down || repeat != 0) return false
        if (last >= 0 && now - last < gapMs) return false
        last = now; return true
    }
    companion object { const val KEY_PREVIOUS = 88 }   // KeyEvent.KEYCODE_MEDIA_PREVIOUS
}

/** 미리보기 모드: 약 3초마다 사진, 1분 뒤 자동으로 꺼짐 */
class PreviewLoop(private val intervalMs: Long = 3000, val maxMs: Long = 60_000) {
    private var startedAt = -1L
    private var lastShot = -1L
    val running get() = startedAt >= 0
    fun start(now: Long) { startedAt = now; lastShot = -1L }
    fun stop() { startedAt = -1L; lastShot = -1L }
    fun expired(now: Long) = running && now - startedAt >= maxMs
    fun leftSec(now: Long) = if (!running) 0 else ((maxMs - (now - startedAt) + 999) / 1000).coerceAtLeast(0).toInt()
    fun shouldShoot(now: Long, busy: Boolean) =
        running && !expired(now) && !busy && (lastShot < 0 || now - lastShot >= intervalMs)
    fun shot(now: Long) { lastShot = now }
}

/** 오류 메시지를 사람이 알아듣는 이유로 (홈 화면 표시용) */
object AiError {
    fun reason(msg: String?): String {
        val m = msg ?: ""
        return when {
            m.contains("resolve host", true) || m.contains("timeout", true) || m.contains("timed out", true) ||
                m.contains("network", true) || m.contains("connection", true) -> "인터넷이 끊겨서 답을 못 받았어요. 연결을 확인하고 다시 눌러 주세요"
            m.contains("HTTP 429") -> "AI 사용량 한도에 걸렸어요. 잠시 뒤 다시 해 주세요"
            m.contains("API key", true) || m.contains("HTTP 401") || m.contains("HTTP 403") -> "API 키를 확인해 주세요 (설정 › AI 연결)"
            m.contains("HTTP 404") -> "모델 이름을 확인해 주세요 (설정 › AI 연결)"
            else -> "AI 서버에서 답을 못 받았어요 (설정 › 개발자 화면에서 원인 확인)"
        }
    }
}

/**
 * 통화 마이크 말소리 판정 (v0.7.1). 20ms마다 소리 크기(rms)를 넣는다.
 * - 처음 0.5초는 통화 마이크 켜질 때 '딸깍' 소리라 무시
 * - 큰 소리가 합쳐서 0.2초 넘어야 '말 시작' (짧은 잡음으로 끝나지 않게)
 * - 말 시작 뒤 endMs(최소 1.2초) 조용하면 끝, 6초 안에 말이 없으면 취소, 최대 20초
 */
class SpeechDetector(endMs: Int, private val loud: Double = 700.0) {
    enum class State { WAIT, SPEAKING, DONE, NO_SPEECH, MAX }
    private val end = maxOf(endMs, 1200)
    var t = 0; private set
    var loudMs = 0; private set
    var peak = 0.0; private set
    private var quiet = 0
    val spoke get() = loudMs >= 200
    fun push(rms: Double, ms: Int = 20): State {
        t += ms
        if (t <= 500) return State.WAIT
        if (rms > peak) peak = rms
        if (rms > loud) { loudMs += ms; quiet = 0 } else quiet += ms
        return when {
            t >= 20_000 -> State.MAX
            !spoke && t >= 6_000 -> State.NO_SPEECH
            spoke && quiet >= end -> State.DONE
            spoke -> State.SPEAKING
            else -> State.WAIT
        }
    }
}

/**
 * 통역 결과를 순서대로 내보내기 (v0.8.4): 여러 구간을 동시에 AI에 보내도
 * 말한 순서대로 화면·소리로 나오게 한다. 실패·빈 결과는 null로 끝내 다음 차례를 막지 않는다.
 */
class InOrder<T> {
    private var nextSeq = 0
    private var issued = 0
    private val done = HashMap<Int, T?>()
    @Synchronized fun take(): Int = issued++
    /** seq 결과가 나오면, 지금 순서대로 내보낼 수 있는 결과들을 돌려준다 */
    @Synchronized fun complete(seq: Int, value: T?): List<T> {
        done[seq] = value
        val out = ArrayList<T>()
        while (done.containsKey(nextSeq)) { done.remove(nextSeq)?.let { out += it }; nextSeq++ }
        return out
    }
}

/** 통역 도우미 (v0.7.3) */
object Interp2 {
    /** 한글 글자가 절반 이상이면 한국어 문장 */
    fun isKorean(s: String): Boolean {
        val letters = s.filter { it.isLetter() }
        if (letters.isEmpty()) return false
        return letters.count { it in '\uAC00'..'\uD7A3' || it in '\u3131'..'\u318E' } * 2 >= letters.length
    }
    /** 말소리 없는 조용한 구간 (v0.7.9 기록: 최대 1650~2106, 평균 370~435는 빈 통역, 말소리는 최대 30000·평균 3000 이상) */
    // v0.8.3: 10초 중 짧게 한마디만 한 구간(최대 30000·평균 476)이 건너뛰어진 일 → 큰 소리가 있으면 보냄
    fun isSilent(peak: Int, rms: Int): Boolean = peak < 4000 || (rms < 500 && peak < 12000)

    /** 음성이 비었을 때 AI가 지시문('이 음성을 통역해')을 그대로 돌려준 경우 */
    fun isEcho(heard: String): Boolean = heard.replace(" ", "").contains("이음성을통역")

    /** 부르는 말(Hi Luma)만 있는 문장은 통역하지 않음 */
    fun onlyWakeWord(heard: String): Boolean =
        heard.replace(Regex("(?i)hi\\s*luma|하이\\s*루마|哈啰|嗨鲁马|[\\s.,!?。，！？]"), "").isEmpty()
}
