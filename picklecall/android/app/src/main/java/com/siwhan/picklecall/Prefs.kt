package com.siwhan.picklecall

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** 앱 설정과 기록. 모든 데이터는 이 휴대폰 안에만 저장된다. */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("picklecall", Context.MODE_PRIVATE)
    /** 키 전용 (백업에서 빠짐: res/xml/backup_rules.xml) */
    private val secret: SharedPreferences = ctx.getSharedPreferences("picklecall_secret", Context.MODE_PRIVATE)

    companion object {
        /** 지금 쓰는 값. 여기 없는 옛 값(등록한 목소리, 호출 이름 등)은 처음 한 번 지운다 (2026-12-25 가볍게 만들기) */
        private val KEEP = setOf("slim1", "navApp", "navConfirm", "navAutoTap", "gemDay", "gemCount", "targetPkg", "targetLabel", "tapTexts",
            "beep", "beepVol", "beepBoost", "tapId", "tapDesc", "tapFx", "tapFy", "log")
    }
    init {
        if (!sp.getBoolean("slim1", false)) {
            val e = sp.edit()
            sp.all.keys.filter { it !in KEEP }.forEach { e.remove(it) }
            e.putBoolean("slim1", true).apply()
        }
    }

    // ---------- 키 (백업 제외) ----------
    var geminiKey: String
        get() = secret.getString("geminiKey", "") ?: ""
        set(v) = secret.edit().putString("geminiKey", v.trim()).apply()
    /** 카카오내비를 여는 네이티브 앱 키 / 한국 장소 검색용 REST 키 / 고덕지도 장소 검색 키 */
    var kakaoNative: String
        get() = secret.getString("kakaoNative", "") ?: ""
        set(v) = secret.edit().putString("kakaoNative", v.trim()).apply()
    var kakaoRest: String
        get() = secret.getString("kakaoRest", "") ?: ""
        set(v) = secret.edit().putString("kakaoRest", v.trim()).apply()
    var amapKey: String
        get() = secret.getString("amapKey", "") ?: ""
        set(v) = secret.edit().putString("amapKey", v.trim()).apply()
    /** 지금 열 목적지. 동선 정보라 백업되지 않는 곳에 마지막 1개만 둔다 */
    var navPlace: String
        get() = secret.getString("navPlace", "") ?: ""
        set(v) = secret.edit().putString("navPlace", v).apply()

    // ---------- 내비 ----------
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
    private fun today() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.KOREA).format(java.util.Date())
    /** 오늘 제미나이 사용 횟수 */
    val geminiToday: Int get() = if (sp.getString("gemDay", "") == today()) sp.getInt("gemCount", 0) else 0
    fun countGemini() { sp.edit().putString("gemDay", today()).putInt("gemCount", geminiToday + 1).apply() }

    // ---------- 피클 ----------
    var targetPkg: String
        get() = sp.getString("targetPkg", "") ?: ""
        set(v) = sp.edit().putString("targetPkg", v).apply()
    var targetLabel: String
        get() = sp.getString("targetLabel", "") ?: ""
        set(v) = sp.edit().putString("targetLabel", v).apply()
    /** 통화할 때 차례로 누를 버튼 글자 (쉼표로 구분) */
    val tapTexts: String get() = sp.getString("tapTexts", "통화하기") ?: "통화하기"

    // ---------- 신호음 ----------
    var beep: Boolean
        get() = sp.getBoolean("beep", true)
        set(v) = sp.edit().putBoolean("beep", v).apply()
    /** 크기 10~100(%) */
    var beepVol: Int
        get() = sp.getInt("beepVol", 100)
        set(v) = sp.edit().putInt("beepVol", v.coerceIn(10, 100)).apply()
    /** 증폭 0~15(dB). 미디어 음량 위에 더 키운다. 전에 정한 값을 그대로 쓴다 */
    val beepBoost: Int get() = sp.getInt("beepBoost", 9)

    // ---------- 직접 알려 준 통화 버튼 ----------
    data class Btn(val id: String, val desc: String, val fx: Float, val fy: Float) {
        val learned get() = id.isNotEmpty() || desc.isNotEmpty() || fx >= 0f
    }
    var btn: Btn
        get() = Btn(sp.getString("tapId", "") ?: "", sp.getString("tapDesc", "") ?: "", sp.getFloat("tapFx", -1f), sp.getFloat("tapFy", -1f))
        set(b) = sp.edit().putString("tapId", b.id).putString("tapDesc", b.desc).putFloat("tapFx", b.fx).putFloat("tapFy", b.fy).apply()

    // ---------- 기록 ----------
    fun log(kind: String, text: String, @Suppress("UNUSED_PARAMETER") score: Float?, ok: Boolean) {
        val arr = JSONArray(sp.getString("log", "[]"))
        val out = JSONArray().put(JSONObject().put("t", System.currentTimeMillis()).put("k", kind).put("x", text).put("ok", ok))
        for (i in 0 until minOf(arr.length(), 199)) out.put(arr.get(i))   // 개발자 화면에서 200개까지 봄
        sp.edit().putString("log", out.toString()).apply()
    }
    fun logJson(): JSONArray = JSONArray(sp.getString("log", "[]"))
    fun clearLog() = sp.edit().putString("log", "[]").apply()
}
