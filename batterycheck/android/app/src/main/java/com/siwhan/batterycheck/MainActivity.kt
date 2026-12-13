package com.siwhan.batterycheck

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject

/** 웹앱(window.BatteryBridge.read())에 안드로이드 배터리 센서 값을 JSON으로 넘긴다. */
class BatteryBridge(private val ctx: Context) {
    private val design: Double by lazy {
        try { // 제조사가 넣어 둔 설계 용량(mAh). 막힌 기기에서는 0
            val c = Class.forName("com.android.internal.os.PowerProfile")
            val p = c.getConstructor(Context::class.java).newInstance(ctx)
            (c.getMethod("getBatteryCapacity").invoke(p) as Double)
        } catch (e: Throwable) { 0.0 }
    }

    @JavascriptInterface
    fun read(): String {
        val o = JSONObject()
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        if (i != null) {
            o.put("level", i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1))
            o.put("scale", i.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
            o.put("status", i.getIntExtra(BatteryManager.EXTRA_STATUS, 1))
            o.put("plugged", i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0))
            o.put("health", i.getIntExtra(BatteryManager.EXTRA_HEALTH, 1))
            o.put("temperature", i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -10000))
            o.put("voltage", i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1))
            o.put("technology", i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "")
            // 안드로이드 14+ 충전 사이클 (BatteryManager.EXTRA_CYCLE_COUNT)
            o.put("cycle", i.getIntExtra("android.os.extra.CYCLE_COUNT", -1))
        }
        o.put("currentNow", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
        o.put("chargeCounter", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER))
        o.put("design", design)
        o.put("model", Build.MANUFACTURER + " " + Build.MODEL)
        o.put("sdk", Build.VERSION.SDK_INT)
        return o.toString()
    }
}

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var fileCb: ValueCallback<Array<Uri>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0A6B49.toInt()
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true   // 기록 저장(localStorage)
        web.addJavascriptInterface(BatteryBridge(applicationContext), "BatteryBridge")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) =
                loader.shouldInterceptRequest(r.url)

            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.host == "appassets.androidplatform.net") return false
                return try { startActivity(Intent(Intent.ACTION_VIEW, u)); true } catch (e: Exception) { true }
            }
        }
        // 웹앱의 '파일 고르기'(아이패드 분석 파일 불러오기)
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null); fileCb = cb
                val i = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                return try { startActivityForResult(Intent.createChooser(i, "파일 고르기"), 7); true }
                catch (e: Exception) { fileCb = null; false }
            }
        }
        setContentView(web)
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req != 7) return
        val out = mutableListOf<Uri>()
        if (res == RESULT_OK && data != null) {
            val c = data.clipData
            if (c != null) for (k in 0 until c.itemCount) out.add(c.getItemAt(k).uri)
            else data.data?.let { out.add(it) }
        }
        fileCb?.onReceiveValue(if (out.isEmpty()) null else out.toTypedArray()); fileCb = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); web.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
