package com.siwhan.glasses

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Gemini API (REST, generateContent). API 키는 헤더(x-goog-api-key)로만 보내고 로그에 남기지 않는다.
 */
object Gemini {

    /** thinkingConfig를 받지 않는 모델 (한 번 400이 나면 기억) */
    private val noThinkingCfg = java.util.Collections.synchronizedSet(HashSet<String>())
    /** 마지막 검색 답변에서 구글에 검색한 말 (비어 있으면 검색 안 함) */
    @Volatile var lastSearch = ""

    const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
    const val FLASH_MODEL = "gemini-3.5-flash"          // 통역용: 받아쓰기가 더 정확 (이어폰 시험에서 확인)
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"

    const val SYSTEM = "너는 스마트 안경에 들어 있는 음성 비서야. 사용자의 음성 질문에 한국어로 답해. " +
            "답은 귀로 듣기 좋게 1~3문장, 마크다운·별표·목록·이모지 없이 말하듯이 써. " +
            "사진이 함께 오면 그건 사용자가 지금 안경으로 보고 있는 장면이야. 질문과 관련 있을 때만 사진을 참고해. " +
            "사진이 없으면 사용자 주변이나 눈앞의 모습을 절대 지어내지 마. " +
            "날씨·뉴스·가격·경기 결과처럼 지금 시점 정보는 검색 결과가 없으면 지어내지 말고 '지금 정보를 확인하지 못했어요'라고 말해."

    /** 오늘 날짜·시각 (v0.19): '오늘'·'내일'·'무슨 요일' 질문을 틀리지 않게 */
    fun today(): String = java.text.SimpleDateFormat("yyyy년 M월 d일 EEEE HH시 mm분", java.util.Locale.KOREA).format(java.util.Date())

    /** 1단계: 음성만 보고 사진·검색·위치가 필요한지, 촬영 명령인지 AI가 판단 */
    const val DECIDE = "음성 질문을 듣고 JSON 하나로만 답해: " +
            "{\"question\": 들은 질문을 한국어로 그대로 적은 것, " +
            "\"need_photo\": 사용자가 지금 보고 있는 것·눈앞·주변·이거·저거·글자 읽기·색깔처럼 안경 카메라로 봐야 답할 수 있으면 true 아니면 false, " +
            "\"realtime\": 날씨·뉴스·주가·환율·경기 결과·영업시간·최신 소식처럼 지금 시점의 정보를 찾아봐야 답할 수 있으면 true 아니면 false, " +
            "\"action\": 사진을 찍어(저장해) 달라는 명령이면 \"photo\", 동영상(영상)을 찍어 달라는 명령이면 \"video\", 동영상 촬영을 멈추라는 명령이면 \"video_stop\", 아니면 빈 문자열 (이거 뭐야처럼 보고 답하는 질문은 action이 아님), " +
            "\"need_place\": 여기가 어디야·지금 내 위치·이 근처처럼 사용자가 지금 있는 곳을 알아야 답할 수 있으면 true 아니면 false, " +
            "\"answer\": need_photo·realtime·need_place가 모두 false이고 action도 비었을 때의 음성용 답(1~3문장), 아니면 빈 문자열}"

    class Decision(val question: String, val needPhoto: Boolean, val realtime: Boolean, val needPlace: Boolean, val action: String, val answer: String, val ms: Long)

