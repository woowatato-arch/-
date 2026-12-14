package com.worktime.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.YearMonth

/**
 * Supabase 계정 저장소.
 * 웹앱과 같은 문서(docs 표)를 씁니다:
 *  m2026-12 = {days: {"07": 기록}}, settings = 급여 설정, pay-2026-12 = 달별 급여 입력, leave = 연차
 */
object CloudConfig {
    const val URL_BASE = "https://mzhratkvmopaeoimprcv.supabase.co"
    const val KEY = "sb_publishable_MS8dwSo_Q8lD81CrCwGs2w_-PoDEO3D"
    /** 메인서버 안의 근무기록 파티션 */
    const val SCHEMA = "worktime"
}

/** auth = 로그인이 풀림(다시 로그인 필요) */
class CloudException(message: String, val auth: Boolean = false) : Exception(message)

sealed class SignUpResult {
    object LoggedIn : SignUpResult()
    object NeedConfirm : SignUpResult()
    /** 이미 가입된 이메일 (서버는 메일을 다시 보내지 않음) */
    object AlreadyExists : SignUpResult()
    data class Error(val message: String) : SignUpResult()
}

class CloudSync(context: Context) {
    private val p = context.getSharedPreferences("cloud", Context.MODE_PRIVATE)

    val email: String? get() = p.getString("email", null)
    val loggedIn: Boolean get() = p.getString("refresh", null) != null
    private val userId: String? get() = p.getString("uid", null)

    /** 로그인 후 폰에만 있던 기록을 계정으로 옮겼는지 */
    var migrated: Boolean
        get() = p.getBoolean("migrated", false)
        set(v) { p.edit().putBoolean("migrated", v).apply() }

    // ===== 서버로 못 보낸 문서 =====
    fun dirty(): Set<String> = p.getStringSet("dirty", emptySet())?.toSet() ?: emptySet()
    fun markDirty(id: String) { p.edit().putStringSet("dirty", dirty() + id).apply() }
    fun clearDirty(id: String) { p.edit().putStringSet("dirty", dirty() - id).apply() }

    // ===== 로그인 =====
    private fun saveSession(o: JSONObject) {
        val user = o.optJSONObject("user")
        val e = p.edit()
            .putString("access", o.getString("access_token"))
            .putString("refresh", o.getString("refresh_token"))
            .putLong("expires", System.currentTimeMillis() / 1000 + o.optLong("expires_in", 3600))
        if (user != null) {
            e.putString("uid", user.getString("id"))
            e.putString("email", user.optString("email", ""))
        }
        e.apply()
    }

    fun clearSession() {
        p.edit().remove("access").remove("refresh").remove("expires").remove("uid").remove("email")
            .putBoolean("migrated", false).apply()
    }

    /** 성공하면 null, 실패하면 보여줄 말 */
    suspend fun signIn(email: String, password: String): String? = withContext(Dispatchers.IO) {
        try {
            val r = request("POST", "/auth/v1/token?grant_type=password",
                JSONObject().put("email", email).put("password", password).toString(), auth = false)
            if (r.code in 200..299) { saveSession(JSONObject(r.body)); null } else authMessage(r.body)
        } catch (e: IOException) { NET_MSG }
    }

    suspend fun signUp(email: String, password: String): SignUpResult = withContext(Dispatchers.IO) {
        try {
            val r = request("POST", "/auth/v1/signup",
                JSONObject().put("email", email).put("password", password).toString(), auth = false)
            if (r.code !in 200..299) return@withContext SignUpResult.Error(authMessage(r.body))
            val o = JSONObject(r.body)
            if (o.has("access_token")) { saveSession(o); return@withContext SignUpResult.LoggedIn }
            // 이미 가입된 이메일이면 identities가 빈 목록으로 옴
            val ids = (o.optJSONObject("user") ?: o).optJSONArray("identities")
            if (ids != null && ids.length() == 0) SignUpResult.AlreadyExists else SignUpResult.NeedConfirm
        } catch (e: IOException) { SignUpResult.Error(NET_MSG) }
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        runCatching { if (loggedIn) request("POST", "/auth/v1/logout", "{}", auth = true) }
        clearSession()
    }

