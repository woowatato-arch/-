package com.shuoba.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val pickFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        fileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        fileCallback = null
    }
    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val recognize = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val list = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        if (r.resultCode == RESULT_OK && !list.isNullOrEmpty()) callJs("onSpeech", list[0], null)
        else callJs("onSpeech", null, "cancel")
    }

    private fun callJs(fn: String, a: String?, b: String?) {
        val x = if (a == null) "null" else JSONObject.quote(a)
        val y = if (b == null) "null" else JSONObject.quote(b)
        runOnUiThread { web.evaluateJavascript("window.$fn && window.$fn($x,$y)", null) }
    }

    private fun voicesJson(): String {
        val arr = JSONArray()
        try {
            tts?.voices?.filter { it.locale.language == "zh" }?.sortedBy { it.locale.toString() + it.name }?.forEach { v ->
                arr.put(JSONObject().put("name", v.name).put("locale", v.locale.toLanguageTag()).put("network", v.isNetworkConnectionRequired))
            }
        } catch (e: Exception) { }
        return arr.toString()
    }

    private fun initTts() {
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale.SIMPLIFIED_CHINESE
                callJs("onVoices", voicesJson(), null)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        web.setBackgroundColor(0xFF0D1424.toInt())
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.addJavascriptInterface(Bridge(), "ShuobaAndroid")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                if (u.scheme == "file") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (e: Exception) { }
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = cb
                pickFile.launch("*/*")
                return true
            }
        }
        initTts()
        web.loadUrl("file:///android_asset/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript("(function(){return window.goBack?window.goBack():0})()") { r ->
                    if (r != "1") finish()
                }
            }
        })

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    inner class Bridge {
        @JavascriptInterface
        fun speak(text: String, rate: Double, voice: String) {
            runOnUiThread {
                val t = tts ?: return@runOnUiThread
                if (!ttsReady) {
                    Toast.makeText(this@MainActivity, "음성 엔진을 준비하는 중이에요", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                try {
                    val v = if (voice.isNotEmpty()) t.voices?.firstOrNull { it.name == voice } else null
                    if (v != null) t.voice = v else {
                        val r = t.setLanguage(Locale.SIMPLIFIED_CHINESE)
                        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                            Toast.makeText(this@MainActivity, "중국어 음성이 없어요. 설정 탭의 안내를 확인하세요", Toast.LENGTH_LONG).show()
                        }
                    }
                    t.setSpeechRate(rate.toFloat())
                    t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u" + System.currentTimeMillis())
                } catch (e: Exception) { }
            }
        }

        @JavascriptInterface
        fun stop() { runOnUiThread { tts?.stop() } }

        @JavascriptInterface
        fun voices(): String = voicesJson()

        @JavascriptInterface
        fun canListen(): Boolean = try {
            packageManager.queryIntentActivities(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), 0).isNotEmpty()
        } catch (e: Exception) { false }

        @JavascriptInterface
        fun listen(lang: String) {
            runOnUiThread {
                try {
                    val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "중국어로 말해 보세요")
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    recognize.launch(i)
                } catch (e: Exception) { callJs("onSpeech", null, "unavailable") }
            }
        }

        @JavascriptInterface
        fun setReminder(on: Boolean, hour: Int, minute: Int, title: String, body: String) {
            Reminders.save(this@MainActivity, on, hour, minute, title, body)
            Reminders.schedule(this@MainActivity)
        }

        @JavascriptInterface
        fun testNotify(title: String, body: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                runOnUiThread { askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }
                return
            }
            Reminders.show(this@MainActivity, title, body)
        }

        @JavascriptInterface
        fun saveFile(name: String, text: String, type: String) {
            try {
                val bytes = text.toByteArray(Charsets.UTF_8)
                if (Build.VERSION.SDK_INT >= 29) {
                    val v = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, type)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Shuoba")
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                        ?: throw Exception("no uri")
                    contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
                } else {
                    val dir = File(getExternalFilesDir(null), "Shuoba").apply { mkdirs() }
                    File(dir, name).writeBytes(bytes)
                }
                runOnUiThread { Toast.makeText(this@MainActivity, "다운로드/Shuoba 폴더에 저장했어요", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this@MainActivity, "저장하지 못했어요", Toast.LENGTH_LONG).show() }
            }
        }
    }
}
