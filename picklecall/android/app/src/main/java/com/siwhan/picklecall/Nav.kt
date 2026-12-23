package com.siwhan.picklecall

import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import com.kakao.sdk.common.KakaoSdk
import com.kakao.sdk.navi.NaviClient
import com.kakao.sdk.navi.model.CoordType
import com.kakao.sdk.navi.model.Location
import com.kakao.sdk.navi.model.NaviOption
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** 목적지: name(한국어·화면 표시), q(내비에 넘길 이름), 좌표(없으면 이름만) */
data class Place(val name: String, val q: String, val addr: String = "", val lat: Double? = null, val lng: Double? = null) {
    val hasPos get() = lat != null && lng != null
    fun json(): String = JSONObject().put("name", name).put("q", q).put("addr", addr)
        .apply { if (hasPos) { put("lat", lat); put("lng", lng) } }.toString()
    companion object {
        fun parse(s: String): Place? = try {
            val o = JSONObject(s)
            Place(o.getString("name"), o.getString("q"), o.optString("addr"),
                if (o.has("lat")) o.getDouble("lat") else null, if (o.has("lng")) o.getDouble("lng") else null)
        } catch (_: Exception) { null }
    }
}

/** 고를 수 있는 내비게이션 앱과 여는 방법 */
object Nav {
    /** region: kr(한국) / cn(중국) / ww(해외) */
    data class App(val id: String, val label: String, val pkg: String, val region: String, val note: String)

    val APPS = listOf(
        App("kakaonavi", "카카오내비", "com.locnall.KimGiSa", "kr", "안내까지 바로 시작 · 카카오 앱 키 필요"),
        App("tmap", "티맵", "com.skt.tmap.ku", "kr", "키 없이 사용 · ‘안내’ 버튼은 자동으로 눌러요"),
        App("naver", "네이버 지도", "com.nhn.android.nmap", "kr", "키 없이 사용 · 내비게이션 화면으로 열어요"),
        App("kakaomap", "카카오맵", "net.daum.android.map", "kr", "키 없이 사용 · 자동차 길찾기 화면으로 열어요"),
        App("baidu", "바이두 지도 (百度地图)", "com.baidu.BaiduMap", "cn", "키 없이 사용 · 중국어 이름으로 찾아요"),
        App("amap", "고덕지도 (高德地图)", "com.autonavi.minimap", "cn", "키가 있으면 바로 안내 · 없으면 목적지를 한 번 골라요"),
        App("google", "구글 지도", "com.google.android.apps.maps", "ww", "키 없이 사용 · 한국·중국에서는 자동차 안내가 안 될 수 있어요"),
    )

    fun installed(ctx: Context, a: App) = ctx.packageManager.getLaunchIntentForPackage(a.pkg) != null
    /** 꼭 필요한 키가 들어 있는지 */
    fun ready(p: Prefs, a: App) = a.id != "kakaonavi" || p.kakaoNative.isNotBlank()

    /** 고른 내비. 아직 안 골랐으면 설치돼 있고 바로 쓸 수 있는 첫 번째 */
    fun current(ctx: Context, p: Prefs): App =
        APPS.firstOrNull { it.id == p.navApp }
            ?: APPS.firstOrNull { installed(ctx, it) && ready(p, it) }
            ?: APPS.first()

    @Volatile var lastError = ""

    /** 말한 목적지 → 실제 장소. 못 찾으면 null. (인터넷을 쓰므로 화면 스레드에서 부르지 않는다) */
    fun resolve(ctx: Context, p: Prefs, app: App, ko: String, zh: String?): Place? {
        lastError = ""
        return when (app.region) {
            "cn" -> {
                val q = zh?.trim()?.ifEmpty { null } ?: ko
                (if (app.id == "amap" && p.amapKey.isNotBlank()) amapSearch(p.amapKey, ko, q) else null) ?: Place(ko, q)
            }
            "ww" -> Place(ko, ko)
            else -> (if (p.kakaoRest.isNotBlank()) kakaoSearch(p.kakaoRest, ko) else null) ?: geocode(ctx, ko)
        }
    }

