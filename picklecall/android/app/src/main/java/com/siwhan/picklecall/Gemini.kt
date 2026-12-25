package com.siwhan.picklecall

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 제미나이 3.5 플래시로 짧은 음성(호출 이름·명령)을 알아듣는다.
 * - 답은 정해진 명령 중 하나 또는 "none"만 (엉뚱한 실행 방지)
 * - 인터넷 끊김·횟수 초과·3초 넘으면 null → 휴대폰 엔진 결과로 대신 처리
 */
object Gemini {
    /** 무료 하루 약 500회 (3.5 플래시는 약 20회라 부족) — 카메라이어폰 앱과 같은 모델 */
    const val MODEL = "gemini-3.5-flash-lite"
    /** 이 모델이 생각 수준 설정을 거부하면(400) 기억해 두고 빼고 보낸다 */
    @Volatile private var noThinking = false
    /** 답을 기다리는 최대 시간 (정확도 우선: 6초, 생각 '낮음') */
    private const val TIMEOUT_MS = 6000L
    /** 마지막으로 답이 오기까지 걸린 시간(ms) — 기록에 표시 */
    @Volatile var lastMs = 0L
    val CMDS = listOf("call", "callSpk", "nav")   // 녹음·끊어·스피커 명령은 뺐다 (2026-12-21)

    /** heard: 제미나이가 들은 말, name: 맨 앞에 호출 이름을 불렀는지, cmd: 명령(없으면 null) */
    data class Res(val heard: String, val name: Boolean, val cmd: String?, val dest: String = "", val destZh: String = "")

    /** 내비 대화 대답. kind: dest(목적지) / yes / no / cancel / none */
    data class NavRes(val heard: String, val kind: String, val dest: String, val destZh: String)

    /** 마지막 실패 이유 (설정 화면·기록에 표시) */
    @Volatile var lastError = ""

    private val pool = Executors.newSingleThreadExecutor()

    /** wake=true: '이름 + (명령)'을 판단, false: 띵동 뒤 명령만 판단. 실패하면 null */
    fun ask(p: Prefs, seg: FloatArray, wake: Boolean): Res? {
        val key = p.geminiKey.trim()
        if (key.isEmpty()) { lastError = "키 없음"; return null }
        return timed { call(p, key, seg, wake) }
    }

    private fun <T> timed(work: () -> T?): T? {
        val t0 = System.currentTimeMillis()
        val f = pool.submit<T?> { work() }
        return try {
            f.get(TIMEOUT_MS, TimeUnit.MILLISECONDS).also { lastMs = System.currentTimeMillis() - t0 }
        } catch (e: java.util.concurrent.TimeoutException) {
            f.cancel(true); lastError = "6초 넘게 답이 없음"; null
        } catch (e: Exception) {
            lastError = "연결 실패"; null
        }
    }

    private const val DEST_RULE = "dest: 목적지 장소 이름만 한국어 정식 이름으로 (조사·'가자'·'안내해' 같은 말은 빼기, 지점명·동네 이름은 유지). 없으면 빈 글자\n" +
        "- destZh: 그 장소가 중국에 있으면 중국 지도에서 찾을 수 있는 중국어 간체 정식 이름(도시 이름 포함), 아니거나 모르면 빈 글자"

    /** 내비 대화: confirm=null 이면 목적지를, 아니면 '(confirm) 맞나요?'에 대한 대답을 알아듣는다 */
    fun askNav(p: Prefs, seg: FloatArray, confirm: String?): NavRes? {
        val key = p.geminiKey.trim()
        if (key.isEmpty()) { lastError = "키 없음"; return null }
        val text = if (confirm == null) """
            한국어 사용자가 "어디로 갈까요?"라는 내비게이션 질문에 대답한 음성입니다.
            - heard: 들린 말을 한글로 그대로
            - kind: 목적지를 말했으면 "dest", 그만두겠다는 말이면 "cancel", 그 밖이나 잡음이면 "none"
            - $DEST_RULE
            들리지 않은 장소를 지어내지 마세요.
        """.trimIndent() else """
            한국어 사용자가 "$confirm, 맞나요?"라는 내비게이션 질문에 대답한 음성입니다.
            - heard: 들린 말을 한글로 그대로
            - kind: 맞다는 뜻이면 "yes", 아니라는 뜻이면 "no", 아니라면서 다른 목적지를 말했으면 "dest", 그만두겠다는 말이면 "cancel", 그 밖이나 잡음이면 "none"
            - $DEST_RULE
            확실하지 않으면 "none"으로 답하세요.
        """.trimIndent()
        val str = JSONObject().put("type", "STRING")
        val schema = JSONObject().put("type", "OBJECT").put("properties", JSONObject()
                .put("heard", str).put("dest", str).put("destZh", str)
                .put("kind", JSONObject().put("type", "STRING").put("enum", JSONArray(listOf("dest", "yes", "no", "cancel", "none")))))
            .put("required", JSONArray(listOf("heard", "kind", "dest", "destZh")))
        return timed {
            json(p, request(p, key, seg, text, schema))?.let {
                NavRes(it.optString("heard").trim(), it.optString("kind", "none"), it.optString("dest").trim(), it.optString("destZh").trim())
            }
        }
    }

