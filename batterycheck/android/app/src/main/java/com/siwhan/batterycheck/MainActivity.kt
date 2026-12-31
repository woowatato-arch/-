package com.siwhan.batterycheck

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var fileCb: ValueCallback<Array<Uri>>? = null
    @Volatile private var devOpen = false

    private val design: Double by lazy {
        try { // 제조사가 넣어 둔 설계 용량(mAh). 막힌 기기에서는 0
            val c = Class.forName("com.android.internal.os.PowerProfile")
            val p = c.getConstructor(Context::class.java).newInstance(this)
            (c.getMethod("getBatteryCapacity").invoke(p) as Double)
        } catch (e: Throwable) { 0.0 }
    }

    /** 웹앱(window.BatteryBridge)에서 부르는 기능 */
    inner class Bridge {
        @JavascriptInterface fun read(): String {
            val o = JSONObject()
            val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            if (i != null) {
                o.put("level", i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1))
                o.put("scale", i.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
                o.put("status", i.getIntExtra(BatteryManager.EXTRA_STATUS, 1))
                o.put("plugged", i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0))
                o.put("health", i.getIntExtra(BatteryManager.EXTRA_HEALTH, 1))
                o.put("temperature", i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -10000))
                o.put("voltage", i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1))
                o.put("technology", i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "")
                o.put("cycle", i.getIntExtra("android.os.extra.CYCLE_COUNT", -1)) // 안드로이드 14+
            }
            o.put("currentNow", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
            o.put("chargeCounter", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER))
            o.put("design", design)
            o.put("model", Build.MANUFACTURER + " " + Build.MODEL)
            o.put("sdk", Build.VERSION.SDK_INT)
            return o.toString()
        }

        @JavascriptInterface fun info(): String {
            val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "-" }
            val sp = Reminder.sp(this@MainActivity)
            return JSONObject().put("ver", ver).put("model", Build.MANUFACTURER + " " + Build.MODEL).put("sdk", Build.VERSION.SDK_INT)
                .put("notif", Reminder.enabled(this@MainActivity)).put("nextCheck", sp.getString("nextCheck", "-"))
                .put("ipadLast", sp.getString("ipadLast", "")).put("hasKey", sp.contains("key")).put("hasPin", DevLock.hasPin(this@MainActivity)).put("canBio", canBio()).toString()
        }

        /** 웹앱에서 아이패드 자료를 넣으면 마지막 업데이트 날짜를 알려 준다 → 알림이 이미 한 점검을 건너뛴다 */
        @JavascriptInterface fun setIpadUpdated(d: String) {
            if (d.isEmpty() || Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(d))
                Reminder.sp(this@MainActivity).edit().putString("ipadLast", d).apply()
        }

        /** 아이패드 단축어 연결 열쇠 (알림이 서버 기록을 확인할 때 씀) */
        @JavascriptInterface fun setSync(k: String) {
            if (Regex("^[A-Z0-9]{16,64}$").matches(k)) Reminder.sp(this@MainActivity).edit().putString("key", k).apply()
        }
        @JavascriptInterface fun copy(t: String) = runOnUiThread {
            (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                .setPrimaryClip(android.content.ClipData.newPlainText("배터리 건강검진", t))
        }
        @JavascriptInterface fun share(title: String, t: String) = runOnUiThread {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), title))
        }
        @JavascriptInterface fun openNotifSettings() = runOnUiThread {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) && !asked()) {
                askNotif(); return@runOnUiThread
            }
            try {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }

        // ----- 개발자 화면 -----
        @JavascriptInterface fun bio() = runOnUiThread { askBio() }
        @JavascriptInterface fun pinSet(p: String): Boolean {
            if (DevLock.hasPin(this@MainActivity) && !devOpen) return false
            return DevLock.setPin(this@MainActivity, p).also { if (it) devOpen = true }
        }
        @JavascriptInterface fun pinCheck(p: String): String {
            val (ok, wait, left) = DevLock.check(this@MainActivity, p)
            if (ok) devOpen = true
            return JSONObject().put("ok", ok).put("wait", wait).put("left", left).toString()
        }
        @JavascriptInterface fun devClose() { devOpen = false }
        @JavascriptInterface fun notifyTest(): String {
            if (!devOpen) return "개발자 화면에서만 쓸 수 있어요"
            if (!Reminder.enabled(this@MainActivity)) { Reminder.log(this@MainActivity, "시험 알림", "알림 권한 꺼짐", false); return "알림 권한이 꺼져 있어요" }
            Reminder.notify(this@MainActivity, "시험 알림", "배터리 건강검진 알림이 잘 와요.")
            Reminder.log(this@MainActivity, "시험 알림", "보냄", true); return "시험 알림을 보냈어요. 알림창을 확인해 주세요."
        }
        @JavascriptInterface fun checkNow(): String = if (devOpen) Reminder.check(this@MainActivity, true) else "개발자 화면에서만 쓸 수 있어요"
        @JavascriptInterface fun log(k: String, x: String, ok: Boolean) = Reminder.log(this@MainActivity, k, x, ok)
        @JavascriptInterface fun logs(): String = if (devOpen) Reminder.logs(this@MainActivity).toString() else "[]"
        @JavascriptInterface fun clearLogs() { if (devOpen) Reminder.clearLogs(this@MainActivity) }
    }

    private fun asked() = Reminder.sp(this).getBoolean("askedNotif", false)
    private fun askNotif() {
        if (Build.VERSION.SDK_INT >= 33) {
            Reminder.sp(this).edit().putBoolean("askedNotif", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
        }
    }

    private fun canBio(): Boolean = when {
        Build.VERSION.SDK_INT >= 30 -> getSystemService(BiometricManager::class.java).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        Build.VERSION.SDK_INT == 29 -> @Suppress("DEPRECATION") (getSystemService(BiometricManager::class.java).canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS)
        else -> false
    }
    private fun askBio() {
        if (Build.VERSION.SDK_INT < 29) { js("onBio(false)"); return }
        // 지문을 취소하거나 '비밀번호로'를 누르면 비밀번호 창으로 넘어간다
        BiometricPrompt.Builder(this).setTitle("개발자 화면").setSubtitle("지문으로 들어가요")
            .setNegativeButton("비밀번호로", mainExecutor) { _, _ -> js("onBio(false)") }.build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) { devOpen = true; js("onBio(true)") }
                override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                    if (code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED && code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED) js("onBio(false)")
                }
            })
    }
    private fun js(s: String) = runOnUiThread { web.evaluateJavascript(s, null) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 밝은 바탕과 같은 색 상태 표시줄 + 어두운 아이콘
        window.statusBarColor = 0xFFF2F4F7.toInt()
        window.navigationBarColor = 0xFFFFFFFF.toInt()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)

        Reminder.channel(this)
        Reminder.schedule(this)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !asked()) askNotif()

        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true   // 기록 저장(localStorage)
        web.addJavascriptInterface(Bridge(), "BatteryBridge")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) =
                loader.shouldInterceptRequest(r.url)

            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.host == "appassets.androidplatform.net") return false
                return try { startActivity(Intent(Intent.ACTION_VIEW, u)); true } catch (e: Exception) { true }
            }
        }
        // 웹앱의 '분석 파일 넣기'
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
        val tab = if (intent?.getStringExtra("tab") == "ipad") "#ipad" else ""
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://appassets.androidplatform.net/assets/index.html$tab")
    }

    /** 알림을 눌러 이미 열린 앱으로 오면 아이패드 탭으로 */
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i); setIntent(i)
        if (i.getStringExtra("tab") == "ipad") js("window.goTab&&goTab('ipad')")
    }

    override fun onResume() { super.onResume(); if (::web.isInitialized) js("window.go&&document.querySelector('#pg-set.on')&&go('set')") }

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

    override fun onRequestPermissionsResult(req: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(req, perms, res)
        if (req == 3) Reminder.log(this, "알림 권한", if (res.firstOrNull() == PackageManager.PERMISSION_GRANTED) "허용" else "거부", res.firstOrNull() == PackageManager.PERMISSION_GRANTED)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); web.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 첫 화면이 아니면 첫 화면(개발자 화면이면 설정)으로, 첫 화면이면 앱을 닫는다
        web.evaluateJavascript("(function(){var s=document.querySelector('.pg.on');if(s&&s.id!=='pg-now'){go(s.id==='pg-dev'?'set':'now');return 1}return 0})()") { r ->
            if (r != "1") finish()
        }
    }
}