    private fun get(url: String, auth: String? = null): JSONObject? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 3000; c.readTimeout = 4000
            if (auth != null) c.setRequestProperty("Authorization", auth)
            if (c.responseCode in 200..299) JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            else { lastError = if (c.responseCode in listOf(401, 403)) "장소 검색 키가 맞지 않음" else "장소 검색 오류 ${c.responseCode}"; null }
        } catch (_: Exception) { lastError = "인터넷 연결 실패"; null } finally { c.disconnect() }
    }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun kakaoSearch(key: String, q: String): Place? = try {
        val d = get("https://dapi.kakao.com/v2/local/search/keyword.json?size=1&query=${enc(q)}", "KakaoAK $key")
            ?.optJSONArray("documents")?.optJSONObject(0)
        d?.let { Place(it.getString("place_name"), it.getString("place_name"),
            it.optString("road_address_name").ifEmpty { it.optString("address_name") },
            it.getString("y").toDouble(), it.getString("x").toDouble()) }
    } catch (_: Exception) { null }

    /** 고덕지도 장소 검색 (고덕 좌표계 그대로 고덕지도에 넘긴다) */
    private fun amapSearch(key: String, ko: String, q: String): Place? = try {
        val o = get("https://restapi.amap.com/v5/place/text?page_size=1&key=${enc(key)}&keywords=${enc(q)}")
        if (o != null && o.optString("status") != "1") lastError = "고덕 키 확인 필요 (${o.optString("info")})"
        o?.optJSONArray("pois")?.optJSONObject(0)?.let {
            val (lng, lat) = it.getString("location").split(",").map(String::toDouble)
            Place(ko, it.getString("name"), it.optString("cityname") + " " + it.optString("address"), lat, lng)
        }
    } catch (_: Exception) { null }

    /** 키가 없을 때: 휴대폰에 들어 있는 주소 찾기 (한국 안에서만) */
    @Suppress("DEPRECATION")
    private fun geocode(ctx: Context, q: String): Place? = try {
        if (!Geocoder.isPresent()) { lastError = "이 휴대폰은 주소 찾기를 지원하지 않음"; null }
        else Geocoder(ctx, Locale.KOREA).getFromLocationName(q, 1, 33.0, 124.5, 38.7, 132.0)?.firstOrNull()?.let { a ->
            Place(q, q, listOfNotNull(a.adminArea, a.locality ?: a.subLocality, a.thoroughfare).distinct().joinToString(" "), a.latitude, a.longitude)
        }
    } catch (_: Exception) { lastError = "주소 찾기 연결 실패"; null }

    /** 내비를 목적지까지 채워서 여는 인텐트 */
    fun intent(ctx: Context, p: Prefs, a: App, d: Place): Intent {
        val n = enc(d.q)
        val uri = when (a.id) {
            "kakaonavi" -> {
                // 카카오내비는 주소로 직접 여는 방식을 지원하지 않아 카카오 공식 도구를 쓴다
                KakaoSdk.init(ctx.applicationContext, p.kakaoNative)
                return NaviClient.instance.navigateIntent(
                    Location(d.q, d.lng.toString(), d.lat.toString()), NaviOption(coordType = CoordType.WGS84))
            }
            "tmap" -> "tmap://route?rGoName=$n&rGoX=${d.lng}&rGoY=${d.lat}"
            "naver" -> "nmap://navigation?dlat=${d.lat}&dlng=${d.lng}&dname=$n&appname=${ctx.packageName}"
            "kakaomap" -> "kakaomap://route?ep=${d.lat},${d.lng}&by=CAR"
            "baidu" -> "baidumap://map/navi?query=$n&coord_type=gcj02&src=andr.siwhan.picklecall"
            "amap" -> if (d.hasPos) "androidamap://navi?sourceApplication=picklecall&poiname=$n&lat=${d.lat}&lon=${d.lng}&dev=0&style=2"
                      else "androidamap://keywordNavi?sourceApplication=picklecall&keyword=$n&style=2"
            else -> "google.navigation:q=$n&mode=d"
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addCategory(Intent.CATEGORY_DEFAULT).setPackage(a.pkg)
    }

    /** 카카오 개발자 사이트에 등록할 '키 해시' (이 앱의 서명 지문) */
    @Suppress("DEPRECATION")
    fun keyHash(ctx: Context): String = try {
        val sigs = if (android.os.Build.VERSION.SDK_INT >= 28)
            ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        else ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNATURES).signatures
        android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA").digest(sigs!![0].toByteArray()), android.util.Base64.NO_WRAP)
    } catch (_: Exception) { "" }

    fun state(ctx: Context, p: Prefs): JSONObject {
        val cur = current(ctx, p)
        return JSONObject().put("app", cur.id).put("label", cur.label).put("ok", installed(ctx, cur) && ready(p, cur))
            .put("confirm", p.navConfirm).put("autoTap", p.navAutoTap)
            .put("kakaoNative", p.kakaoNative.isNotBlank()).put("kakaoRest", p.kakaoRest.isNotBlank()).put("amapKey", p.amapKey.isNotBlank())
            .put("keyHash", keyHash(ctx)).put("pkg", ctx.packageName)
            .put("last", Place.parse(p.navPlace)?.name ?: "")
            .put("apps", JSONArray().apply { APPS.forEach {
                put(JSONObject().put("id", it.id).put("label", it.label).put("region", it.region).put("note", it.note)
                    .put("installed", installed(ctx, it)).put("ready", ready(p, it)))
            } })
    }
}
