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
        window.statusBarColor = 0xFFF3F5F4.toInt()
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
        web.webChromeClient = android.webkit.WebChromeClient()   // 이게 없으면 확인 창(지울까요?)이 뜨지 않고 항상 취소가 된다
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

    /** 개발자 화면 잠금이 풀린 상태인지 (앱을 나가면 다시 잠김) */
    @Volatile private var devOpen = false

    /** 설정 화면·공유 창에 잠깐 다녀오는 건 괜찮고, 앱을 1분 넘게 떠나 있었으면 다시 잠근다 */
    private var stoppedAt = 0L
    override fun onStop() { super.onStop(); stoppedAt = System.currentTimeMillis() }
    override fun onStart() {
        super.onStart()
        if (devOpen && stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > 60_000) {
            devOpen = false
            if (::web.isInitialized) push(JSONObject().put("type", "devLocked"))
        }
    }

    /** 지문으로 개발자 화면 열기 */
    private fun askFinger() {
        if (Build.VERSION.SDK_INT < 28) { push(JSONObject().put("type", "devAuth").put("ok", false).put("msg", "이 휴대폰은 지문 확인을 지원하지 않아요")); return }
        val ex = mainExecutor
        val b = android.hardware.biometrics.BiometricPrompt.Builder(this)
            .setTitle("개발자 화면").setSubtitle("지문으로 확인해 주세요")
            .setNegativeButton("비밀번호로", ex) { _, _ -> push(JSONObject().put("type", "devAuth").put("ok", false).put("msg", "")) }
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG)
        b.build().authenticate(android.os.CancellationSignal(), ex, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) {
                devOpen = true; push(JSONObject().put("type", "devAuth").put("ok", true))
            }
            override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                if (code == android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                    code == android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_CANCELED) return
                push(JSONObject().put("type", "devAuth").put("ok", false).put("msg", msg?.toString() ?: "지문 확인 실패"))
            }
        })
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

    // ---------- 빅스비 전화 (연락처 '피클') ----------
    private fun redirCan() = Build.VERSION.SDK_INT >= 29 &&
        getSystemService(android.app.role.RoleManager::class.java)?.isRoleAvailable(android.app.role.RoleManager.ROLE_CALL_REDIRECTION) == true
    private fun redirOn() = Build.VERSION.SDK_INT >= 29 &&
        getSystemService(android.app.role.RoleManager::class.java)?.isRoleHeld(android.app.role.RoleManager.ROLE_CALL_REDIRECTION) == true

    // ---------- 보관과 되돌리기 ----------
    private var keepOut: ByteArray? = null
    private var keepIn: ByteArray? = null
    private fun keep(what: String, ok: Boolean, msg: String) = runOnUiThread { push(JSONObject().put("type", "keep").put("what", what).put("ok", ok).put("msg", msg)) }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(rc, res, data)
        if (rc == 20) {
            p.log("call", if (redirOn()) "연락처 ‘피클’ 전화를 피클 통화로 바꾸는 권한을 받았어요" else "연락처 ‘피클’ 전화를 바꾸는 권한이 아직 없어요", null, redirOn())
            push(JSONObject().put("type", "refresh")); return
        }
        val uri = data?.data
        if (rc == 21) {
            val b = keepOut; keepOut = null
            if (res != RESULT_OK || uri == null) return
            Thread {
                val ok = try { contentResolver.openOutputStream(uri, "w")!!.use { it.write(b!!) }; true } catch (_: Exception) { false }
                p.log("open", if (ok) "보관 파일을 만들었어요 (${b!!.size / 1024}KB)" else "보관 파일을 저장하지 못했어요", null, ok)
                keep("save", ok, if (ok) "보관 파일을 저장했어요" else "저장하지 못했어요. 다시 해 주세요")
            }.start()
        }
        if (rc == 22 && res == RESULT_OK && uri != null) Thread {
            val b = try { contentResolver.openInputStream(uri)!!.use { s ->
                val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(65536)
                while (out.size() <= Backup.MAX_SIZE) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                out.toByteArray() } } catch (_: Exception) { null }
            if (b == null || b.size > Backup.MAX_SIZE || !Backup.isOurs(b)) keep("pick", false, "피클 호출의 보관 파일이 아니에요")
            else { keepIn = b; keep("pick", true, "") }
        }.start()
    }

    inner class Bridge {
        @JavascriptInterface fun redirAsk() = runOnUiThread {
            if (redirCan()) try {
                @Suppress("DEPRECATION")
                startActivityForResult(getSystemService(android.app.role.RoleManager::class.java).createRequestRoleIntent(android.app.role.RoleManager.ROLE_CALL_REDIRECTION), 20)
            } catch (_: Exception) { openDefaults() }
        }
        /** 휴대폰의 '기본 앱' 화면 (권한을 거두는 곳) */
        @JavascriptInterface fun openDefaults() = runOnUiThread {
            try { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) } catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        /** 연락처 앱의 '새 연락처' 화면을 이름과 번호를 채워서 연다. 저장은 사용자가 누른다 (연락처 권한 없음) */
        @JavascriptInterface fun addContact(spk: Boolean) = runOnUiThread {
            try {
                startActivity(Intent(Intent.ACTION_INSERT).setType(android.provider.ContactsContract.Contacts.CONTENT_TYPE)
                    .putExtra(android.provider.ContactsContract.Intents.Insert.NAME, if (spk) "피클스피커" else "피클")
                    .putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, if (spk) Match.NUM_SPK else Match.NUM_CALL))
            } catch (_: Exception) {}
        }

        /** 보관 파일 만들기: 비밀번호로 잠근 뒤 저장할 곳을 고르게 한다 */
        @JavascriptInterface fun keepSave(pw: String) {
            if (pw.length < Backup.MIN) { keep("save", false, "비밀번호는 ${Backup.MIN}자 이상이어야 해요"); return }
            Thread {
                try {
                    keepOut = Backup.seal(p.export().toString(), pw)
                    val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.KOREA).format(java.util.Date())
                    runOnUiThread { try {
                        @Suppress("DEPRECATION")
                        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, "피클호출_보관_$day.pkcall"), 21)
                    } catch (_: Exception) { keep("save", false, "파일 화면을 열지 못했어요") } }
                } catch (_: Exception) { keep("save", false, "보관 파일을 만들지 못했어요") }
            }.start()
        }
        @JavascriptInterface fun keepPick() = runOnUiThread {
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 22)
            } catch (_: Exception) { keep("pick", false, "파일 화면을 열지 못했어요") }
        }
        @JavascriptInterface fun keepLoad(pw: String) {
            val b = keepIn ?: run { keep("load", false, "파일을 다시 골라 주세요"); return }
            Thread {
                val o = try { JSONObject(Backup.open(b, pw)) } catch (_: Exception) { null }
                if (o == null) { keep("load", false, "비밀번호가 다르거나 파일이 손상됐어요"); return@Thread }
                val was = ListenService.alive && p.wantRunning
                if (was) ListenService.send(this@MainActivity, ListenService.ACT_STOP)
                val ok = p.import(o)
                if (ok) keepIn = null
                p.log("open", if (ok) "보관 파일로 되돌렸어요 · 내 목소리 ${p.voiceVecs.size}개 · 이어폰 ${p.earNames.size}개" else "보관 파일을 되돌리지 못했어요", null, ok)
                keep("load", ok, if (ok) "되돌렸어요. 목소리 ${p.voiceVecs.size}개, 이어폰 ${p.earNames.size}개" else "내용을 읽을 수 없어 아무것도 바꾸지 않았어요")
            }.start()
        }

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
                .put("beepRoute", p.beepRoute).put("version", try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Exception) { "" }).put("earName", Actions.earDevice(this@MainActivity)?.productName?.toString() ?: "")
                .put("earMic", p.earMic).put("earOn", ListenService.earOn).put("earNames", JSONArray(p.earNames))
                .put("earMicDev", EarMic.find(this@MainActivity, p, true)?.let { EarMic.nameOf(it) } ?: "").put("earMicCan", Build.VERSION.SDK_INT >= 31)
                .put("keepOn", p.keepOn).put("keepFrom", p.keepFrom).put("keepLast", p.keepLast).put("keepNotify", p.keepNotify)
                .put("deviceSecure", getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true)
                .put("geminiOn", p.geminiOn).put("geminiHasKey", p.geminiKey.isNotBlank())
                .put("geminiToday", p.geminiToday).put("geminiError", Gemini.lastError).put("geminiModel", Gemini.MODEL)
                .put("nav", Nav.state(this@MainActivity, p))
                .put("redirCan", redirCan()).put("redirOn", redirOn())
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
            if (o.has("earMic")) p.earMic = o.getBoolean("earMic")
            if (o.has("beep")) p.beep = o.getBoolean("beep")
            if (o.has("cmdWait")) p.cmdWaitSec = o.getInt("cmdWait")
            if (o.has("beepVol")) p.beepVol = o.getInt("beepVol")
            if (o.has("beepBoost")) p.beepBoost = o.getInt("beepBoost")
            if (o.has("hangupListen")) p.hangupListen = o.getBoolean("hangupListen")
            if (o.has("keepNotify")) p.keepNotify = o.getBoolean("keepNotify")
            if (o.has("beepRoute")) p.beepRoute = o.getString("beepRoute")
            if (o.has("geminiOn")) p.geminiOn = o.getBoolean("geminiOn")
            if (o.has("navApp")) p.navApp = o.getString("navApp")
            if (o.has("navConfirm")) p.navConfirm = o.getBoolean("navConfirm")
            if (o.has("navAutoTap")) p.navAutoTap = o.getBoolean("navAutoTap")
            if (o.has("saver")) p.saver = o.getBoolean("saver")
            if (o.has("noiseStrong")) p.noiseStrong = o.getBoolean("noiseStrong")
            if (o.has("nearDb")) p.nearDb = o.getDouble("nearDb").toFloat()
            if (o.has("startOnly")) p.startOnly = o.getBoolean("startOnly")
            if (o.has("learn")) p.learn = o.getBoolean("learn")
            if (o.has("targetPkg")) { p.targetPkg = o.getString("targetPkg"); p.targetLabel = o.optString("targetLabel") }
        }

        /** 설정 화면에서 호출음 미리 듣기 */
        @JavascriptInterface fun testFail() { Actions.failBeep(this@MainActivity, force = true) }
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
        /** 휴대폰 보안 설정 화면 (잠금 해제 유지를 켜는 곳) */
        @JavascriptInterface fun openLockSettings() = runOnUiThread {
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
        /** 이어폰 마이크로 목소리 등록: 연결되면 {type:'enrollmic', ok:true} 를 보내고 그때부터 듣는다 */
        @JavascriptInterface fun enrollEarBegin(): Boolean {
            if (!has(Manifest.permission.RECORD_AUDIO)) return false
            ListenService.send(this@MainActivity, ListenService.ACT_ENROLL, "ear"); return true
        }
        @JavascriptInterface fun earForget(name: String) { p.setEarVecs(name, emptyList()) }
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
                    "voice" -> vec?.let { vecs += it }   // 글자는 틀렸지만 같은 목소리
                    "call" -> {
                        val (a, b) = Match.splitCall(text, p.callWord)
                        if (a.isNotEmpty()) nameVars += a
                        if (b.isNotEmpty()) callVars += b
                        vec?.let { vecs += it }
                    }
                }
            }
            if (ListenService.enrollEar) {
                // 이어폰 목소리는 따로 두고, 이름 발음은 휴대폰에서 배운 것에 더한다
                val n = ListenService.enrollEarName
                val saved = vecs.isNotEmpty() && n.isNotEmpty()
                if (saved) p.setEarVecs(n, vecs)
                p.log("mic", if (saved) "이어폰 목소리를 저장했어요 ($n · ${vecs.size}개) · 등록한 이어폰: ${p.earNames.joinToString(", ")}" else "이어폰 목소리를 저장하지 못했어요 (${n.ifEmpty { "이름 모름" }})", null, saved)
                p.nameVariants = (p.nameVariants + nameVars.filter { it.isNotEmpty() }).distinct().takeLast(12)
                p.callVariants = (p.callVariants + callVars.filter { it.isNotEmpty() }).distinct().takeLast(12)
            } else {
            if (vecs.isNotEmpty()) p.voiceVecs = vecs
            p.nameVariants = nameVars.filter { it.isNotEmpty() }.distinct()
            p.callVariants = callVars.filter { it.isNotEmpty() }.distinct()
            }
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
        @JavascriptInterface fun clearLog() { p.clearLog() }

        // ---------- 개발자 화면 (앱 전용 비밀번호 또는 지문) ----------
        @JavascriptInterface fun devHasPin(): Boolean = DevLock.hasPin(this@MainActivity)
        /** 비밀번호 만들기·바꾸기: 처음이거나, 이미 잠금을 푼 개발자 화면 안에서만 부른다 */
        @JavascriptInterface fun devSetPin(pin: String): Boolean {
            if (DevLock.hasPin(this@MainActivity) && !devOpen) return false
            return DevLock.setPin(this@MainActivity, pin).also { if (it) devOpen = true }
        }
        @JavascriptInterface fun devCheckPin(pin: String): String {
            val (ok, wait, left) = DevLock.check(this@MainActivity, pin)
            if (ok) devOpen = true
            return JSONObject().put("ok", ok).put("wait", wait).put("left", left).toString()
        }
        @JavascriptInterface fun devLock() { devOpen = false }
        /** 지문을 쓸 수 있는지 (지문이 등록돼 있어야 함) */
        @JavascriptInterface fun devFingerAvail(): Boolean = try {
            if (Build.VERSION.SDK_INT >= 30) getSystemService(android.hardware.biometrics.BiometricManager::class.java)
                .canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
                android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS
            else if (Build.VERSION.SDK_INT >= 29) @Suppress("DEPRECATION") getSystemService(android.hardware.biometrics.BiometricManager::class.java)
                .canAuthenticate() == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS
            else false
        } catch (_: Exception) { false }
        @JavascriptInterface fun devFinger() = runOnUiThread { askFinger() }
        /** 점검용 기기 상태 (일련번호 같은 개인 식별 정보는 넣지 않는다) */
        @JavascriptInterface fun devInfo(): String {
            if (!devOpen) return "{}"
            val am = getSystemService(android.media.AudioManager::class.java)
            val mode = when (am.mode) { android.media.AudioManager.MODE_IN_CALL -> "전화 통화"; android.media.AudioManager.MODE_IN_COMMUNICATION -> "통화 모드(앱)"; else -> "일반" }
            val alarm = Build.VERSION.SDK_INT < 31 || getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
            val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "?" }
            return JSONObject()
                .put("앱 버전", ver).put("안드로이드", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})").put("기종", Build.MODEL)
                .put("듣기", if (ListenService.alive && p.wantRunning) "켜짐" else "꺼짐").put("소리 모드", mode)
                .put("피클 통화 화면", when (TapService.targetInCall(p.targetPkg)) { true -> "예"; false -> "아니요"; null -> "알 수 없음(자동 누르기 꺼짐)" })
                .put("마이크 막힘", if (ListenService.micBlocked) "예" else "아니요")
                .put("경첩 각도", if (Fold.angle >= 0) "${Fold.angle.toInt()}°" else "알 수 없음")
                .put("접힘", if (Fold.folded(this@MainActivity)) "접힘" else "펼침").put("커버 화면 번호", Fold.coverId(this@MainActivity)?.toString() ?: "없음")
                .put("버튼 자동 누르기", if (TapService.enabled(this@MainActivity)) "켜짐" else "꺼짐")
                .put("이어폰", if (Actions.earDevice(this@MainActivity) != null) "연결됨" else "없음")
                .put("듣는 마이크", if (ListenService.earOn) "이어폰" else "휴대폰")
                .put("목소리 등록한 이어폰", p.earNames.joinToString(", ").ifEmpty { "없음" })
                .put("정확한 알람", if (alarm) "허용" else "막힘")
                .put("다른 앱 위에 표시", if (Settings.canDrawOverlays(this@MainActivity)) "허용" else "막힘")
                .put("잠금 해제 유지", if (p.keepOn) "유지 중" else "안 됨" )
                .put("지난 유지 시간", if (p.keepLast > 0) Keep.span(p.keepLast) else "기록 없음")
                .put("내비", Nav.current(this@MainActivity, p).let { a -> "${a.label} · ${if (!Nav.installed(this@MainActivity, a)) "설치 안 됨" else if (!Nav.ready(p, a)) "키 필요" else "사용 가능"}" })
                .put("내비 키", "카카오 앱 ${if (p.kakaoNative.isNotBlank()) "있음" else "없음"} · 카카오 검색 ${if (p.kakaoRest.isNotBlank()) "있음" else "없음"} · 고덕 ${if (p.amapKey.isNotBlank()) "있음" else "없음"}")
                .put("장소 찾기 문제", Nav.lastError.ifEmpty { "없음" })
                .put("대상 앱", p.targetPkg.ifEmpty { "없음" })
                .put("제미나이", "${Gemini.MODEL} · 오늘 ${p.geminiToday}회 · ${if (p.geminiOn && p.geminiKey.isNotEmpty()) "켜짐" else "꺼짐"}")
                .toString()
        }
        @JavascriptInterface fun devCopyLog(text: String) = runOnUiThread {
            if (!devOpen) return@runOnUiThread
            getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText("피클 호출 로그", text))
        }
        @JavascriptInterface fun devShareLog(text: String) = runOnUiThread {
            if (!devOpen) return@runOnUiThread
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "피클 호출 로그").putExtra(Intent.EXTRA_TEXT, text), "로그 보내기"))
        }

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

        // ---------- 내비 ----------
        /** 키 저장 (빈 값이면 지움): which = kakaoNative / kakaoRest / amap */
        @JavascriptInterface fun setNavKey(which: String, key: String) {
            when (which) { "kakaoNative" -> p.kakaoNative = key; "kakaoRest" -> p.kakaoRest = key; "amap" -> p.amapKey = key }
        }
        @JavascriptInterface fun copyText(t: String) = runOnUiThread {
            getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("피클 호출", t))
        }
        /** 카카오 키 점검: 결과는 {type:'keycheck', rows:[{ok,text}]} */
        @JavascriptInterface fun navKeyCheck() {
            Thread {
                val rows = Nav.checkKakao(this@MainActivity, p)
                rows.forEach { p.log("nav", "키 점검 · ${it.second}", null, it.first) }
                ListenService.emit(JSONObject().put("type", "keycheck").put("rows", org.json.JSONArray().apply {
                    rows.forEach { put(JSONObject().put("ok", it.first).put("text", it.second)) } }))
            }.start()
        }
        /** 말로 시험: 이름을 부르지 않고 '어디로 갈까요?'부터 시작 */
        @JavascriptInterface fun navTalk(): Boolean {
            if (!ListenService.alive || !ListenService.ready) return false
            ListenService.navRequest = true; return true
        }
        /** 글자로 시험: 적은 목적지를 찾아 바로 내비를 연다. 결과는 {type:'navtest', msg} */
        @JavascriptInterface fun navGo(text: String) {
            Thread {
                val a = Nav.current(this@MainActivity, p)
                val d = Nav.resolve(this@MainActivity, p, a, text.trim(), null)
                val msg = if (d == null) "장소를 못 찾았어요" + (if (Nav.lastError.isNotEmpty()) " (${Nav.lastError})" else "") else "${d.name} · ${a.label} 여는 중"
                p.log("nav", "글자 시험: ${if (d != null) "${a.label} 열기" else msg}", null, d != null)
                ListenService.emit(JSONObject().put("type", "navtest").put("msg", msg))
                if (d != null) { p.navPlace = d.json(); runOnUiThread { Actions.fire(this@MainActivity, "nav") } }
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
