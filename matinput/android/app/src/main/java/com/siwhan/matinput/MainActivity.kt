package com.siwhan.matinput

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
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
import java.io.File

// 자재투입관리: 화면은 전부 웹앱(assets/index.html). 여기서는 카메라·앨범 열기와 알람 예약만 맡는다.
class MainActivity : Activity() {
    private lateinit var web: WebView
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var photoUri: Uri? = null
    private val reqPhoto = 41
    private val reqNotify = 42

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
        fun setAlarms(json: String) { Alarms.save(this@MainActivity, json) }

        @JavascriptInterface
        fun askPermission() { runOnUiThread { askNotifyPermission() } }

        @JavascriptInterface
        fun notifyEnabled(): Boolean = NotificationManagerCompat.from(this@MainActivity).areNotificationsEnabled()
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
