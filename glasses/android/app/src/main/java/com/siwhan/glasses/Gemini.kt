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

    const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"

    const val SYSTEM = "너는 스마트 안경에 들어 있는 음성 비서야. 사용자의 음성 질문에 한국어로 답해. " +
            "답은 귀로 듣기 좋게 1~3문장, 마크다운·별표·목록·이모지 없이 말하듯이 써. " +
            "사진이 함께 오면 그건 사용자가 지금 안경으로 보고 있는 장면이야. 질문과 관련 있을 때만 사진을 참고해."

    class Answer(val text: String, val ms: Long)

    fun ask(key: String, model: String, question: String?, wav: File?, jpg: File?): Answer {
        val parts = JSONArray()
        if (wav != null) parts.put(inline("audio/wav", wav.readBytes()))
        if (jpg != null) parts.put(inline("image/jpeg", jpg.readBytes()))
        parts.put(JSONObject().put("text", question ?: "음성 질문에 답해 줘."))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        val t0 = System.currentTimeMillis()
        val res = post("$BASE/models/$model:generateContent", key, body.toString())
        val json = JSONObject(res)
        val sb = StringBuilder()
        val cands = json.optJSONArray("candidates")
        if (cands != null && cands.length() > 0) {
            val ps = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
            if (ps != null) for (i in 0 until ps.length()) sb.append(ps.getJSONObject(i).optString("text"))
        }
        if (sb.isEmpty()) throw RuntimeException("답변이 비어 있어요: " + res.take(300))
        return Answer(sb.toString().trim(), System.currentTimeMillis() - t0)
    }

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

    private fun post(url: String, key: String, body: String): String = http(url, key, body)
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