    private fun prompt(p: Prefs, wake: Boolean): String {
        val cmds = """
            - call: "${p.callWord}" (전화해, 전화해줘, 전화줘, 전화 걸어)
            - callSpk: "스피커로 ${p.callWord}" (스피커로 전화해, 스피커폰으로 전화해, 스피커 켜고 전화해). "스피커"라는 말이 실제로 들렸을 때만. 안 들렸으면 call
            - nav: "내비" (내비, 네비 켜, 길 안내, "인천공항 안내해", "서울역으로 가자"처럼 길 안내를 시키는 말)
            - $DEST_RULE
        """.trimIndent()
        return if (wake) """
            짧은 한국어 음성입니다. 휴대폰 음성 비서를 부르는 소리인지 판단하세요.
            호출 이름: "${p.name}" (발음이 조금 달라도 같은 이름이면 인정. 예: ${p.name.dropLast(1)}아, ${p.name.dropLast(1)}야)
            - heard: 들린 말을 한글로 그대로
            - "하이 빅스비"는 다른 비서를 부르는 말입니다. 그렇게 들리면 heard에 "하이 빅스비"라고 적고 name=false
            - name: 말 맨 앞에서 호출 이름을 불렀으면 true. 이름이 없거나, 대화·방송 속에 섞여 나온 이름이면 false
            - cmd: 이름 바로 뒤에 아래 명령이 있으면 그 값, 없으면 "none"
            $cmds
            확실하지 않으면 name=false, cmd="none"으로 답하세요.
        """.trimIndent() else """
            짧은 한국어 음성 명령입니다. 휴대폰 음성 비서에게 한 명령을 고르세요.
            - heard: 들린 말을 한글로 그대로. 00:00 같은 시간 표시는 적지 마세요
            - name: 호출 이름 "${p.name}"이(가) 들어 있으면 true
            - cmd: 아래 명령 중 하나, 해당 없으면 "none"
            $cmds
            확실하지 않으면 cmd="none"으로 답하세요.
        """.trimIndent()
    }

    private fun call(p: Prefs, key: String, seg: FloatArray, wake: Boolean): Res? {
        val schema = JSONObject().put("type", "OBJECT")
            .put("properties", JSONObject()
                .put("heard", JSONObject().put("type", "STRING"))
                .put("name", JSONObject().put("type", "BOOLEAN"))
                .put("cmd", JSONObject().put("type", "STRING").put("enum", JSONArray(CMDS + "none")))
                .put("dest", JSONObject().put("type", "STRING"))
                .put("destZh", JSONObject().put("type", "STRING")))
            .put("required", JSONArray(listOf("heard", "name", "cmd", "dest", "destZh")))
        val o = json(p, request(p, key, seg, prompt(p, wake), schema)) ?: return null
        val cmd = o.optString("cmd").takeIf { it in CMDS }
        return Res(o.optString("heard").trim(), o.optBoolean("name", false), cmd,
            if (cmd == "nav") o.optString("dest").trim() else "", if (cmd == "nav") o.optString("destZh").trim() else "")
    }

