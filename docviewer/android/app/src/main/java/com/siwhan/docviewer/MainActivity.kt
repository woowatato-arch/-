package com.siwhan.docviewer

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.File

/**
 * 올인원 뷰어 — 화면은 전부 웹앱(assets/index.html).
 * 이 래퍼는 파일 고르기 · 다른 앱에서 "올인원 뷰어로 열기" · 내 기기에 저장 · 공유 · 뒤로 가기를 맡는다.
 */
class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var pageReady = false
    private var fileCb: ValueCallback<Array<Uri>>? = null

    // 다른 앱에서 받은 파일 (웹앱이 /incoming/<번호> 로 읽어 감)
    private var incomingUri: Uri? = null
    private var incomingSeq = 0
    private var pendingIncoming: String? = null

    private val pick = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        fileCb?.onReceiveValue(if (uris.isNullOrEmpty()) null else uris.toTypedArray())
        fileCb = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFFF5F6FA.toInt()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        window.navigationBarColor = Color.WHITE

        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .addPathHandler("/incoming/") { _ -> incomingResponse() }
            .build()
        web = WebView(this)
        web.setBackgroundColor(0xFFF5F6FA.toInt())
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.textZoom = 100
        web.settings.builtInZoomControls = false
        web.addJavascriptInterface(Bridge(), "DV")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) =
                loader.shouldInterceptRequest(r.url)

            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (r.url.host == "appassets.androidplatform.net") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (e: Exception) { }
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                pageReady = true
                deliverIncoming()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                try { pick.launch("*/*") } catch (e: Exception) { fileCb?.onReceiveValue(null); fileCb = null }
                return true
            }
        }
        setContentView(web)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript("(window.dvBack&&window.dvBack())?1:0") { r ->
                    if (r != "1") { isEnabled = false; onBackPressedDispatcher.onBackPressed(); isEnabled = true }
                }
            }
        })

        takeIncoming(intent)
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeIncoming(intent)
        deliverIncoming()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    // ───── 다른 앱에서 받은 파일 ─────
    private fun takeIncoming(i: Intent?) {
        if (i == null) return
        val got: Uri? = when (i.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                                  else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        val uri: Uri = got ?: return
        incomingUri = uri
        incomingSeq++
        val name = displayName(uri)
        val mime = contentResolver.getType(uri) ?: i.type ?: "application/octet-stream"
        pendingIncoming = JSONObject().put("name", name).put("mime", mime)
            .put("url", "https://appassets.androidplatform.net/incoming/$incomingSeq").toString()
    }

    private fun deliverIncoming() {
        val p = pendingIncoming ?: return
        if (!pageReady) return
        pendingIncoming = null
        web.evaluateJavascript("(function(o){window.dvIncoming&&window.dvIncoming(o.name,o.mime,o.url)})($p)", null)
    }

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) { val n = c.getString(0); if (!n.isNullOrBlank()) return n }
            }
        } catch (e: Exception) { }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "문서"
    }

    private fun incomingResponse(): WebResourceResponse? {
        val u = incomingUri ?: return null
        return try {
            val mime = contentResolver.getType(u) ?: "application/octet-stream"
            val r = WebResourceResponse(mime, null, contentResolver.openInputStream(u))
            r.responseHeaders = mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store")
            r
        } catch (e: Exception) { null }
    }

    // ───── 웹앱이 부르는 기능 ─────
    inner class Bridge {
        @JavascriptInterface fun ready() { runOnUiThread { pageReady = true; deliverIncoming() } }

        /** 다운로드/올인원 뷰어 폴더에 저장 */
        @JavascriptInterface fun saveFile(name: String, mime: String, b64: String) {
            try {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                if (Build.VERSION.SDK_INT >= 29) {
                    val v = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, safe)
                        put(MediaStore.Downloads.MIME_TYPE, mime)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/올인원 뷰어")
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw Exception("no uri")
                    contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
                    toast("다운로드/올인원 뷰어 폴더에 저장했어요")
                } else {
                    val dir = File(getExternalFilesDir(null), "saved").apply { mkdirs() }
                    File(dir, safe).writeBytes(bytes)
                    toast("앱 폴더(saved)에 저장했어요")
                }
            } catch (e: Exception) { toast("저장하지 못했어요") }
        }

        /** 카카오톡·메일 등으로 보내기 */
        @JavascriptInterface fun shareFile(name: String, mime: String, b64: String) {
            try {
                val dir = File(cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val f = File(dir, name.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
                f.writeBytes(Base64.decode(b64, Base64.DEFAULT))
                val uri = FileProvider.getUriForFile(this@MainActivity, "com.siwhan.docviewer.files", f)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runOnUiThread { startActivity(Intent.createChooser(send, "보내기")) }
            } catch (e: Exception) { toast("보내지 못했어요") }
        }
    }

    private fun toast(m: String) = runOnUiThread { Toast.makeText(this, m, Toast.LENGTH_LONG).show() }
}
