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
        Bus.ui = { o -> runOnUiThread { push(o) } }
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
        Bus.ui = null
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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(rc, res, data)
        if (rc != 20) return
        p.log("call", if (redirOn()) "빅스비 전화를 피클 통화로 바꾸는 권한을 받았어요" else "빅스비 전화를 바꾸는 권한이 아직 없어요", null, redirOn())
        push(JSONObject().put("type", "refresh"))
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
                    .putExtra(android.provider.ContactsContract.Intents.Insert.NAME, if (spk) "스피커" else "피클")
                    .putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, if (spk) Dial.SPK else Dial.CALL))
            } catch (_: Exception) {}
        }

        @JavascriptInterface
        fun getState(): String {
            val pm = getSystemService(PowerManager::class.java)
            val perms = JSONObject()
                .put("mic", has(Manifest.permission.RECORD_AUDIO) && (Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS)))
                .put("access", TapService.enabled(this@MainActivity))
                .put("overlay", Settings.canDrawOverlays(this@MainActivity))
                .put("battery", pm.isIgnoringBatteryOptimizations(packageName))
                .put("fullscreen", Build.VERSION.SDK_INT < 34 ||
                    getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent())
            return JSONObject()
                .put("version", try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Exception) { "" })
                .put("targetPkg", p.targetPkg).put("targetLabel", p.targetLabel)
                .put("targetOk", p.targetPkg.isNotEmpty() && packageManager.getLaunchIntentForPackage(p.targetPkg) != null)
                .put("beep", p.beep).put("beepVol", p.beepVol)
                .put("tapLearned", p.btn.learned).put("tapDesc", p.btn.desc)
                .put("geminiHasKey", p.geminiKey.isNotBlank()).put("geminiToday", p.geminiToday)
                .put("geminiError", Gemini.lastError).put("geminiModel", Gemini.MODEL)
                .put("nav", Nav.state(this@MainActivity, p)).put("redirCan", redirCan()).put("redirOn", redirOn())
                .put("perms", perms).put("log", p.logJson())
                .toString()
        }

        @JavascriptInterface
        fun setConfig(json: String) {
            val o = JSONObject(json)
            if (o.has("beep")) p.beep = o.getBoolean("beep")
            if (o.has("beepVol")) p.beepVol = o.getInt("beepVol")
            if (o.has("navApp")) p.navApp = o.getString("navApp")
            if (o.has("navConfirm")) p.navConfirm = o.getBoolean("navConfirm")
            if (o.has("navAutoTap")) p.navAutoTap = o.getBoolean("navAutoTap")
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
                .put("빅스비 전화", if (redirOn()) "켜짐" else "꺼짐").put("소리 모드", mode)
                .put("피클 통화 화면", when (TapService.targetInCall(p.targetPkg)) { true -> "예"; false -> "아니요"; null -> "알 수 없음(자동 누르기 꺼짐)" })
                .put("경첩 각도", if (Fold.angle >= 0) "${Fold.angle.toInt()}°" else "알 수 없음")
                .put("접힘", if (Fold.folded(this@MainActivity)) "접힘" else "펼침").put("커버 화면 번호", Fold.coverId(this@MainActivity)?.toString() ?: "없음")
                .put("버튼 자동 누르기", if (TapService.enabled(this@MainActivity)) "켜짐" else "꺼짐")
                .put("이어폰", if (Actions.earDevice(this@MainActivity) != null) "연결됨" else "없음")
                .put("정확한 알람", if (alarm) "허용" else "막힘")
                .put("다른 앱 위에 표시", if (Settings.canDrawOverlays(this@MainActivity)) "허용" else "막힘")
                .put("내비", Nav.current(this@MainActivity, p).let { a -> "${a.label} · ${if (!Nav.installed(this@MainActivity, a)) "설치 안 됨" else if (!Nav.ready(p, a)) "키 필요" else "사용 가능"}" })
                .put("내비 키", "카카오 앱 ${if (p.kakaoNative.isNotBlank()) "있음" else "없음"} · 카카오 검색 ${if (p.kakaoRest.isNotBlank()) "있음" else "없음"} · 고덕 ${if (p.amapKey.isNotBlank()) "있음" else "없음"}")
                .put("장소 찾기 문제", Nav.lastError.ifEmpty { "없음" })
                .put("대상 앱", p.targetPkg.ifEmpty { "없음" })
                .put("제미나이", "${Gemini.MODEL} · 오늘 ${p.geminiToday}회 · ${if (p.geminiKey.isNotEmpty()) "키 있음" else "키 없음"}")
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

        // ---------- 제미나이 ----------
        /** 키 저장 (빈 값이면 지움). 키는 화면으로 다시 보내지 않는다 */
        @JavascriptInterface fun setGeminiKey(key: String) { p.geminiKey = key }
        /** 키 시험: 결과는 {type:'gemtest', msg} 로 알려 준다 */
        @JavascriptInterface fun geminiTest() {
            val k = p.geminiKey
            if (k.isBlank()) { Bus.emit(JSONObject().put("type", "gemtest").put("msg", "키를 먼저 넣어 주세요")); return }
            Thread {
                val r = Gemini.testKey(k)
                Bus.emit(JSONObject().put("type", "gemtest").put("msg", r))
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
                Bus.emit(JSONObject().put("type", "keycheck").put("rows", org.json.JSONArray().apply {
                    rows.forEach { put(JSONObject().put("ok", it.first).put("text", it.second)) } }))
            }.start()
        }
        /** 말로 시험: 바로 "어디로 갈까요?"부터 시작 */
        @JavascriptInterface fun navTalk(): Boolean =
            has(Manifest.permission.RECORD_AUDIO) && (NavTalk.busy || NavTalk.start(this@MainActivity, "앱에서 시작"))
        /** 글자로 시험: 적은 목적지를 찾아 바로 내비를 연다. 결과는 {type:'navtest', msg} */
        @JavascriptInterface fun navGo(text: String) {
            Thread {
                val a = Nav.current(this@MainActivity, p)
                val d = Nav.resolve(this@MainActivity, p, a, text.trim(), null)
                val msg = if (d == null) "장소를 못 찾았어요" + (if (Nav.lastError.isNotEmpty()) " (${Nav.lastError})" else "") else "${d.name} · ${a.label} 여는 중"
                p.log("nav", "글자 시험: ${if (d != null) "${a.label} 열기" else msg}", null, d != null)
                Bus.emit(JSONObject().put("type", "navtest").put("msg", msg))
                if (d != null) { p.navPlace = d.json(); runOnUiThread { Actions.fire(this@MainActivity, "nav") } }
            }.start()
        }

        /** 통화 버튼 알려주기: 피클을 열고, 사용자가 누르는 버튼을 기억 */
        @JavascriptInterface fun teachTap(): Boolean {
            if (!TapService.teach(this@MainActivity, p.targetPkg)) return false
            runOnUiThread {
                packageManager.getLaunchIntentForPackage(p.targetPkg)?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(it)
                }
            }
            return true
        }
        @JavascriptInterface fun clearTap() { p.btn = Prefs.Btn("", "", -1f, -1f) }
        /** '앱 정보' 화면: ⋮ › 제한된 설정 허용 */
        @JavascriptInterface fun openAppInfo() = runOnUiThread {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }
}