    /** 1시간마다 바뀌는 접속 토큰. 만료가 가까우면 새로 받음 */
    private fun token(): String {
        val access = p.getString("access", null)
        val refresh = p.getString("refresh", null) ?: throw CloudException("로그인이 필요해요", auth = true)
        if (access != null && p.getLong("expires", 0) - 60 > System.currentTimeMillis() / 1000) return access
        val r = request("POST", "/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", refresh).toString(), auth = false)
        if (r.code in 400..499) {
            clearSession()
            throw CloudException("로그인이 만료됐어요. 다시 로그인해 주세요", auth = true)
        }
        if (r.code !in 200..299) throw IOException("refresh ${r.code}")
        saveSession(JSONObject(r.body))
        return p.getString("access", null)!!
    }

    // ===== 문서 읽기·쓰기 =====
    suspend fun fetchAll(): Map<String, JSONObject> = withContext(Dispatchers.IO) {
        val r = request("GET", "/rest/v1/docs?select=id,data", null, auth = true)
        check(r)
        val arr = JSONArray(r.body)
        (0 until arr.length()).associate { i ->
            val o = arr.getJSONObject(i)
            o.getString("id") to (o.optJSONObject("data") ?: JSONObject())
        }
    }

    suspend fun upsert(id: String, data: JSONObject) = withContext(Dispatchers.IO) {
        val uid = userId ?: throw CloudException("로그인이 필요해요", auth = true)
        val body = JSONArray().put(JSONObject().put("user_id", uid).put("id", id).put("data", data)).toString()
        val r = request("POST", "/rest/v1/docs?on_conflict=user_id,id", body, auth = true,
            extra = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"))
        check(r)
    }

    private fun check(r: Resp) {
        if (r.code == 401) {
            p.edit().remove("access").putLong("expires", 0).apply()
            throw IOException("401")
        }
        if (r.code !in 200..299) throw IOException("HTTP ${r.code}")
    }

    private class Resp(val code: Int, val body: String)

    private fun request(method: String, path: String, body: String?, auth: Boolean, extra: Map<String, String> = emptyMap()): Resp {
        val conn = URL(CloudConfig.URL_BASE + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("apikey", CloudConfig.KEY)
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            if (path.startsWith("/rest/")) {
                conn.setRequestProperty("Accept-Profile", CloudConfig.SCHEMA)
                conn.setRequestProperty("Content-Profile", CloudConfig.SCHEMA)
            }
            if (auth) conn.setRequestProperty("Authorization", "Bearer " + token())
            extra.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            return Resp(code, text)
        } finally {
            conn.disconnect()
        }
    }

    private fun authMessage(body: String): String {
        val o = runCatching { JSONObject(body) }.getOrNull()
        val code = o?.optString("error_code", "") ?: ""
        val msg = (o?.optString("msg", "")?.ifBlank { null } ?: o?.optString("error_description", "") ?: "")
        return when {
            code == "invalid_credentials" || msg.contains("Invalid login", true) -> "이메일 또는 비밀번호가 맞지 않아요"
            code == "email_not_confirmed" || msg.contains("not confirmed", true) -> "가입 확인 메일의 링크를 먼저 눌러 주세요"
            code == "user_already_exists" || msg.contains("already registered", true) -> "이미 가입된 이메일이에요. 로그인을 눌러 주세요"
            code == "weak_password" || msg.contains("Password", true) -> "비밀번호는 6자 이상이어야 해요"
            code.contains("rate_limit") || msg.contains("rate limit", true) -> "잠시 후 다시 시도해 주세요"
            code == "validation_failed" || msg.contains("email", true) -> "이메일 주소를 확인해 주세요"
            else -> "로그인하지 못했어요. 잠시 후 다시 시도해 주세요"
        }
    }

    companion object {
        const val NET_MSG = "인터넷에 연결하지 못했어요"
    }
}

/** 앱 데이터 ↔ 웹앱과 같은 JSON 형식 */
object CloudCodec {
    fun recordJson(r: DayRecord): JSONObject {
        val o = JSONObject()
            .put("b", r.baseWork)
            .put("es", JSONArray(r.extras.filter { !it.custom }.map { it.name }))
            .put("m", r.memo.take(200))
        if (r.customHours > 0) o.put("x", r.customHours)
        r.location?.let {
            o.put("p", it.name)
            if (it == WorkLocation.ETC && r.locationText.isNotBlank()) o.put("pt", r.locationText.take(40))
        }
        r.leave?.let { o.put("l", it.name.lowercase()) }
        return o
    }

    fun recordFrom(date: LocalDate, o: JSONObject): DayRecord {
        val arr = o.optJSONArray("es")
        val extras = if (arr != null) (0 until arr.length()).mapNotNull {
            runCatching { ExtraWork.valueOf(arr.getString(it)) }.getOrNull()
        } else listOfNotNull(o.optString("e", "").takeIf { it.isNotBlank() }?.let { runCatching { ExtraWork.valueOf(it) }.getOrNull() })
        return DayRecord(
            date = date,
            baseWork = o.optBoolean("b", false),
            extras = extras.filter { !it.custom }.distinct().sortedBy { it.ordinal },
            memo = o.optString("m", "").take(200),
            customHours = clampAddHours(o.optDouble("x", 0.0).let { if (it.isNaN()) 0.0 else it }),
            location = o.optString("p", "").takeIf { it.isNotBlank() }?.let { runCatching { WorkLocation.valueOf(it) }.getOrNull() },
            locationText = o.optString("pt", "").take(40),
            leave = o.optString("l", "").takeIf { it.isNotBlank() }?.let { runCatching { Leave.valueOf(it.uppercase()) }.getOrNull() },
        )
    }

