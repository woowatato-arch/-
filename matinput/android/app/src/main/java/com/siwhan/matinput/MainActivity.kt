package com.siwhan.matinput

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.provider.Settings
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.File

// 자재투입관리: 화면은 전부 웹앱(assets/index.html). 여기서는 카메라·앨범 열기와 알람 예약만 맡는다.
class MainActivity : Activity() {
    private lateinit var web: WebView
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var photoUri: Uri? = null
    private val reqPhoto = 41
    private val reqNotify = 42
    @Volatile private var devOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFFF2F4F6.toInt()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        Alarms.channel(this)
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true      // 저장(IndexedDB·localStorage)
        web.settings.databaseEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false  // 화면이 켜져 있을 때 알람 소리
        web.addJavascriptInterface(Bridge(), "MatAndroid")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) =
                loader.shouldInterceptRequest(r.url)

            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.host == "appassets.androidplatform.net") return false
                return try { startActivity(Intent(Intent.ACTION_VIEW, u)); true } catch (e: Exception) { true }
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                photoUri = null
                val intent = if (p.isCaptureEnabled) cameraIntent() else null
                return try {
                    startActivityForResult(intent ?: p.createIntent(), reqPhoto); true
                } catch (e: Exception) {
                    fileCb = null; cb.onReceiveValue(null); false
                }
            }
        }
        setContentView(web)
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
        askNotifyPermission()
    }

    private fun askNotifyPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), reqNotify)
        }
    }

    private fun cameraIntent(): Intent? {
        return try {
            val dir = File(cacheDir, "photos").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val f = File(dir, "loc_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(this, "com.siwhan.matinput.files", f)
            photoUri = uri
            Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (e: Exception) { null }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != reqPhoto) return
        val cb = fileCb ?: return
        fileCb = null
        var result: Array<Uri>? = null
        if (resultCode == RESULT_OK) {
            val picked = data?.data
            result = when {
                picked != null -> arrayOf(picked)
                photoUri != null -> arrayOf(photoUri!!)
                else -> null
            }
        }
        cb.onReceiveValue(result)
    }

    override fun onResume() {
        super.onResume()
        // 알림으로 앱을 열었을 때 화면의 알람 상태를 바로 맞춘다
        if (::web.isInitialized) web.evaluateJavascript("window.checkAlarm&&checkAlarm()", null)
    }

    inner class Bridge {
        @JavascriptInterface
        fun setAlarms(json: String) {
            val before = Alarms.scheduledCount(this@MainActivity)
            Alarms.save(this@MainActivity, json)
            val after = Alarms.scheduledCount(this@MainActivity)
            if (before != after) Alarms.log(this@MainActivity, "알람 예약", "${after}개 예약됨", true)
        }

        // ----- 개발자 화면 -----
        @JavascriptInterface fun info(): String {
            val c = this@MainActivity
            val pi = packageManager.getPackageInfo(packageName, 0)
            return JSONObject().put("ver", pi.versionName).put("model", Build.MANUFACTURER + " " + Build.MODEL)
                .put("sdk", Build.VERSION.RELEASE + " (" + Build.VERSION.SDK_INT + ")")
                .put("notif", NotificationManagerCompat.from(c).areNotificationsEnabled())
                .put("exact", Alarms.exactOk(c)).put("count", Alarms.scheduledCount(c)).put("next", Alarms.nextAt(c))
                .put("hasPin", DevLock.hasPin(c)).put("canBio", canBio()).toString()
        }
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
            if (!devOpen) return "개발자 화면에서만 쓸 수 있습니다"
            if (!NotificationManagerCompat.from(this@MainActivity).areNotificationsEnabled()) {
                Alarms.log(this@MainActivity, "시험 알림", "알림 권한 꺼짐", false); return "알림 권한이 꺼져 있습니다. '알림 설정 열기'로 켜 주세요."
            }
            Alarms.notifyNow(this@MainActivity, "시험 알림", "자재투입관리 알림이 잘 옵니다.")
            return "시험 알림을 보냈습니다. 소리·진동과 알림창을 확인해 주세요."
        }
        @JavascriptInterface fun alarmTest(sec: Int): String {
            if (!devOpen) return "개발자 화면에서만 쓸 수 있습니다"
            Alarms.testIn(this@MainActivity, sec.coerceIn(5, 600))
            return "${sec}초 뒤에 시험 알람이 울립니다. 지금 화면을 끄고 기다려 주세요."
        }
        @JavascriptInterface fun reschedule(): String {
            if (!devOpen) return "개발자 화면에서만 쓸 수 있습니다"
            Alarms.scheduleAll(this@MainActivity)
            val n = Alarms.scheduledCount(this@MainActivity)
            Alarms.log(this@MainActivity, "알람 다시 예약", "${n}개", true)
            return "알람 ${n}개를 다시 예약했습니다."
        }
        @JavascriptInterface fun openNotifySettings() = runOnUiThread {
            try { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }
            catch (e: Exception) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        }
        @JavascriptInterface fun openExactSettings() = runOnUiThread {
            try {
                if (Build.VERSION.SDK_INT >= 31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (e: Exception) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        }
        @JavascriptInterface fun log(k: String, x: String, ok: Boolean) = Alarms.log(this@MainActivity, k, x, ok)
        @JavascriptInterface fun logs(): String = if (devOpen) Alarms.logs(this@MainActivity).toString() else "[]"
        @JavascriptInterface fun clearLogs() { if (devOpen) Alarms.clearLogs(this@MainActivity) }

        @JavascriptInterface
        fun askPermission() { runOnUiThread { askNotifyPermission() } }

        @JavascriptInterface
        fun notifyEnabled(): Boolean = NotificationManagerCompat.from(this@MainActivity).areNotificationsEnabled()
    }

    private fun canBio(): Boolean = when {
        Build.VERSION.SDK_INT >= 30 -> getSystemService(BiometricManager::class.java).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        Build.VERSION.SDK_INT == 29 -> @Suppress("DEPRECATION") (getSystemService(BiometricManager::class.java).canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS)
        else -> false
    }
    private fun askBio() {
        if (Build.VERSION.SDK_INT < 29) { js("onBio(false)"); return }
        // 지문을 취소하거나 '비밀번호로'를 누르면 비밀번호 창으로 넘어간다
        BiometricPrompt.Builder(this).setTitle("개발자 화면").setSubtitle("지문으로 들어갑니다")
            .setNegativeButton("비밀번호로", mainExecutor) { _, _ -> js("onBio(false)") }.build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) { devOpen = true; js("onBio(true)") }
                override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                    if (code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED && code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED) js("onBio(false)")
                }
            })
    }
    private fun js(s: String) = runOnUiThread { web.evaluateJavascript(s, null) }

    override fun onRequestPermissionsResult(req: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(req, perms, res)
        if (req == reqNotify) {
            val ok = res.firstOrNull() == PackageManager.PERMISSION_GRANTED
            Alarms.log(this, "알림 권한", if (ok) "허용" else "거부", ok)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); web.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("(function(){return window.goBack?window.goBack():0})()") { r ->
            if (r != "1") finish()
        }
    }
}
