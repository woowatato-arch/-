package com.siwhan.earphone

import android.content.Context
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 메인서버(woowatato-main) earphone 파티션.
 *  - 저장소 버킷 'earphone' : {사용자ID}/{날짜}/{파일}
 *  - 표 earphone.media : 올린 파일 목록
 * 공개 키(publishable)만 넣는다. 로그인은 사용자가 직접 이메일·비밀번호로 한다.
 */
class Cloud(ctx: Context) {
    companion object {
        const val URL_BASE = "https://mzhratkvmopaeoimprcv.supabase.co"
        const val KEY = "sb_publishable_MS8dwSo_Q8lD81CrCwGs2w_-PoDEO3D"
        const val BUCKET = "earphone"
        const val MAX_BYTES = 50L * 1024 * 1024
    }

    private val p = ctx.getSharedPreferences("cloud", Context.MODE_PRIVATE)
    val email: String? get() = p.getString("email", null)
    val loggedIn get() = p.getString("refresh", null) != null
    private val uid get() = p.getString("uid", "")!!

    private fun save(o: JSONObject) {
        p.edit().putString("access", o.getString("access_token")).putString("refresh", o.getString("refresh_token"))
            .putLong("exp", System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000 - 60_000)
            .putString("uid", o.getJSONObject("user").getString("id"))
            .putString("email", o.getJSONObject("user").optString("email")).apply()
    }

    fun login(email: String, pw: String) {
        val r = call("POST", "/auth/v1/token?grant_type=password", JSONObject().put("email", email).put("password", pw).toString().toByteArray(), "application/json", auth = false)
        save(JSONObject(r))
    }

    fun signup(email: String, pw: String): String {
        val r = JSONObject(call("POST", "/auth/v1/signup", JSONObject().put("email", email).put("password", pw).toString().toByteArray(), "application/json", auth = false))
        return if (r.has("access_token")) { save(r); "가입 및 로그인 완료" } else "가입 요청 완료 — 메일함에서 확인 링크를 누른 뒤 로그인하세요"
    }

    fun logout() { p.edit().clear().apply() }

    private fun token(): String {
        if (System.currentTimeMillis() > p.getLong("exp", 0)) {
            val r = call("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", p.getString("refresh", "")).toString().toByteArray(), "application/json", auth = false)
            save(JSONObject(r))
        }
        return p.getString("access", "")!!
    }

    /** 파일 한 개 올리기 → 표에 기록. 반환: 서버 경로 */
    fun upload(name: String, mime: String, size: Long, input: () -> InputStream, kind: String, source: String, takenAt: Long?): String {
        if (size > MAX_BYTES) throw RuntimeException("50MB를 넘어서 올릴 수 없어요 (${size / 1024 / 1024}MB)")
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.KOREA).format(java.util.Date(takenAt ?: System.currentTimeMillis()))
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val path = "$uid/$day/$safe"
        val enc = path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8") }
        val bytes = input().use { it.readBytes() }
        call("POST", "/storage/v1/object/$BUCKET/$enc", bytes, mime, extra = mapOf("x-upsert" to "true"))
        val row = JSONObject().put("kind", kind).put("name", name).put("path", path).put("mime", mime).put("size", bytes.size.toLong()).put("source", source)
        if (takenAt != null) row.put("taken_at", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US).format(java.util.Date(takenAt)))
        call("POST", "/rest/v1/media", row.toString().toByteArray(), "application/json",
            extra = mapOf("Content-Profile" to "earphone", "Prefer" to "return=minimal"))
        return path
    }

    fun countOnServer(): Int {
        val r = call("GET", "/rest/v1/media?select=id", null, null, extra = mapOf("Accept-Profile" to "earphone", "Prefer" to "count=exact", "Range" to "0-0"))
        return try { org.json.JSONArray(r).length().let { lastCount ?: it } } catch (_: Exception) { 0 }
    }
    private var lastCount: Int? = null

    private fun call(method: String, path: String, body: ByteArray?, type: String?, auth: Boolean = true, extra: Map<String, String> = emptyMap()): String {
        val c = URL(URL_BASE + path).openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = 120000
        c.setRequestProperty("apikey", KEY)
        if (auth) c.setRequestProperty("Authorization", "Bearer " + token())
        extra.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.doOutput = true; c.setRequestProperty("Content-Type", type ?: "application/octet-stream")
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
        }
        val code = c.responseCode
        c.getHeaderField("Content-Range")?.substringAfter('/')?.toIntOrNull()?.let { lastCount = it }
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        c.disconnect()
        if (code !in 200..299) {
            val m = try { JSONObject(text).let { it.optString("msg").ifEmpty { it.optString("message").ifEmpty { it.optString("error_description").ifEmpty { text } } } } } catch (_: Exception) { text }
            throw RuntimeException("서버 오류 $code: ${m.take(200)}")
        }
        return text
    }
}