    fun monthJson(records: List<DayRecord>): JSONObject {
        val days = JSONObject()
        records.forEach { days.put("%02d".format(it.date.dayOfMonth), recordJson(it)) }
        return JSONObject().put("days", days)
    }

    fun monthFrom(ym: YearMonth, o: JSONObject): List<DayRecord> {
        val days = o.optJSONObject("days") ?: return emptyList()
        return days.keys().asSequence().mapNotNull { d ->
            val day = d.toIntOrNull()?.takeIf { it in 1..ym.lengthOfMonth() } ?: return@mapNotNull null
            val obj = days.optJSONObject(d) ?: return@mapNotNull null
            runCatching { recordFrom(ym.atDay(day), obj) }.getOrNull()
        }.toList()
    }

    fun settingsJson(s: PaySettings): JSONObject {
        val inc = JSONObject()
        s.excluded.forEach { inc.put(it.name, false) }
        return JSONObject()
            .put("base", s.basePay).put("rate", s.rate).put("full", s.fullAttendance)
            .put("otherOn", s.otherOn ?: JSONObject.NULL).put("other", s.otherDefault)
            .put("inc", inc).put("fam", s.family).put("kids", s.kids)
            .put("nontax", s.nonTaxable).put("insBase", s.insuranceBase).put("union", s.unionFee)
    }

    fun settingsFrom(o: JSONObject): PaySettings {
        val inc = o.optJSONObject("inc")
        val excluded = inc?.keys()?.asSequence()?.filter { inc.opt(it) == false }
            ?.mapNotNull { runCatching { ExtraWork.valueOf(it) }.getOrNull() }?.toSet() ?: emptySet()
        fun long(k: String, def: Long) = if (o.has(k) && !o.isNull(k)) o.optDouble(k, def.toDouble()).toLong() else def
        return PaySettings(
            basePay = long("base", 0),
            rate = long("rate", 12003),
            fullAttendance = long("full", 0),
            otherOn = if (o.isNull("otherOn") || !o.has("otherOn")) null else o.optBoolean("otherOn"),
            otherDefault = long("other", 0),
            excluded = excluded,
            family = long("fam", 1).toInt().coerceIn(1, 20),
            kids = long("kids", 0).toInt().coerceIn(0, 10),
            nonTaxable = long("nontax", 0),
            insuranceBase = long("insBase", 0),
            unionFee = long("union", 15000),
        )
    }

    fun payMonthJson(m: PayMonth): JSONObject {
        val o = JSONObject().put("full", m.full)
        m.other?.let { o.put("other", it) }
        m.tax?.let { o.put("tax", it) }
        return o
    }

    fun payMonthFrom(o: JSONObject) = PayMonth(
        full = o.optBoolean("full", true),
        other = if (o.has("other") && !o.isNull("other")) o.optDouble("other", 0.0).toLong() else null,
        tax = if (o.has("tax") && !o.isNull("tax")) o.optDouble("tax", 0.0).toLong() else null,
    )

    fun leaveJson(data: Map<Int, LeaveYear>): JSONObject {
        val y = JSONObject()
        data.forEach { (year, ly) ->
            val plan = JSONObject()
            ly.plan.forEach { (m, v) -> plan.put(m.toString(), v) }
            y.put(year.toString(), JSONObject().put("base", ly.base).put("plan", plan))
        }
        return JSONObject().put("y", y)
    }

    fun leaveFrom(o: JSONObject): Map<Int, LeaveYear> {
        val y = o.optJSONObject("y") ?: return emptyMap()
        return y.keys().asSequence().mapNotNull { key ->
            val year = key.toIntOrNull() ?: return@mapNotNull null
            val v = y.optJSONObject(key) ?: return@mapNotNull null
            val planObj = v.optJSONObject("plan")
            val plan = planObj?.keys()?.asSequence()?.mapNotNull { m ->
                val mm = m.toIntOrNull()?.takeIf { it in 1..12 } ?: return@mapNotNull null
                mm to clampLeave(planObj.optDouble(m, 0.0))
            }?.filter { it.second > 0 }?.toMap() ?: emptyMap()
            year to LeaveYear(clampLeave(v.optDouble("base", 0.0)), plan)
        }.toMap()
    }
}
