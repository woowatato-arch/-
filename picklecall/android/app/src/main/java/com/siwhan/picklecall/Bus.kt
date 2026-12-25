package com.siwhan.picklecall

import org.json.JSONObject

/** 앱 화면(WebView)으로 소식을 보내는 통로 */
object Bus {
    @Volatile var ui: ((JSONObject) -> Unit)? = null
    fun emit(o: JSONObject) { try { ui?.invoke(o) } catch (_: Exception) {} }
}
