package com.shuoba.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.UtteranceProgressListener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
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
    private var pageReady = false
    private var pendingCall: String? = null
    private var recog: SpeechRecognizer? = null
    private var ringPlayer: Sound? = null
    private var vib: Vibrator? = null
    private val ui = Handler(Looper.getMainLooper())
    private val stopRing = Runnable { ringOff() }
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRecog() else callJs("onCallSpeech", null, "perm")
    }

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
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { callJs("onTtsDone", null, null) }
                    @Deprecated("old api")
                    override fun onError(id: String?) { callJs("onTtsDone", null, null) }
                })
                callJs("onVoices", voicesJson(), null)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        // 앱을 쓰는 동안 화면이 꺼지지 않게 유지
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        web.keepScreenOn = true
        web.setBackgroundColor(0xFF0D1424.toInt())
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.addJavascriptInterface(Bridge(), "ShuobaAndroid")
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                pageReady = true
                deliverCall()
            }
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
        takeCall(intent)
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeCall(intent)
        deliverCall()
    }

    private fun takeCall(i: Intent?) {
        val mode = i?.getStringExtra("call") ?: return
        i.removeExtra("call")
        pendingCall = mode
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        // 벨이 울리는 중이면 서비스가 계속 울리게 두고, 받기를 누른 경우만 멈춤
        if (mode == "answer" || !CallRingService.running) CallSchedule.stop(this)
    }

    private fun deliverCall() {
        val m = pendingCall ?: return
        if (!pageReady) return
        pendingCall = null
        web.evaluateJavascript("window.incomingCall && window.incomingCall(${JSONObject.quote(m)})", null)
    }

    private fun ringOff() {
        ui.removeCallbacks(stopRing)
        ringPlayer?.stop()
        ringPlayer = null
        try { vib?.cancel() } catch (e: Exception) { }
    }

    private fun startRecog() {
        runOnUiThread {
            try {
                if (!SpeechRecognizer.isRecognitionAvailable(this)) { callJs("onCallSpeech", null, "unavailable"); return@runOnUiThread }
                recog?.destroy()
                val r = SpeechRecognizer.createSpeechRecognizer(this)
                recog = r
                r.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(p: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(v: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(p: Bundle?) {}
                    override fun onEvent(t: Int, p: Bundle?) {}
                    override fun onResults(b: Bundle?) {
                        val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (t.isNullOrBlank()) callJs("onCallSpeech", null, "silence") else callJs("onCallSpeech", t, null)
                    }
                    override fun onError(e: Int) {
                        val code = when (e) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "silence"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "perm"
                            SpeechRecognizer.ERROR_CLIENT -> return
                            else -> "err$e"
                        }
                        callJs("onCallSpeech", null, code)
                    }
                })
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN")
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
                r.startListening(i)
            } catch (e: Exception) { callJs("onCallSpeech", null, "unavailable") }
        }
    }

    private fun gemini(key: String, model: String, system: String, history: String): Pair<String?, String?> {
        val arr = JSONArray(history)
        val contents = JSONArray()
        val gemma = model.startsWith("gemma")
        var lastRole = ""
        for (k in 0 until arr.length()) {
            val o = arr.getJSONObject(k)
            val role = if (o.optString("role") == "assistant") "model" else "user"
            var text = o.optString("content")
            if (gemma && k == 0) text = system + "\n\n" + text
            if (role == lastRole && contents.length() > 0) {
                val parts = contents.getJSONObject(contents.length() - 1).getJSONArray("parts")
                parts.put(JSONObject().put("text", text))
            } else {
                contents.put(JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", text))))
            }
            lastRole = role
        }
        val body = JSONObject().put("contents", contents)
            .put("generationConfig", JSONObject().put("temperature", 0.8).put("maxOutputTokens", 300).apply {
                if (model.startsWith("gemini-3")) put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
                else if (model.startsWith("gemini-2.5")) put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            })
        if (!gemma) body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/" + URLEncoder.encode(model, "UTF-8") + ":streamGenerateContent?alt=sse")
        val c = url.openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 45000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("x-goog-api-key", key.trim())
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            if (code !in 200..299) {
                val txt = c.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                val msg = try { JSONObject(txt).getJSONObject("error").optString("message") } catch (e: Exception) { txt.take(160) }
                return when {
                    code == 402 || Regex("credit|billing|prepa|insufficient|balance|quota", RegexOption.IGNORE_CASE).containsMatchIn(msg) -> null to "credit: $msg"
                    code == 401 || code == 403 || msg.contains("API key", true) || msg.contains("API_KEY", true) -> null to "auth: $msg"
                    code == 429 -> null to "rate: $msg"
                    else -> null to "오류 $code: ${msg.take(160)}"
                }
            }
            val sb = StringBuilder()
            var firstSent = false
            var finish = ""
            c.inputStream.bufferedReader(Charsets.UTF_8).use { rd ->
                while (true) {
                    val line = rd.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val j = try { JSONObject(line.substring(5).trim()) } catch (e: Exception) { continue }
                    val cand = j.optJSONArray("candidates")?.optJSONObject(0) ?: continue
                    if (cand.has("finishReason")) finish = cand.optString("finishReason")
                    val parts = cand.optJSONObject("content")?.optJSONArray("parts") ?: continue
                    for (k in 0 until parts.length()) {
                        val p = parts.getJSONObject(k)
                        if (p.optBoolean("thought", false)) continue
                        sb.append(p.optString("text"))
                    }
                    if (!firstSent) {
                        val t = sb.toString().trimStart()
                        val nl = t.indexOf('\n')
                        if (nl > 0) { firstSent = true; callJs("onChatPart", t.substring(0, nl), null) }
                    }
                }
            }
            val out = sb.toString().trim()
            return if (out.isEmpty()) null to "응답이 비어 있어요 ($finish)" else out to null
        } catch (e: IOException) {
            return null to "net: ${e.message}"
        } finally { c.disconnect() }
    }

    override fun onStop() {
        super.onStop()
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(false); setTurnScreenOn(false) }
    }

    override fun onDestroy() {
        ringOff()
        recog?.destroy()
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
        fun chat(key: String, model: String, system: String, history: String) {
            Thread {
                val r = try { gemini(key, model, system, history) } catch (e: Exception) { null to "오류: ${e.message}" }
                callJs("onChat", r.first, r.second)
            }.start()
        }

        @JavascriptInterface
        fun callListen() {
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecog()
            else runOnUiThread { askMic.launch(Manifest.permission.RECORD_AUDIO) }
        }

        @JavascriptInterface
        fun callStop() { runOnUiThread { try { recog?.cancel(); recog?.destroy() } catch (e: Exception) { }; recog = null } }

        @JavascriptInterface
        fun ring(on: Boolean) {
            runOnUiThread {
                ringOff()
                if (!on) { CallSchedule.stop(this@MainActivity); return@runOnUiThread }
                if (CallRingService.running) return@runOnUiThread
                ringPlayer = CallRingService.start(this@MainActivity, true)
                vib = CallRingService.vibrate(this@MainActivity)
                ui.postDelayed(stopRing, 60000)
            }
        }

        @JavascriptInterface
        fun setCall(on: Boolean, hour: Int, minute: Int, days: String) {
            CallSchedule.save(this@MainActivity, on, hour, minute, days)
            CallSchedule.schedule(this@MainActivity)
            if (on && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) runOnUiThread { askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }

        @JavascriptInterface
        fun soundDiag(): String = getSharedPreferences("shuoba_call", MODE_PRIVATE).getString("diag", "") ?: ""

        @JavascriptInterface
        fun soundTest(media: Boolean): String {
            getSharedPreferences("shuoba_call", MODE_PRIVATE).edit().putBoolean("media", media).commit()
            val snd = CallRingService.start(this@MainActivity, true)
            ui.postDelayed({ snd?.stop() }, 3000)
            return getSharedPreferences("shuoba_call", MODE_PRIVATE).getString("diag", "") ?: ""
        }

        @JavascriptInterface
        fun soundMedia(): Boolean = getSharedPreferences("shuoba_call", MODE_PRIVATE).getBoolean("media", false)

        @JavascriptInterface
        fun testCall() { CallSchedule.test(this@MainActivity, 10000) }

        @JavascriptInterface
        fun batteryOk(): Boolean = try {
            getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        } catch (e: Exception) { true }

        @JavascriptInterface
        fun openBattery() {
            runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                } catch (e: Exception) {
                    try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } catch (x: Exception) { }
                }
            }
        }

        @JavascriptInterface
        fun fsiOk(): Boolean =
            if (Build.VERSION.SDK_INT >= 34) getSystemService(NotificationManager::class.java).canUseFullScreenIntent() else true

        @JavascriptInterface
        fun openFsiSettings() {
            if (Build.VERSION.SDK_INT < 34) return
            runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                } catch (e: Exception) {
                    try { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) } catch (x: Exception) { }
                }
            }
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
