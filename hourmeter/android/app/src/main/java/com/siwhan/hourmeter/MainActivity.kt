package com.siwhan.hourmeter

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import java.io.File

// 운행시간 기록: 화면은 전부 웹앱(assets/index.html). 여기서는 카메라·앨범 열기와 공유만 맡는다.
class MainActivity : Activity() {
    private lateinit var web: WebView
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var photoUri: Uri? = null
    private val reqPhoto = 41

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFFF2F4F6.toInt()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true   // 기록 저장(localStorage)
        web.addJavascriptInterface(Bridge(), "HourAndroid")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) =
                loader.shouldInterceptRequest(r.url)

            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.host == "appassets.androidplatform.net") return false
                // sms: 링크는 문자 앱, 나머지는 브라우저로 연다
                return try {
                    val i = if (u.scheme == "sms") Intent(Intent.ACTION_SENDTO, u) else Intent(Intent.ACTION_VIEW, u)
                    startActivity(i); true
                } catch (e: Exception) { true }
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
    }

    private fun cameraIntent(): Intent? {
        return try {
            val dir = File(cacheDir, "photos").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val f = File(dir, "meter_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(this, "com.siwhan.hourmeter.files", f)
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

    private fun saveShareImage(b64: String): Uri? = try {
        val dir = File(cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "hourmeter_${System.currentTimeMillis()}.jpg")
        f.writeBytes(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
        FileProvider.getUriForFile(this, "com.siwhan.hourmeter.files", f)
    } catch (e: Exception) { null }

    inner class Bridge {
        // 사진+글을 카톡 등으로 공유
        @JavascriptInterface
        fun shareImage(b64: String, text: String) {
            runOnUiThread {
                val uri = saveShareImage(b64)
                val send = Intent(Intent.ACTION_SEND).apply {
                    if (uri != null) {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = android.content.ClipData.newRawUri("", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } else type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                try { startActivity(Intent.createChooser(send, "운행시간 보내기")) } catch (e: Exception) { }
            }
        }

        // 사진+글을 문자(MMS)로: 기본 문자 앱에 받는 사람까지 채워서 연다
        @JavascriptInterface
        fun smsImage(b64: String, text: String, tel: String) {
            runOnUiThread {
                val uri = saveShareImage(b64)
                val num = tel.filter { it.isDigit() || it == '+' }
                val send = Intent(Intent.ACTION_SEND).apply {
                    if (uri != null) {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = android.content.ClipData.newRawUri("", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } else type = "text/plain"
                    putExtra("address", num)
                    putExtra("sms_body", text)
                    putExtra(Intent.EXTRA_TEXT, text)
                    android.provider.Telephony.Sms.getDefaultSmsPackage(this@MainActivity)?.let { setPackage(it) }
                }
                try { startActivity(send) } catch (e: Exception) {
                    try { startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$num")).putExtra("sms_body", text)) } catch (e2: Exception) { }
                }
            }
        }

        @JavascriptInterface
        fun share(text: String) {
            runOnUiThread {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                try { startActivity(Intent.createChooser(send, "운행시간 보내기")) } catch (e: Exception) { }
            }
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
