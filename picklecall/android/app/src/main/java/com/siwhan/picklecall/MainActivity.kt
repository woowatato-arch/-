package com.siwhan.picklecall

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var p: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFFF4F7F3.toInt()
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        p = Prefs(this)
        autoPickTarget()
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Bridge(), "PK")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) =
                loader.shouldInterceptRequest(r.url)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (r.url.host == "appassets.androidplatform.net") return false
                return try { startActivity(Intent(Intent.ACTION_VIEW, r.url)); true } catch (e: Exception) { true }
            }
        }
        setContentView(web)
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
        ListenService.ui = { o -> runOnUiThread { push(o) } }
        autoStart(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); autoStart(intent) }

    /** '멈췄어요' 알림을 눌러 들어오면 바로 다시 듣기 시작 */
    private fun autoStart(i: Intent?) {
        if (i?.getBooleanExtra("autostart", false) == true && has(Manifest.permission.RECORD_AUDIO))
            ListenService.send(this, ListenService.ACT_START)
    }

    private fun push(o: JSONObject) {
        web.evaluateJavascript("window.onNative&&window.onNative($o)", null)
    }

    override fun onResume() {
        Fold.start(applicationContext)
        super.onResume()
        // 설정 화면(접근성 등)에서 돌아오면 상태를 새로 그린다
        if (::web.isInitialized) push(JSONObject().put("type", "refresh"))
    }

    override fun onDestroy() {
        ListenService.ui = null
        super.onDestroy()
    }

    /** 뒤로 가기: 하위 화면이면 첫 화면으로, 첫 화면이면 앱 닫기 */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("(window.goBack&&goBack())?'1':'0'") { r ->
            if (r?.contains("1") != true) {
                @Suppress("DEPRECATION")
                super.onBackPressed()
            }
        }
    }

    override fun onRequestPermissionsResult(rc: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(rc, perms, res)
        push(JSONObject().put("type", "refresh"))
    }

    /** 처음에는 설치된 '피클' 앱을 찾아 자동으로 고른다 */
    private fun autoPickTarget() {
        if (p.targetPkg.isNotEmpty()) return
        apps().firstOrNull { (l, _) -> l.contains("피클") || l.contains("pickle", true) }?.let { (l, pk) ->
            p.targetPkg = pk; p.targetLabel = l
        }
    }

    private fun apps(): List<Pair<String, String>> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(i, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .filter { it.second != packageName }
            .distinctBy { it.second }
            .sortedBy { it.first }
    }

    private fun has(perm: String) = checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    inner class Bridge {
        @JavascriptInterface
        fun getState(): String {
            val pm = getSystemService(PowerManager::class.java)
            val perms = JSONObject()
                .put("mic", has(Manifest.permission.RECORD_AUDIO))
                .put("notif", Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS))
                .put("access", TapService.enabled(this@MainActivity))
                .put("overlay", Settings.canDrawOverlays(this@MainActivity))
                .put("battery", pm.isIgnoringBatteryOptimizations(packageName))
                .put("fullscreen", Build.VERSION.SDK_INT < 34 ||
                    getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent())
            return JSONObject()
                .put("name", p.name).put("callWord", p.callWord).put("tapTexts", p.tapTexts)
                .put("targetPkg", p.targetPkg).put("targetLabel", p.targetLabel)
                .put("targetOk", p.targetPkg.isNotEmpty() && packageManager.getLaunchIntentForPackage(p.targetPkg) != null)
                .put("threshold", p.threshold.toDouble()).put("beep", p.beep).put("saver", p.saver)
                .put("cmdWait", p.cmdWaitSec).put("beepVol", p.beepVol).put("beepBoost", p.beepBoost)
                .put("noiseStrong", p.noiseStrong).put("nearDb", p.nearDb.toDouble())
                .put("startOnly", p.startOnly).put("learn", p.learn)
                .put("tapLearned", p.tapLearned).put("tapDesc", p.tapDesc)
                .put("micLearned", p.btn("mic").learned).put("micDesc", p.btn("mic").desc)
                .put("endLearned", p.btn("end").learned).put("endDesc", p.btn("end").desc)
                .put("hangupListen", p.hangupListen).put("inCall", ListenService.callOn).put("micBlocked", ListenService.micBlocked)
                .put("beepRoute", p.beepRoute).put("earName", Actions.earDevice(this@MainActivity)?.productName?.toString() ?: "")
                .put("unlockMode", p.unlockMode).put("faceLight", p.faceLight)
                .put("cameraOk", has(Manifest.permission.CAMERA))
                .put("faceTest", p.faceTestResult.ifEmpty { "{}" }.let { try { JSONObject(it) } catch (_: Exception) { JSONObject() } })
                .put("bioReady", try {
                    if (android.os.Build.VERSION.SDK_INT >= 30) getSystemService(android.hardware.biometrics.BiometricManager::class.java)
                        .canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK) == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS
                    else true
                } catch (_: Throwable) { true })
                .put("deviceSecure", getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true)
                .put("geminiOn", p.geminiOn).put("geminiHasKey", p.geminiKey.isNotBlank())
                .put("geminiToday", p.geminiToday).put("geminiError", Gemini.lastError).put("geminiModel", Gemini.MODEL)
                .put("spkLearned", p.btn("spk").learned).put("spkDesc", p.btn("spk").desc)
                .put("place", p.place).put("places", p.places()).put("calibrating", ListenService.calibrating)
                .put("voices", p.voiceVecs.size).put("nameVariants", JSONArray(p.nameVariants))
                .put("running", ListenService.alive && p.wantRunning)
                .put("ready", ListenService.ready).put("enrolling", ListenService.enrolling)
                .put("perms", perms).put("log", p.logJson())
                .toString()
        }

        @JavascriptInterface
        fun setConfig(json: String) {
            val o = JSONObject(json)
            if (o.has("name")) {
                val n = o.getString("name").trim()
                if (n.isNotEmpty() && n != p.name) { p.name = n; p.nameVariants = emptyList(); p.callVariants = emptyList() }
            }
            if (o.has("callWord")) o.getString("callWord").trim().let { if (it.isNotEmpty()) p.callWord = it }
            if (o.has("tapTexts")) o.getString("tapTexts").trim().let { if (it.isNotEmpty()) p.tapTexts = it }
            if (o.has("threshold")) p.threshold = o.getDouble("threshold").toFloat()
            if (o.has("beep")) p.beep = o.getBoolean("beep")
            if (o.has("cmdWait")) p.cmdWaitSec = o.getInt("cmdWait")
            if (o.has("beepVol")) p.beepVol = o.getInt("beepVol")
            if (o.has("beepBoost")) p.beepBoost = o.getInt("beepBoost")
            if (o.has("hangupListen")) p.hangupListen = o.getBoolean("hangupListen")
            if (o.has("unlockMode")) p.unlockMode = o.getString("unlockMode")
            if (o.has("beepRoute")) p.beepRoute = o.getString("beepRoute")
            if (o.has("faceLight")) p.faceLight = o.getBoolean("faceLight")
            if (o.has("geminiOn")) p.geminiOn = o.getBoolean("geminiOn")
            if (o.has("saver")) p.saver = o.getBoolean("saver")
            if (o.has("noiseStrong")) p.noiseStrong = o.getBoolean("noiseStrong")
            if (o.has("nearDb")) p.nearDb = o.getDouble("nearDb").toFloat()
            if (o.has("startOnly")) p.startOnly = o.getBoolean("startOnly")
            if (o.has("learn")) p.learn = o.getBoolean("learn")
            if (o.has("targetPkg")) { p.targetPkg = o.getString("targetPkg"); p.targetLabel = o.optString("targetLabel") }
        }

        /** 설정 화면에서 호출음 미리 듣기 */
        @JavascriptInterface fun testBeep() { Actions.wakeBeep(this@MainActivity, force = true) }

        @JavascriptInterface
        fun listApps(): String {
            val a = JSONArray()
            apps().forEach { (l, pk) -> a.put(JSONObject().put("l", l).put("p", pk)) }
            return a.toString()
        }

        @JavascriptInterface fun requestMic() = runOnUiThread {
            val list = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
            requestPermissions(list.toTypedArray(), 1)
        }
        @JavascriptInterface fun openAccess() = runOnUiThread {
            // 가능하면 '피클 호출 - 버튼 자동 누르기' 설정 화면을 바로 연다
            val me = android.content.ComponentName(this@MainActivity, TapService::class.java).flattenToString()
            try {
                if (Build.VERSION.SDK_INT < 33) throw Exception()
                startActivity(Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                    .putExtra(Intent.EXTRA_COMPONENT_NAME, me))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        @JavascriptInterface fun openOverlay() = runOnUiThread {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        @JavascriptInterface fun openFullScreen() = runOnUiThread {
            try {
                startActivity(Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
        /** 호출 때 얼굴 확인용 카메라 권한 */
        @JavascriptInterface fun requestCamera() = runOnUiThread {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 31)
        }
        /** 얼굴 인식 설정 (보안 설정 화면) */
        @JavascriptInterface fun openFaceSettings() = runOnUiThread {
            try { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        @JavascriptInterface fun openBattery() = runOnUiThread {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        @JavascriptInterface fun start(): Boolean {
            if (!has(Manifest.permission.RECORD_AUDIO)) return false
            ListenService.send(this@MainActivity, ListenService.ACT_START); return true
        }
        @JavascriptInterface fun stop() { ListenService.send(this@MainActivity, ListenService.ACT_STOP) }

        @JavascriptInterface fun enrollBegin(): Boolean {
            if (!has(Manifest.permission.RECORD_AUDIO)) return false
            ListenService.send(this@MainActivity, ListenService.ACT_ENROLL); return true
        }
        @JavascriptInterface fun enrollCancel() { ListenService.send(this@MainActivity, ListenService.ACT_ENROLL_END) }

        /** kinds: 각 녹음이 무엇이었는지 ["name","name","call","skip",...] */
        @JavascriptInterface fun enrollSave(kindsJson: String): String {
            val kinds = JSONArray(kindsJson)
            val samples = synchronized(ListenService.enrollSamples) { ListenService.enrollSamples.toList() }
            val nameVars = mutableListOf<String>(); val callVars = mutableListOf<String>()
            val vecs = mutableListOf<FloatArray>()
            samples.forEachIndexed { i, (text, vec) ->
                when (kinds.optString(i, "skip")) {
                    "name" -> { nameVars += Match.norm(text); vec?.let { vecs += it } }
                    "call" -> {
                        val (a, b) = Match.splitCall(text, p.callWord)
                        if (a.isNotEmpty()) nameVars += a
                        if (b.isNotEmpty()) callVars += b
                        vec?.let { vecs += it }
                    }
                }
            }
            if (vecs.isNotEmpty()) p.voiceVecs = vecs
            p.nameVariants = nameVars.filter { it.isNotEmpty() }.distinct()
            p.callVariants = callVars.filter { it.isNotEmpty() }.distinct()
            ListenService.send(this@MainActivity, ListenService.ACT_ENROLL_END)
            return JSONObject().put("voices", vecs.size).put("names", JSONArray(p.nameVariants)).toString()
        }

        @JavascriptInterface fun test(kind: String) = runOnUiThread {
            p.log(kind, "테스트 버튼", null, true)
            Actions.fire(this@MainActivity, kind)
        }
        /** 화면을 끄고 확인할 수 있게 몇 초 뒤에 실행 */
        @JavascriptInterface fun testLater(kind: String, sec: Int) {
            val wl = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "picklecall:test")
            wl.acquire((sec + 5) * 1000L)
            android.os.Handler(mainLooper).postDelayed({
                p.log(kind, "꺼진 화면 테스트", null, true)
                Actions.fire(applicationContext, kind)
            }, sec * 1000L)
        }
        /** 얼굴 인식 테스트: 화면을 끄면 10초 뒤 화면을 켜고, 얼굴로 잠금이 풀리기까지 걸린 시간을 잰다 */
        @JavascriptInterface fun faceTest() {
            val wl = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "picklecall:facetest")
            wl.acquire(20000)
            p.faceTestResult = JSONObject().put("pending", true).put("t", System.currentTimeMillis()).toString()
            android.os.Handler(mainLooper).postDelayed({
                Actions.fire(applicationContext, "open", faceTest = true)
            }, 10000)
        }
        @JavascriptInterface fun clearLog() { p.clearLog() }

        /** 이름 후보: 예상 점수와 직접 시험 결과 */
        @JavascriptInterface fun nameCandidates(): String {
            val tr = p.trials()
            val names = (listOf(p.name) + Engine.CANDIDATES + tr.keys().asSequence().toList()).distinct()
            val a = JSONArray()
            names.forEach { n ->
                a.put(JSONObject().put("name", n).put("score", Engine.nameScore(this@MainActivity, n))
                    .put("trial", tr.optString(n, "")))
            }
            return a.toString()
        }
        @JavascriptInterface fun nameScore(n: String): Int = Engine.nameScore(this@MainActivity, n)
        @JavascriptInterface fun trialBegin(n: String): Boolean {
            if (!has(Manifest.permission.RECORD_AUDIO)) return false
            ListenService.send(this@MainActivity, ListenService.ACT_TRIAL, n); return true
        }
        @JavascriptInterface fun trialEnd(n: String, ok: Int, total: Int) {
            if (total > 0) p.saveTrial(n, ok, total)
            ListenService.send(this@MainActivity, ListenService.ACT_TRIAL_END)
        }

        // ---------- 제미나이 ----------
        /** 키 저장 (빈 값이면 지움). 키는 화면으로 다시 보내지 않는다 */
        @JavascriptInterface fun setGeminiKey(key: String) { p.geminiKey = key }
        /** 키 시험: 결과는 {type:'gemtest', msg} 로 알려 준다 */
        @JavascriptInterface fun geminiTest() {
            val k = p.geminiKey
            if (k.isBlank()) { ListenService.emit(JSONObject().put("type", "gemtest").put("msg", "키를 먼저 넣어 주세요")); return }
            Thread {
                val r = Gemini.testKey(k)
                ListenService.emit(JSONObject().put("type", "gemtest").put("msg", r))
            }.start()
        }

        // ---------- 장소별 인식값 ----------
        @JavascriptInterface fun calibBegin(): Boolean {
            if (!has(Manifest.permission.RECORD_AUDIO)) return false
            ListenService.send(this@MainActivity, ListenService.ACT_CALIB); return true
        }
        @JavascriptInterface fun calibCancel() { ListenService.send(this@MainActivity, ListenService.ACT_CALIB_END) }
        @JavascriptInterface fun noiseNow(): Int = ListenService.noiseDb.toInt()
        /**
         * 테스트 결과로 이 장소에 맞는 값을 정해 저장하고 바로 적용한다
         * - 목소리 일치 기준: 내가 부른 것 중 가장 낮은 일치값보다 조금 아래
         * - 가까운 목소리만: 내가 부른 소리 중 가장 작은 것보다 3dB 아래 (3dB 단위)
         * - 소음 제거 강하게: 주변이 시끄럽거나(−52dB 이상) 절반 넘게 못 알아들었으면 켬
         */
        @JavascriptInterface fun calibSave(place: String): String {
            val name = place.trim().ifEmpty { "이름 없는 장소" }
            val s = synchronized(ListenService.calibSamples) { ListenService.calibSamples.toList() }
            ListenService.send(this@MainActivity, ListenService.ACT_CALIB_END)
            if (s.isEmpty()) return JSONObject().put("ok", false).toString()
            val hits = s.count { it.first }
            val scores = s.filter { it.first }.mapNotNull { it.second }
            val snrs = s.filter { it.first }.map { it.third }.ifEmpty { s.map { it.third } }
            val noise = ListenService.noiseDb
            var th = p.threshold
            if (scores.size >= 2 && p.threshold > 0f) {
                th = (Math.round((scores.minOf { it } - 0.07f) * 20) / 20f).coerceIn(0.2f, 0.65f)
            }
            val near = ((((snrs.minOf { it } - 3) / 3).toInt()) * 3).coerceIn(0, 18).toFloat()
            val strong = noise > -52 || hits * 2 < s.size
            val o = JSONObject().put("th", th.toDouble()).put("near", near.toDouble()).put("strong", strong)
                .put("noise", noise.toInt()).put("hits", hits).put("total", s.size).put("t", System.currentTimeMillis())
            p.savePlace(name, o)
            p.usePlace(name)
            p.log("open", "장소 ‘$name’ 인식값 저장: 알아들음 $hits/${s.size} · 일치 기준 ${(th * 100).toInt()}% · 가까움 ${near.toInt()}dB · 소음 제거 ${if (strong) "강하게" else "보통"}", null, true)
            return o.put("ok", true).put("name", name).toString()
        }
        @JavascriptInterface fun placeUse(name: String): Boolean = p.usePlace(name)
        @JavascriptInterface fun placeDelete(name: String) { p.removePlace(name) }

        /** 통화 버튼 알려주기: 피클을 열고, 사용자가 누르는 버튼을 기억 */
        @JavascriptInterface fun teachTap(which: String): Boolean {
            if (!TapService.teach(this@MainActivity, p.targetPkg, which)) return false
            // 끊기 버튼: 먼저 통화를 걸고, 통화 화면이 뜨면 안내
            if (which == "end" || which == "spk") { runOnUiThread { Actions.fire(this@MainActivity, "call") }; return true }
            runOnUiThread {
                packageManager.getLaunchIntentForPackage(p.targetPkg)?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(it)
                }
            }
            return true
        }
        @JavascriptInterface fun clearTap(which: String) {
            if (which == "mic" || which == "end" || which == "spk") p.setBtn(which, Prefs.Btn("", "", -1f, -1f)) else p.clearTap()
        }
        /** '앱 정보' 화면: ⋮ › 제한된 설정 허용 */
        @JavascriptInterface fun openAppInfo() = runOnUiThread {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }
}
