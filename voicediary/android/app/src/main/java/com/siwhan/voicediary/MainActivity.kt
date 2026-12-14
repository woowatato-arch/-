package com.siwhan.voicediary

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.File

/**
 * 음성일기장 — 화면은 전부 웹앱(assets/index.html), 이 래퍼는
 * 지문 잠금 · 음성 받아쓰기(주변 소리 거르기) · 위치 · 위젯 연결 · 파일 저장을 맡는다.
 */
class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var lockView: LinearLayout
    private lateinit var lockMsg: TextView
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("vd", Context.MODE_PRIVATE) }

    private var pageReady = false
    private var unlocked = false
    private var authShowing = false
    private var pendingAction: String? = null
    private var skipLockOnce = false
    private var stoppedAt = 0L
    private var fileCb: ValueCallback<Array<Uri>>? = null

    // ── 음성 받아쓰기 상태 ──
    private var recog: SpeechRecognizer? = null
    private var wantListen = false
    private var calibrating = false
    private var gateMode = "std"
    private var voiceLevel = 0f
    private val rmsPre = ArrayList<Float>()
    private val rmsSpeech = ArrayList<Float>()
    private var inSpeech = false
    private var lastLevelSent = 0L
    private var errorsInRow = 0
    private var muted = false

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) beginListen() else { calibrating = false; js("vdSpeech", "error", "perm") }
    }
    private val askLoc = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) fetchLocation() else locJs(null, "perm denied")
    }
    private val pick = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        fileCb?.onReceiveValue(if (uris.isNullOrEmpty()) null else uris.toTypedArray())
        fileCb = null
    }

    // ───────────────────────── 화면 ─────────────────────────
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFFF4F6FB.toInt()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        window.navigationBarColor = Color.WHITE
        voiceLevel = prefs.getFloat("voice", 0f)
        gateMode = prefs.getString("gate", "std") ?: "std"

        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web = WebView(this)
        web.setBackgroundColor(0xFFF4F6FB.toInt())
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.settings.textZoom = 100 // 글자 크기는 앱 설정에서 직접 조절
        web.addJavascriptInterface(Bridge(), "VD")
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
                deliverAction()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                skipLockOnce = true
                pick.launch("image/*")
                return true
            }
        }

        lockView = buildLockView()
        val root = FrameLayout(this)
        root.addView(web, FrameLayout.LayoutParams(-1, -1))
        root.addView(lockView, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)

        takeAction(intent)
        applySecure()
        if (lockEnabled()) lock() else { unlocked = true; lockView.visibility = View.GONE }

        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://appassets.androidplatform.net/assets/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!unlocked) { finish(); return }
                web.evaluateJavascript("(function(){return window.vdBack?window.vdBack():0})()") { r ->
                    if (r != "1") moveTaskToBack(true)
                }
            }
        })
    }

    private fun buildLockView(): LinearLayout {
        val d = resources.displayMetrics.density
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.gravity = Gravity.CENTER
        v.setBackgroundColor(0xFF3657D6.toInt())
        v.isClickable = true
        val t = TextView(this).apply {
            text = "음성일기장"; setTextColor(Color.WHITE); textSize = 30f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        }
        lockMsg = TextView(this).apply {
            text = "지문으로 열어 주세요"; setTextColor(0xFFD9E0FF.toInt()); textSize = 16f; gravity = Gravity.CENTER
            setPadding(0, (10 * d).toInt(), 0, (28 * d).toInt())
        }
        val b = Button(this).apply {
            text = "지문으로 열기"; textSize = 17f; setTextColor(0xFF3657D6.toInt()); isAllCaps = false
            setBackgroundColor(Color.WHITE); setPadding((28 * d).toInt(), 0, (28 * d).toInt(), 0)
            setOnClickListener { if (!authShowing) askUnlock() }
        }
        v.addView(t); v.addView(lockMsg)
        v.addView(b, LinearLayout.LayoutParams(-2, (56 * d).toInt()))
        return v
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeAction(intent)
        deliverAction()
    }

    private fun takeAction(i: Intent?) {
        val a = i?.getStringExtra("action") ?: return
        i.removeExtra("action")
        pendingAction = a
    }

    private fun deliverAction() {
        val a = pendingAction ?: return
        if (!pageReady || !unlocked) return
        pendingAction = null
        web.evaluateJavascript("window.vdAction && window.vdAction(${JSONObject.quote(a)})", null)
    }

    override fun onStart() {
        super.onStart()
        DiaryWidget.updateAll(this)
        val skip = skipLockOnce
        skipLockOnce = false
        if (stoppedAt > 0 && !skip && unlocked && lockEnabled() && System.currentTimeMillis() - stoppedAt > 30_000) lock()
        else if (stoppedAt > 0 && pageReady) web.evaluateJavascript("window.vdResume && window.vdResume()", null)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            stoppedAt = System.currentTimeMillis()
            if (wantListen) { stopListen(); js("vdSpeech", "state", "off") }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); web.saveState(outState)
    }

    override fun onDestroy() {
        unmute()
        recog?.destroy()
        super.onDestroy()
    }

    // ───────────────────────── 지문 잠금 ─────────────────────────
    private fun lockEnabled() = prefs.getBoolean("lock", false)

    private fun applySecure() {
        // 잠금을 켜면 최근 앱 화면에서 일기 내용이 보이지 않게 가림
        if (lockEnabled()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun lock() {
        unlocked = false
        lockView.visibility = View.VISIBLE
        web.visibility = View.INVISIBLE
        lockMsg.text = "지문으로 열어 주세요"
        ui.post { askUnlock() }
    }

    private fun askUnlock() {
        authenticate("음성일기장 열기", {
            unlocked = true
            lockView.visibility = View.GONE
            web.visibility = View.VISIBLE
            deliverAction()
            if (pageReady) web.evaluateJavascript("window.vdResume && window.vdResume()", null)
        }, { msg -> lockMsg.text = if (msg.isBlank()) "다시 열려면 아래 버튼을 누르세요" else "$msg\n다시 열려면 아래 버튼을 누르세요" })
    }

    private fun authenticate(title: String, ok: () -> Unit, fail: (String) -> Unit) {
        try {
            val b = BiometricPrompt.Builder(this).setTitle(title).setSubtitle("지문(또는 화면 잠금)으로 확인")
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            } else if (Build.VERSION.SDK_INT == 29) {
                @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
            } else {
                b.setNegativeButton("취소", mainExecutor) { _, _ -> authShowing = false; fail("") }
            }
            authShowing = true
            b.build().authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { authShowing = false; ok() }
                override fun onAuthenticationError(code: Int, msg: CharSequence?) { authShowing = false; fail(msg?.toString() ?: "") }
            })
        } catch (e: Exception) {
            authShowing = false
            fail("이 휴대폰에서 지문 확인을 쓸 수 없어요")
        }
    }

    // ───────────────────────── 음성 받아쓰기 ─────────────────────────
    private fun requestListen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginListen()
        else runOnUiThread { skipLockOnce = true; askMic.launch(Manifest.permission.RECORD_AUDIO) }
    }

    private fun beginListen() {
        runOnUiThread {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) { calibrating = false; js("vdSpeech", "error", "unavailable"); return@runOnUiThread }
            wantListen = true
            errorsInRow = 0
            mute()
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            js("vdSpeech", "state", "on")
            listenOnce()
        }
    }

    private fun recognizerIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ko-KR")
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)

    private fun listenOnce() {
        if (!wantListen) return
        try {
            val r = recog ?: SpeechRecognizer.createSpeechRecognizer(this).also { recog = it; it.setRecognitionListener(listener) }
            r.startListening(recognizerIntent())
        } catch (e: Exception) {
            recog?.destroy(); recog = null
            if (++errorsInRow > 4) fail("err") else restart(400)
        }
    }

    private val relisten = Runnable { listenOnce() }
    private fun restart(delay: Long = 120) { ui.removeCallbacks(relisten); if (wantListen) ui.postDelayed(relisten, delay) }

    private fun fail(code: String) {
        wantListen = false; calibrating = false
        afterStop()
        js("vdSpeech", "error", code)
    }

    private fun afterStop() {
        unmute()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun stopListen() {
        wantListen = false
        ui.removeCallbacks(relisten)
        try { recog?.stopListening() } catch (e: Exception) { }
        afterStop()
        // 마지막 문장이 도착할 시간을 주고 정리
        ui.postDelayed({ if (!wantListen) { try { recog?.destroy() } catch (e: Exception) { }; recog = null } }, 2500)
    }

    /** 말하는 동안 소리 크기(상위 절반 평균) — 휴대폰에 가까운 내 목소리는 크고, 주변 사람·TV 소리는 작다 */
    private fun speechLevel(): Float {
        if (rmsSpeech.size < 3) return -1f
        val s = rmsSpeech.sortedDescending()
        val top = s.take(maxOf(1, s.size / 2))
        return top.average().toFloat()
    }

    private fun noiseFloor(): Float = if (rmsPre.isEmpty()) 0f else rmsPre.average().toFloat()

    /** 주변 소리 거르기: 등록한 내 목소리 크기에 못 미치거나, 주변 소음과 구별이 안 되는 말소리는 버린다 */
    private fun passesGate(level: Float, conf: Float): Boolean {
        val factor = when (gateMode) { "off" -> return true; "strong" -> 0.8f; else -> 0.6f }
        if (conf in 0.001f..0.3f) return false
        if (level < 0f) return true // 이 음성 엔진이 크기를 알려 주지 않으면 거르지 않음
        val ref = if (voiceLevel > 0f) voiceLevel else 6f
        if (level < ref * factor) return false
        if (level - noiseFloor() < (if (gateMode == "strong") 3f else 1.5f)) return false
        return true
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) { rmsPre.clear(); rmsSpeech.clear(); inSpeech = false }
        override fun onBeginningOfSpeech() { inSpeech = true }
        override fun onRmsChanged(v: Float) {
            if (inSpeech) rmsSpeech.add(v) else { rmsPre.add(v); if (rmsPre.size > 60) rmsPre.removeAt(0) }
            val now = System.currentTimeMillis()
            if (now - lastLevelSent > 90) { lastLevelSent = now; js("vdSpeech", "level", v.toString()) }
        }
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() { inSpeech = false }
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(p: Bundle?) {
            val t = p?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
            if (t.isNotBlank()) js("vdSpeech", "partial", t)
        }
        override fun onResults(b: Bundle?) {
            errorsInRow = 0
            val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            val conf = b?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull() ?: -1f
            val level = speechLevel()
            if (calibrating) {
                calibrating = false; wantListen = false; afterStop()
                val lv = if (level > 0f && t.isNotEmpty()) level else 0f
                if (lv > 0f) { voiceLevel = lv; prefs.edit().putFloat("voice", lv).apply() }
                js("vdSpeech", "calib", lv.toString(), t)
                js("vdSpeech", "state", "off")
                return
            }
            if (t.isNotEmpty()) {
                if (passesGate(level, conf)) js("vdSpeech", "final", t)
                else { js("vdSpeech", "partial", ""); js("vdSpeech", "dropped", t) }
            }
            if (wantListen) restart() else js("vdSpeech", "state", "off")
        }
        override fun onError(e: Int) {
            when (e) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { fail("perm"); return }
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (calibrating) { calibrating = false; wantListen = false; afterStop(); js("vdSpeech", "calib", "0", ""); js("vdSpeech", "state", "off"); return }
                    js("vdSpeech", "partial", ""); restart(); return
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                    if (!wantListen) { js("vdSpeech", "state", "off"); return }
                    try { recog?.destroy() } catch (x: Exception) { }
                    recog = null
                    if (++errorsInRow > 5) fail("busy") else restart(400)
                    return
                }
                else -> {
                    if (!wantListen) { js("vdSpeech", "state", "off"); return }
                    if (++errorsInRow > 4) fail(if (e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) "인터넷 연결을 확인해 주세요" else "코드 $e")
                    else restart(500)
                }
            }
        }
    }

    // 인식을 다시 시작할 때마다 나는 '띵' 소리를 받아쓰는 동안만 끔
    private fun mute() {
        if (muted) return
        try {
            val am = getSystemService(AudioManager::class.java)
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_MUTE, 0)
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_MUTE, 0)
            muted = true
        } catch (e: Exception) { }
    }

    private fun unmute() {
        if (!muted) return
        try {
            val am = getSystemService(AudioManager::class.java)
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_UNMUTE, 0)
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_UNMUTE, 0)
        } catch (e: Exception) { }
        muted = false
    }

    // ───────────────────────── 위치 ─────────────────────────
    private fun hasLoc() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun locJs(l: Location?, err: String?) {
        if (l != null) js("vdLocation", l.latitude, l.longitude, null) else js("vdLocation", null, null, err ?: "no location")
    }

    @SuppressLint("MissingPermission")
    private fun fetchLocation() {
        runOnUiThread {
            try {
                val lm = getSystemService(LocationManager::class.java)
                val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter {
                    try { lm.isProviderEnabled(it) } catch (e: Exception) { false }
                }
                if (providers.isEmpty()) { locJs(null, "위치(GPS)가 꺼져 있어요"); return@runOnUiThread }
                val last = (providers + LocationManager.PASSIVE_PROVIDER).mapNotNull {
                    try { lm.getLastKnownLocation(it) } catch (e: Exception) { null }
                }.maxByOrNull { it.time }
                if (last != null && System.currentTimeMillis() - last.time < 10 * 60_000) { locJs(last, null); return@runOnUiThread }
                var done = false
                val give = { l: Location? -> if (!done) { done = true; locJs(l ?: last, if (l == null && last == null) "no location" else null) } }
                ui.postDelayed({ give(null) }, 15_000)
                if (Build.VERSION.SDK_INT >= 30) {
                    lm.getCurrentLocation(providers[0], null, mainExecutor) { l -> give(l) }
                } else {
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(providers[0], object : LocationListener {
                        override fun onLocationChanged(l: Location) { give(l) }
                        @Deprecated("old") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                        override fun onProviderEnabled(p: String) {}
                        override fun onProviderDisabled(p: String) {}
                    }, Looper.getMainLooper())
                }
            } catch (e: Exception) { locJs(null, e.message) }
        }
    }

    // ───────────────────────── JS 연결 ─────────────────────────
    private fun js(fn: String, vararg args: Any?) {
        val a = args.joinToString(",") {
            when (it) {
                null -> "null"
                is Number -> it.toString()
                is Boolean -> it.toString()
                else -> JSONObject.quote(it.toString())
            }
        }
        runOnUiThread { if (pageReady) web.evaluateJavascript("window.$fn && window.$fn($a)", null) }
    }

    inner class Bridge {
        @JavascriptInterface fun startListen() { calibrating = false; requestListen() }
        @JavascriptInterface fun calibrate() { calibrating = true; requestListen() }
        @JavascriptInterface fun stopListen() { runOnUiThread { calibrating = false; this@MainActivity.stopListen() } }

        @JavascriptInterface fun setGate(mode: String, level: Double) {
            gateMode = mode
            if (level > 0) voiceLevel = level.toFloat()
            prefs.edit().putString("gate", mode).putFloat("voice", voiceLevel).apply()
        }

        @JavascriptInterface fun getLocation() {
            if (hasLoc()) fetchLocation()
            else runOnUiThread { skipLockOnce = true; askLoc.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
        }

        @JavascriptInterface fun lockEnabled(): Boolean = this@MainActivity.lockEnabled()

        @JavascriptInterface fun setLock(on: Boolean) {
            runOnUiThread {
                authenticate(if (on) "지문 잠금 켜기" else "지문 잠금 끄기", {
                    prefs.edit().putBoolean("lock", on).apply()
                    applySecure()
                    js("vdLockChanged", on, if (on) "지문 잠금을 켰어요. 다음에 열 때부터 지문을 확인해요" else "지문 잠금을 껐어요")
                }, { msg -> js("vdLockChanged", lockEnabled(), if (msg.isBlank()) "취소했어요" else msg) })
            }
        }

        @JavascriptInterface fun setToday(count: Int, streak: Int) {
            val today = DiaryWidget.todayKey()
            prefs.edit().putString("day", today).putInt("count", count).putInt("streak", streak).apply()
            DiaryWidget.updateAll(this@MainActivity)
        }

        @JavascriptInterface fun saveFile(name: String, text: String) {
            try {
                val bytes = text.toByteArray(Charsets.UTF_8)
                if (Build.VERSION.SDK_INT >= 29) {
                    val v = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, "application/json")
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/음성일기장")
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw Exception("no uri")
                    contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
                    toast("다운로드/음성일기장 폴더에 저장했어요")
                } else {
                    val dir = File(getExternalFilesDir(null), "backup").apply { mkdirs() }
                    File(dir, name).writeBytes(bytes)
                    toast("앱 폴더(backup)에 저장했어요")
                }
            } catch (e: Exception) { toast("저장하지 못했어요") }
        }
    }

    private fun toast(m: String) = runOnUiThread { Toast.makeText(this, m, Toast.LENGTH_LONG).show() }
}
