package com.siwhan.glasses

import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import java.util.Locale

/** '여기가 어디야'·실시간 질문용 대략 위치 (v0.19): 도시·동 이름만 쓰고 좌표는 보내지 않는다 */
object Place {
    @Volatile private var cache: Pair<Long, String>? = null

    @Suppress("DEPRECATION", "MissingPermission")
    fun name(ctx: Context): String? {
        cache?.let { if (System.currentTimeMillis() - it.first < 10 * 60_000) return it.second }
        if (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time } ?: return null
            val a = Geocoder(ctx, Locale.KOREA).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull() ?: return null
            val n = listOfNotNull(a.adminArea, a.locality ?: a.subAdminArea, a.subLocality ?: a.thoroughfare).distinct().joinToString(" ")
            if (n.isBlank()) null else n.also { cache = System.currentTimeMillis() to it }
        } catch (_: Exception) { null }
    }
}