    /** 음성 + 지시문을 보내고 답 글을 받는다 */
    private fun request(p: Prefs, key: String, seg: FloatArray, text: String, schema: JSONObject): String? {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray()
                .put(JSONObject().put("text", text))
                .put(JSONObject().put("inline_data", JSONObject()
                    .put("mime_type", "audio/wav")
                    .put("data", Base64.encodeToString(wav(seg), Base64.NO_WRAP)))))))
        val gc = JSONObject()
            .put("temperature", 0)
            .put("maxOutputTokens", 1024)   // 생각에 쓰는 글자도 여기에 포함되므로 넉넉히
            .put("responseMimeType", "application/json")
            .put("responseSchema", schema)
        if (!noThinking) gc.put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
        body.put("generationConfig", gc)
        var first = post(p, key, body)
        // 구글 쪽이 잠깐 붐빌 때(500번대)는 한 번만 바로 다시 보낸다
        if (first == null && lastError.startsWith("오류 5")) { Thread.sleep(250); first = post(p, key, body) }
        if (first == "RETRY_NO_THINKING") { gc.remove("thinkingConfig"); return post(p, key, body) }
        return first
    }

    /** 보내고 받기. 성공하면 응답 글, 실패하면 null (생각 설정 거부면 "RETRY_NO_THINKING") */
    private fun post(p: Prefs, key: String, body: JSONObject): String? {
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
            .openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 3000; c.readTimeout = 6000; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("x-goog-api-key", key)
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            if (code !in 200..299) {
                val txt = c.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code == 400 && !noThinking && txt.contains("thinking", true)) { noThinking = true; return "RETRY_NO_THINKING" }
                lastError = when {
                    code == 429 -> "하루 무료 횟수 초과"
                    code == 400 && txt.contains("API key", true) -> "키가 맞지 않음"
                    code == 401 || code == 403 -> "키가 맞지 않음"
                    else -> "오류 $code"
                }
                return null
            }
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            lastError = "연결 실패"
            return null
        } finally {
            c.disconnect()
        }
    }

    private fun json(p: Prefs, txt: String?): JSONObject? {
        if (txt == null || txt == "RETRY_NO_THINKING") return null
        try {
            val out = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            val sb = StringBuilder()
            for (i in 0 until out.length()) sb.append(out.getJSONObject(i).optString("text"))
            val o = JSONObject(sb.toString().trim().removePrefix("```json").removeSuffix("```").trim())
            p.countGemini()
            lastError = ""
            return o
        } catch (e: Exception) {
            lastError = "응답을 읽지 못함"
            return null
        }
    }

    /** 16kHz 모노 16비트 WAV로. 카메라이어폰 앱처럼 작은 소리는 최대 6배까지 키워서 보낸다 */
    private fun wav(x: FloatArray): ByteArray {
        var peak = 0f
        for (v in x) peak = maxOf(peak, kotlin.math.abs(v))
        val gain = if (peak > 1e-4f) minOf(6f, 0.9f / peak) else 1f
        val n = x.size; val data = n * 2
        val o = ByteArrayOutputStream(44 + data)
        fun i32(v: Int) { o.write(v and 255); o.write(v shr 8 and 255); o.write(v shr 16 and 255); o.write(v shr 24 and 255) }
        fun i16(v: Int) { o.write(v and 255); o.write(v shr 8 and 255) }
        o.write("RIFF".toByteArray()); i32(36 + data); o.write("WAVE".toByteArray())
        o.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(16000); i32(32000); i16(2); i16(16)
        o.write("data".toByteArray()); i32(data)
        for (v in x) i16(((v * gain).coerceIn(-1f, 1f) * 32767).toInt())
        return o.toByteArray()
    }

    /** 설정 화면 '시험' 버튼: 키가 맞는지 짧은 글로 확인 */
    fun testKey(key: String): String {
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
            .openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"; c.connectTimeout = 5000; c.readTimeout = 10000; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("x-goog-api-key", key.trim())
            val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", "'확인'이라고만 답하세요.")))))
                .put("generationConfig", JSONObject().put("maxOutputTokens", 200))
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            when (val code = c.responseCode) {
                in 200..299 -> "ok"
                429 -> "하루 무료 횟수를 넘었어요"
                400, 401, 403 -> "키가 맞지 않아요"
                404 -> "모델($MODEL)을 찾지 못했어요"
                else -> "오류 $code"
            }
        } catch (e: Exception) {
            "인터넷 연결을 확인해 주세요"
        } finally { c.disconnect() }
    }
}