    fun decide(key: String, model: String, wav: File): Decision {
        val t0 = System.currentTimeMillis()
        // 지시를 시스템 쪽에 두어 음성이 비었을 때 지시문을 그대로 '질문'으로 돌려주지 않게
        val raw = askRaw(key, model, "첨부한 음성 질문을 듣고 지시대로 JSON으로만 답해.", wav, null, json = true, system = SYSTEM + " " + DECIDE, fast = true)
        val j = JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1))
        return Decision(j.optString("question"), j.optBoolean("need_photo"), j.optBoolean("realtime"), j.optBoolean("need_place"),
            j.optString("action"), j.optString("answer"), System.currentTimeMillis() - t0)
    }

    class Answer(val text: String, val ms: Long)

    fun ask(key: String, model: String, question: String?, wav: File?, jpg: File?, search: Boolean = false): Answer {
        val t0 = System.currentTimeMillis()
        return Answer(askRaw(key, model, question, wav, jpg, json = false, search = search, fast = true), System.currentTimeMillis() - t0)
    }

    /** 실시간 질문·위치 질문: 구글 검색 연결(grounding)로 찾아서 답한다 */
    fun askLive(key: String, model: String, question: String, place: String?): Answer = ask(key, model,
        "질문: $question\n구글 검색 결과를 근거로 답해. " +
            (if (!place.isNullOrBlank()) "사용자는 지금 $place 에 있어. 질문에 지역이 없으면 이 지역 기준으로 답하고, 답에 지역 이름을 한 번 말해."
             else "지역이 필요한데 말하지 않았으면 지역을 지어내지 말고 '어느 지역인지 말해 주세요'라고 되물어."),
        null, null, search = true)

    private fun askRaw(key: String, model: String, question: String?, wav: File?, jpg: File?, json: Boolean, system: String = SYSTEM,
                       search: Boolean = false, fast: Boolean = false): String {
        val parts = JSONArray()
        if (wav != null) parts.put(inline("audio/wav", wav.readBytes()))
        if (jpg != null) parts.put(inline("image/jpeg", jpg.readBytes()))
        parts.put(JSONObject().put("text", question ?: "음성 질문에 답해 줘."))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system + " 지금은 " + today() + "이야."))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        if (search) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val gc = JSONObject()
        if (json) gc.put("responseMimeType", "application/json")
        // 속도: 생각(thinking)을 줄여 답을 빨리 받는다. 이 모델이 설정을 모르면(400) 빼고 다시.
        val useFast = fast && !noThinkingCfg.contains(model)
        if (useFast) gc.put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
        if (gc.length() > 0) body.put("generationConfig", gc)
        val res = try { post("$BASE/models/$model:generateContent", key, body.toString()) }
            catch (e: RuntimeException) {
                if (useFast && e.message?.startsWith("HTTP 400") == true && e.message?.contains("API key", true) != true) {
                    noThinkingCfg.add(model); gc.remove("thinkingConfig")
                    if (gc.length() > 0) body.put("generationConfig", gc) else body.remove("generationConfig")
                    post("$BASE/models/$model:generateContent", key, body.toString())
                } else throw e
            }
        val js = JSONObject(res)
        val sb = StringBuilder()
        val cands = js.optJSONArray("candidates")
        if (cands != null && cands.length() > 0) {
            val ps = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
            if (ps != null) for (i in 0 until ps.length()) sb.append(ps.getJSONObject(i).optString("text"))
        }
        if (search) {   // 실제로 구글 검색을 썼는지 (기록용)
            val gm = cands?.optJSONObject(0)?.optJSONObject("groundingMetadata")
            lastSearch = gm?.optJSONArray("webSearchQueries")?.let { q -> (0 until q.length()).joinToString(" / ") { q.optString(it) } } ?: ""
        }
        if (sb.isEmpty()) throw RuntimeException("답변이 비어 있어요: " + res.take(300))
        return sb.toString().trim()
    }

    /** 실시간 통역: 한국어면 target 언어로, 다른 언어면 한국어로 */
    class Interp(val heard: String, val translation: String, val toKorean: Boolean, val ms: Long)

    fun interpret(key: String, model: String, wav: File, target: String): Interp {
        val t0 = System.currentTimeMillis()
        val sys = "너는 한국어와 $target 사이의 정확하고 자연스러운 동시통역사야. 첨부한 음성을 듣고 JSON 하나로만 답해: " +
            "{\"heard\": 들은 말을 원래 언어의 글자 그대로 적은 것, " +
            "\"translation\": 들은 말이 한국어면 $target 로, $target 이면 자연스러운 한국어로 번역한 문장}. " +
            "들리는 말은 한국어 아니면 $target 둘 중 하나야. heard는 원래 언어 글자로만 적어: 한국어는 한글, 중국어는 반드시 한자, 일본어는 일본 글자. 외국어를 한글 소리로 받아적지 마. " +
            "배경음악·효과음만 있거나 말이 또렷하지 않아 확실하지 않으면 지어내지 말고 heard와 translation을 빈 문자열로. 설명은 붙이지 마."
        val raw = askRaw(key, model, "이 음성을 통역해.", wav, null, json = true, system = sys, fast = true)
        val j = JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1))
        val tr = j.optString("translation")
        // 방향은 AI 표시 대신 번역문에 한글이 있는지로 정한다 (중국어를 한국어 목소리로 읽는 문제 방지)
        return Interp(j.optString("heard"), tr, isKorean(tr), System.currentTimeMillis() - t0)
    }

    fun isKorean(s: String): Boolean {
        val letters = s.count { it.isLetter() }
        val ko = s.count { it in '\uAC00'..'\uD7A3' || it in '\u3131'..'\u318E' }
        return letters > 0 && ko * 2 >= letters
    }

    /** 오류 내용을 사람이 알아듣는 말로 (키·한도 오류는 다시 보내지 않음) */
    fun why(m: String): String = when {
        m.contains("Unable to resolve host") || m.contains("timeout", true) -> "인터넷 연결 문제예요"
        m.contains("HTTP 400") && m.contains("API key", true) -> "API 키가 올바르지 않아요"
        m.contains("HTTP 401") || m.contains("HTTP 403") -> "이 키로는 사용 권한이 없어요"
        m.contains("HTTP 404") -> "모델 이름을 찾을 수 없어요"
        m.contains("HTTP 429") -> "사용 한도를 넘었어요. 잠시 뒤 다시 해 보세요"
        m.contains("HTTP 5") -> "AI 서버가 잠시 바빠요"
        else -> m.take(100)
    }

    /** 사진 속 글자 읽고 한국어로 번역 */
    const val READ_TEXT = "지금 안경으로 보고 있는 장면이야. 사진 속 글자(간판·메뉴·안내문 등)를 읽고 한국어로 번역해서 말해 줘. " +
        "외국어면 '원문 뜻은 ~예요'처럼 한국어로 자연스럽게, 이미 한국어면 그대로 읽어 줘. " +
        "한자를 한국 한자음으로 읽지 말고 한국 사람이 실제로 쓰는 말로 옮겨 (예: 小吃 → 간식·길거리 음식, 米粉 → 쌀국수). " +
        "글자가 없거나 너무 작아 안 보이면 '글자가 잘 안 보여요, 조금 더 가까이 가 주세요'라고 말해."

    /** 이 키로 쓸 수 있는 Flash 계열 모델 이름 목록 */
    fun listModels(key: String): List<String> {
        val res = get("$BASE/models?pageSize=200", key)
        val arr = JSONObject(res).optJSONArray("models") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it).optString("name").removePrefix("models/") }
            .filter { it.contains("flash") }
    }

    /** 음성으로 읽기 좋게 정리: 마크다운 기호 제거 */
    fun forSpeech(s: String): String =
        s.replace(Regex("[*#`_>|]"), "").replace(Regex("\\[(.*?)\\]\\(.*?\\)"), "$1")
            .replace(Regex("\\s+"), " ").trim()

    private fun inline(mime: String, bytes: ByteArray) = JSONObject().put("inline_data",
        JSONObject().put("mime_type", mime).put("data", Base64.encodeToString(bytes, Base64.NO_WRAP)))

    private fun post(url: String, key: String, body: String): String {
        var last: Exception? = null
        repeat(3) { n ->
            try { return http(url, key, body) }
            catch (e: java.io.IOException) { last = e; Thread.sleep(800L * (n + 1)) }   // 인터넷 순간 끊김: 0.8초, 1.6초 뒤 다시
        }
        throw last!!
    }
    private fun get(url: String, key: String): String = http(url, key, null)

    private fun http(url: String, key: String, body: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 60000
        c.setRequestProperty("x-goog-api-key", key)
        if (body != null) {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        c.disconnect()
        if (code !in 200..299) {
            val msg = try { JSONObject(text).optJSONObject("error")?.optString("message") ?: text } catch (_: Exception) { text }
            throw RuntimeException("HTTP $code: " + msg.replace(key, "***").take(300))
        }
        return text
    }
}
