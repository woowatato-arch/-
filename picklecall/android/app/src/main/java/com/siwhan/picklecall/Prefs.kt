package com.siwhan.picklecall

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** 앱 설정과 기록. 모든 데이터는 이 휴대폰 안에만 저장된다. */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("picklecall", Context.MODE_PRIVATE)
    /** 제미나이 키 전용 (백업에서 빠짐: res/xml/backup_rules.xml) */
    private val secret: SharedPreferences = ctx.getSharedPreferences("picklecall_secret", Context.MODE_PRIVATE)

    var geminiKey: String
        get() = secret.getString("geminiKey", "") ?: ""
        set(v) = secret.edit().putString("geminiKey", v.trim()).apply()
    // ---------- 내비 ----------
    /** 카카오내비를 여는 네이티브 앱 키 / 한국 장소 검색용 REST 키 / 고덕지도 장소 검색 키 (모두 백업 제외) */
    var kakaoNative: String
        get() = secret.getString("kakaoNative", "") ?: ""
        set(v) = secret.edit().putString("kakaoNative", v.trim()).apply()
    var kakaoRest: String
        get() = secret.getString("kakaoRest", "") ?: ""
        set(v) = secret.edit().putString("kakaoRest", v.trim()).apply()
    var amapKey: String
        get() = secret.getString("amapKey", "") ?: ""
        set(v) = secret.edit().putString("amapKey", v.trim()).apply()
    /** 고른 내비 (빈 값이면 자동) */
    var navApp: String
        get() = sp.getString("navApp", "") ?: ""
        set(v) = sp.edit().putString("navApp", v).apply()
    /** 출발 전에 '맞나요?' 물어보기 */
    var navConfirm: Boolean
        get() = sp.getBoolean("navConfirm", true)
        set(v) = sp.edit().putBoolean("navConfirm", v).apply()
    /** 내비 화면의 '안내 시작' 버튼 자동 누르기 */
    var navAutoTap: Boolean
        get() = sp.getBoolean("navAutoTap", true)
        set(v) = sp.edit().putBoolean("navAutoTap", v).apply()
    /** 지금 열 목적지. 동선 정보라 백업되지 않는 곳에 마지막 1개만 둔다 */
    var navPlace: String
        get() = secret.getString("navPlace", "") ?: ""
        set(v) = secret.edit().putString("navPlace", v).apply()

    /** 제미나이로 호출·명령 알아듣기 켜기 */
    var geminiOn: Boolean
        get() = sp.getBoolean("geminiOn", true)
        set(v) = sp.edit().putBoolean("geminiOn", v).apply()
    val geminiReady get() = geminiOn && geminiKey.isNotBlank()
    private fun today() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.KOREA).format(java.util.Date())
    /** 오늘 제미나이 사용 횟수 */
    val geminiToday: Int get() = if (sp.getString("gemDay", "") == today()) sp.getInt("gemCount", 0) else 0
    fun countGemini() { sp.edit().putString("gemDay", today()).putInt("gemCount", geminiToday + 1).apply() }

    init {
        // 2026-12-22: 호출 이름 '짱구야' → '하이피클', 명령 '연락해' → '전화해' (한 번만)
        if (!sp.getBoolean("mig20261222", false)) {
            val e = sp.edit().putBoolean("mig20261222", true)
            val n = sp.getString("name", null)
            if (n == null || n == "짱구야") e.putString("name", "하이피클").remove("nameVariants2")
            val c = sp.getString("callWord2", null)
            if (c == null || c == "연락줘" || c == "연락해") e.putString("callWord2", "전화해").remove("callVariants2")
            e.apply()
        }
    }

    var name: String
        get() = sp.getString("name", "하이피클") ?: "하이피클"
        set(v) = sp.edit().putString("name", v).apply()
    /** 등록할 때 인식기가 들은 '이름'의 다른 표기들 (예: 피클 → 피 클, 비클) */
    var nameVariants: List<String>
        get() = Match.cleanVars(strList("nameVariants2"), name)   // 예전에 잘못 저장된 것도 여기서 걸러진다
        set(v) = putList("nameVariants2", Match.cleanVars(v, name))
    /** 통화 명령어. 예전 '연락줘'·'연락해'는 '전화해'로 바꿔 준다 (2026-12-22) */
    var callWord: String
        get() = (sp.getString("callWord2", "전화해") ?: "전화해").let { if (it == "연락줘" || it == "연락해") "전화해" else it }
        set(v) = sp.edit().putString("callWord2", v).apply()
    var callVariants: List<String>
        get() = Match.cleanVars(strList("callVariants2"), callWord)
        set(v) = putList("callVariants2", Match.cleanVars(v, callWord))
    var targetPkg: String
        get() = sp.getString("targetPkg", "") ?: ""
        set(v) = sp.edit().putString("targetPkg", v).apply()
    var targetLabel: String
        get() = sp.getString("targetLabel", "") ?: ""
        set(v) = sp.edit().putString("targetLabel", v).apply()
    /** '전화줘' 때 차례로 누를 버튼 글자 (쉼표로 구분) */
    var tapTexts: String
        get() = sp.getString("tapTexts", "통화하기") ?: "통화하기"
        set(v) = sp.edit().putString("tapTexts", v).apply()
    /** 목소리 일치 기준 0.0(끔) ~ 0.9(엄격) */
    var threshold: Float
        get() = sp.getFloat("threshold2", 0.4f)
        set(v) = sp.edit().putFloat("threshold2", v).apply()
    var beep: Boolean
        get() = sp.getBoolean("beep", true)
        set(v) = sp.edit().putBoolean("beep", v).apply()
    /** 이름을 부른 뒤 명령을 기다리는 시간(초) 1~20 */
    var cmdWaitSec: Int
        get() = sp.getInt("cmdWaitSec", 5)
        set(v) = sp.edit().putInt("cmdWaitSec", v.coerceIn(1, 20)).apply()
    /** 호출음 크기 10~100(%) */
    var beepVol: Int
        get() = sp.getInt("beepVol", 100)
        set(v) = sp.edit().putInt("beepVol", v.coerceIn(10, 100)).apply()
    /** 호출음 증폭 0~15(dB). 미디어 음량 위에 더 키운다 */
    var beepBoost: Int
        get() = sp.getInt("beepBoost", 9)
        set(v) = sp.edit().putInt("beepBoost", v.coerceIn(0, 15)).apply()
    /** 통화 중에도 '이름 + 끊어'를 듣고, 화면에 📵 끊기 버튼을 띄운다 */
    /** 신뢰 기기(시계)로 잠금 해제가 유지되고 있는지, 언제부터인지, 지난번에 얼마나 유지됐는지(ms) */
    var keepOn: Boolean
        get() = sp.getBoolean("keepOn", false)
        set(v) = sp.edit().putBoolean("keepOn", v).apply()
    var keepFrom: Long
        get() = sp.getLong("keepFrom", 0L)
        set(v) = sp.edit().putLong("keepFrom", v).apply()
    var keepLast: Long
        get() = sp.getLong("keepLast", 0L)
        set(v) = sp.edit().putLong("keepLast", v).apply()
    /** 유지가 끝나면 알림으로 알려 주기 */
    var keepNotify: Boolean
        get() = sp.getBoolean("keepNotify", true)
        set(v) = sp.edit().putBoolean("keepNotify", v).apply()
    /** 호출음 나오는 곳: "auto"(이어폰 있으면 이어폰) / "phone"(휴대폰 스피커만) / "ear"(이어폰만, 없으면 휴대폰) */
    var beepRoute: String
        get() = sp.getString("beepRoute", "auto") ?: "auto"
        set(v) = sp.edit().putString("beepRoute", if (v == "phone" || v == "ear") v else "auto").apply()
    var hangupListen: Boolean
        get() = false   // '끊어' 기능 취소 (2026-12-21): 통화 중엔 예전처럼 마이크를 내려놓는다
        set(v) = sp.edit().putBoolean("hangupListen", v).apply()
    var saver: Boolean
        get() = sp.getBoolean("saver", true)
        set(v) = sp.edit().putBoolean("saver", v).apply()
    /** 소음 제거 강하게 (통화용 마이크 처리 사용) */
    /** 조용할 때 마이크 소리를 0으로 보내는 휴대폰인지 (ZeroWatch가 확인) */
    var quietZero: Boolean
        get() = sp.getBoolean("quietZero", false)
        set(v) = sp.edit().putBoolean("quietZero", v).apply()
    var noiseStrong: Boolean
        get() = sp.getBoolean("noiseStrong", false)
        set(v) = sp.edit().putBoolean("noiseStrong", v).apply()
    /** 가까운 목소리만: 주변 소음보다 이만큼(dB) 커야 반응. 0 = 끔 */
    var nearDb: Float
        get() = sp.getFloat("nearDb2", 5f)
        set(v) = sp.edit().putFloat("nearDb2", v).apply()
    /** 문장 맨 앞에서 짧게 부를 때만 반응 (TV·대화 속 '피클'은 무시) */
    var startOnly: Boolean
        get() = sp.getBoolean("startOnly", true)
        set(v) = sp.edit().putBoolean("startOnly", v).apply()
    /** 확실히 내 목소리로 호출됐을 때 그 목소리를 더 배워 둔다 */
    var learn: Boolean
        get() = sp.getBoolean("learn", true)
        set(v) = sp.edit().putBoolean("learn", v).apply()
    // 사용자가 직접 알려 준 '통화' 버튼 (글자 없는 아이콘 버튼용)
    var tapId: String
        get() = sp.getString("tapId", "") ?: ""
        set(v) = sp.edit().putString("tapId", v).apply()
    var tapDesc: String
        get() = sp.getString("tapDesc", "") ?: ""
        set(v) = sp.edit().putString("tapDesc", v).apply()
    var tapFx: Float
        get() = sp.getFloat("tapFx", -1f)
        set(v) = sp.edit().putFloat("tapFx", v).apply()
    var tapFy: Float
        get() = sp.getFloat("tapFy", -1f)
        set(v) = sp.edit().putFloat("tapFy", v).apply()
    val tapLearned: Boolean get() = tapId.isNotEmpty() || tapDesc.isNotEmpty() || tapFx >= 0f
    fun clearTap() { tapId = ""; tapDesc = ""; tapFx = -1f; tapFy = -1f }

    /** 직접 알려 준 버튼: which = "call"(통화) / "mic"(🎤 녹음) / "end"(📵 끊기) */
    data class Btn(val id: String, val desc: String, val fx: Float, val fy: Float) {
        val learned get() = id.isNotEmpty() || desc.isNotEmpty() || fx >= 0f
    }
    fun btn(which: String): Btn =
        if (which == "mic" || which == "end" || which == "spk") Btn(sp.getString("${which}Id", "") ?: "", sp.getString("${which}Desc", "") ?: "",
            sp.getFloat("${which}Fx", -1f), sp.getFloat("${which}Fy", -1f))
        else Btn(tapId, tapDesc, tapFx, tapFy)
    fun setBtn(which: String, b: Btn) {
        if (which == "mic" || which == "end" || which == "spk") sp.edit().putString("${which}Id", b.id).putString("${which}Desc", b.desc)
            .putFloat("${which}Fx", b.fx).putFloat("${which}Fy", b.fy).apply()
        else { tapId = b.id; tapDesc = b.desc; tapFx = b.fx; tapFy = b.fy }
    }
    /** 이름 시험 결과: 이름 → "성공/횟수" */
    fun trials(): JSONObject = JSONObject(sp.getString("trials", "{}"))
    fun saveTrial(name: String, ok: Int, total: Int) {
        val o = trials().put(name, "$ok/$total")
        sp.edit().putString("trials", o.toString()).apply()
    }
    /** 장소별 인식값: 이름 → {th, near, strong, noise, hits, total, t} */
    fun places(): JSONObject = JSONObject(sp.getString("places", "{}"))
    fun savePlace(name: String, o: JSONObject) =
        sp.edit().putString("places", places().put(name, o).toString()).apply()
    fun removePlace(name: String) {
        val o = places(); o.remove(name); sp.edit().putString("places", o.toString()).apply()
        if (place == name) place = ""
    }
    var place: String
        get() = sp.getString("place", "") ?: ""
        set(v) = sp.edit().putString("place", v).apply()
    /** 저장된 장소 값을 바로 적용 (테스트 없이) */
    fun usePlace(name: String): Boolean {
        val o = places().optJSONObject(name) ?: return false
        threshold = o.optDouble("th", threshold.toDouble()).toFloat()
        nearDb = o.optDouble("near", nearDb.toDouble()).toFloat()
        noiseStrong = o.optBoolean("strong", noiseStrong)
        place = name
        return true
    }
    /** 이 앱이 '녹음 켜'로 🎤를 켰는지 (녹음 상태를 알 수 없을 때 참고) */
    var micState: Boolean
        get() = sp.getBoolean("micState", false)
        set(v) = sp.edit().putBoolean("micState", v).apply()
    var wantRunning: Boolean
        get() = sp.getBoolean("wantRunning", false)
        set(v) = sp.edit().putBoolean("wantRunning", v).apply()

    /** 등록한 내 목소리 벡터들 */
    var voiceVecs: List<FloatArray>
        get() {
            val arr = JSONArray(sp.getString("voiceVecs2", "[]"))
            return (0 until arr.length()).map { i ->
                val a = arr.getJSONArray(i); FloatArray(a.length()) { a.getDouble(it).toFloat() }
            }
        }
        set(v) {
            val arr = JSONArray()
            v.forEach { f -> arr.put(JSONArray().apply { f.forEach { put(it.toDouble()) } }) }
            sp.edit().putString("voiceVecs2", arr.toString()).apply()
        }

    /** 이어폰을 끼면 이어폰 마이크로 듣기 (목소리를 등록한 이어폰만) */
    var earMic: Boolean
        get() = sp.getBoolean("earMic", true)
        set(v) = sp.edit().putBoolean("earMic", v).apply()
    /** 이어폰 이름 → 그 이어폰 마이크로 등록한 내 목소리 */
    // 1.0.116에서 등록한 것은 못 알아들은 소리가 섞여 있어 쓰지 않는다 (이름표를 2로 바꿔 새로 등록받음)
    private fun earAll(): JSONObject = try { JSONObject(sp.getString("earVoices2", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
    val earNames: List<String> get() = strList("earNames2")   // 자주 보므로 이름만 따로 둔다
    fun earVecs(name: String): List<FloatArray> {
        val arr = earAll().optJSONArray(name) ?: return emptyList()
        return (0 until arr.length()).map { i -> val a = arr.getJSONArray(i); FloatArray(a.length()) { a.getDouble(it).toFloat() } }
    }
    /** 빈 목록이면 그 이어폰을 지운다 */
    fun setEarVecs(name: String, v: List<FloatArray>) {
        val o = earAll()
        if (v.isEmpty()) o.remove(name)
        else o.put(name, JSONArray().apply { v.forEach { f -> put(JSONArray().apply { f.forEach { put(it.toDouble()) } }) } })
        sp.edit().putString("earVoices2", o.toString()).apply()
        putList("earNames2", o.keys().asSequence().toList())
    }

    fun log(kind: String, text: String, score: Float?, ok: Boolean) {
        val arr = JSONArray(sp.getString("log", "[]"))
        val o = JSONObject().put("t", System.currentTimeMillis()).put("k", kind)
            .put("x", text).put("ok", ok)
        if (score != null) o.put("s", score.toDouble())
        val out = JSONArray().put(o)
        for (i in 0 until minOf(arr.length(), 199)) out.put(arr.get(i))   // 개발자 화면에서 200개까지 봄
        sp.edit().putString("log", out.toString()).apply()
    }
    fun logJson(): JSONArray = JSONArray(sp.getString("log", "[]"))
    fun clearLog() = sp.edit().putString("log", "[]").apply()

    /** 보관 파일에 넣을 내용 */
    fun export(): JSONObject = JSONObject().put("app", "picklecall").put("v", 1).put("t", System.currentTimeMillis()).put("set", Backup.pack(sp.all))
    /** 보관 파일의 내용을 되돌린다. 모르는 이름이나 종류가 다른 값은 버리고, 읽어 보고 문제가 있으면 원래대로 둔다 */
    fun import(o: JSONObject): Boolean {
        if (o.optString("app") != "picklecall") return false
        val s = o.optJSONObject("set") ?: return false
        try {
            listOf("nameVariants2", "callVariants2", "voiceVecs2", "earNames2").forEach { if (s.has(it)) JSONArray(s.getString(it)) }
            listOf("earVoices2", "places", "trials").forEach { if (s.has(it)) JSONObject(s.getString(it)) }
            if (s.optString("name", "하이피클").isBlank()) return false
            val e = sp.edit()
            Backup.KEYS.forEach { (k, t) ->
                if (!s.has(k)) { e.remove(k); return@forEach }
                when (t) {
                    's' -> e.putString(k, s.getString(k)); 'b' -> e.putBoolean(k, s.getBoolean(k))
                    'i' -> e.putInt(k, s.getInt(k)); else -> e.putFloat(k, s.getDouble(k).toFloat())
                }
            }
            return e.commit()
        } catch (_: Exception) { return false }
    }

    private fun strList(k: String): List<String> {
        val a = JSONArray(sp.getString(k, "[]"))
        return (0 until a.length()).map { a.getString(it) }
    }
    private fun putList(k: String, v: List<String>) =
        sp.edit().putString(k, JSONArray().apply { v.forEach { put(it) } }.toString()).apply()
}
