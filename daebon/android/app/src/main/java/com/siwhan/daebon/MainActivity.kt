package com.siwhan.daebon

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * 시환이의 대본노트 — 화면은 assets/index.html, 여기서는 휴대폰 기능만 맡는다.
 * 제미나이 열쇠는 화면(웹) 쪽에 넘기지 않고, 연결할 때 여기서만 붙인다.
 */
class MainActivity : Activity() {
    private lateinit var web: WebView
    private var shared: String? = null
    private var ready = false
    private var pendingFile: String? = null
    @Volatile private var devOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFFFFFFFF.toInt()
        window.navigationBarColor = 0xFFFFFFFF.toInt()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = loader.shouldInterceptRequest(r.url)
            // 앱 화면 말고는 어디로도 옮겨 가지 않는다
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.host != "appassets.androidplatform.net"
            override fun onPageFinished(v: WebView, url: String) { ready = true }
        }
        web.addJavascriptInterface(Bridge(), "Droid")
        setContentView(web)
        if (savedInstanceState == null) take(intent)
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
        if (ready && shared != null) js("onShared()")
    }

    private fun take(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) shared = i.getStringExtra(Intent.EXTRA_TEXT)?.take(2000)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("window.goBack?goBack():false") { if (it != "true") finish() }
    }

    override fun onDestroy() {
        pulling?.stop = true; stopPlay()
        calls.values.forEach { c -> c.stop = true; thread { c.conn?.disconnect() } }
        web.destroy()
        super.onDestroy()
    }

    private fun js(code: String) = runOnUiThread { if (!isDestroyed) web.evaluateJavascript(code, null) }
    private fun tell(kind: String, rid: String, a: Any, b: String? = null) =
        js("fromPhone('$kind',${JSONObject.quote(rid)},${if (a is Int) a.toString() else JSONObject.quote(a.toString())},${JSONObject.quote(b ?: "")})")

    // ---------- 파일로 저장 ----------
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 8) { data?.data?.takeIf { res == RESULT_OK }?.let { pull(it) }; return }
        if (req == 9) { data?.data?.takeIf { res == RESULT_OK }?.let { saveAudio(it) }; return }
        if (req != 7) return
        val text = pendingFile; pendingFile = null
        val uri = data?.data
        if (res != RESULT_OK || uri == null || text == null) return
        val ok = try {
            contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }; true
        } catch (e: Exception) { false }
        js("onSaved($ok)")
    }

    // ---------- 영상 파일에서 음성 꺼내기 ----------
    @Volatile private var audio: AudioPull.Result? = null
    private var audioName = "음성"
    private var pulling: AudioPull.Job? = null
    private var player: MediaPlayer? = null
    private fun audioTell(o: JSONObject) = js("onAudio($o)")

    private fun pull(uri: Uri) {
        if (pulling != null) return
        stopPlay()
        val name = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) { null } ?: "영상"
        val job = AudioPull.Job(); pulling = job; audio = null
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        audioTell(JSONObject().put("st", "run").put("name", name).put("pct", 0))
        thread {
            val r = AudioPull.pull(this, uri, File(cacheDir, "audio"), job) { p -> audioTell(JSONObject().put("st", "run").put("name", name).put("pct", p)) }
            runOnUiThread {
                pulling = null
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val o = JSONObject().put("mime", r.mime)
                if (r.file != null) {
                    audio = r; audioName = name.substringBeforeLast('.').ifBlank { "음성" } + "." + r.ext
                    o.put("st", "done").put("name", audioName).put("sec", r.sec).put("size", r.file.length())
                } else if (r.why == "stop") o.put("st", "stop") else o.put("st", "err").put("why", r.why)
                audioTell(o)
            }
        }
    }
    private fun saveAudio(uri: Uri) {
        val f = audio?.file ?: return
        thread {
            val ok = try { contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }; true } catch (e: Exception) { false }
            audioTell(JSONObject().put("st", "saved").put("ok", ok))
        }
    }
    private fun stopPlay() { player?.release(); player = null }
    override fun onStop() {
        super.onStop()
        if (player != null) { stopPlay(); audioTell(JSONObject().put("st", "played")) }
    }

    // ---------- 인터넷 연결 ----------
    private class Call { @Volatile var conn: HttpURLConnection? = null; @Volatile var stop = false }
    private val calls = ConcurrentHashMap<String, Call>()

    private fun secret() = getSharedPreferences("secret", Context.MODE_PRIVATE)
    private val logFile by lazy { AtomicFile(File(filesDir, "log.json")) }
    private val noteDir by lazy { File(filesDir, "notes").apply { mkdirs() } }
    private fun noteFile(id: String) = if (Regex("^[A-Za-z0-9_-]{1,40}$").matches(id)) AtomicFile(File(noteDir, "$id.json")) else null
    private fun write(f: AtomicFile, s: String): Boolean {
        val o = try { f.startWrite() } catch (e: Exception) { return false }
        return try { o.write(s.toByteArray(Charsets.UTF_8)); f.finishWrite(o); true } catch (e: Exception) { f.failWrite(o); false }
    }

    inner class Bridge {
        @JavascriptInterface fun info(): String {
            val cm = getSystemService(ConnectivityManager::class.java)
            val on = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            return JSONObject().put("ver", packageManager.getPackageInfo(packageName, 0).versionName)
                .put("phone", Build.MODEL + " · 안드로이드 " + Build.VERSION.RELEASE)
                .put("hasKey", !secret().getString("key", "").isNullOrEmpty())
                .put("hasPin", DevLock.hasPin(this@MainActivity)).put("canBio", canBio()).put("online", on).toString()
        }
        @JavascriptInterface fun setKey(k: String) { secret().edit().putString("key", k.trim()).apply() }

        /** 제미나이에 묻고 답 조각이 올 때마다 화면으로 보낸다. 끝: 200=정상, 0=끊김, -2=멈춤, 그 밖=오류 번호 */
        @JavascriptInterface fun ask(rid: String, model: String, body: String) {
            val key = secret().getString("key", "") ?: ""
            if (!Regex("^[a-z0-9.-]{3,60}$").matches(model)) return tell("end", rid, 404)
            if (key.isEmpty()) return tell("end", rid, 401)
            val call = Call(); calls[rid] = call
            thread {
                var code = 0; var err = ""
                try {
                    val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse").openConnection() as HttpURLConnection
                    call.conn = c
                    c.requestMethod = "POST"; c.doOutput = true
                    c.connectTimeout = 15000; c.readTimeout = 600000   // 긴 영상은 첫 답까지 몇 분 걸린다
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    c.setRequestProperty("x-goog-api-key", key)
                    if (!call.stop) {
                        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val rc = c.responseCode
                        if (rc == 200) {
                            c.inputStream.bufferedReader(Charsets.UTF_8).useLines { ls ->
                                for (l in ls) { if (call.stop) break; if (l.startsWith("data:")) tell("line", rid, l.substring(5).trim()) }
                            }
                        } else err = c.errorStream?.bufferedReader()?.use { it.readText() }?.take(2000) ?: ""
                        code = rc
                    }
                } catch (e: Exception) { code = 0 } finally { call.conn?.disconnect(); calls.remove(rid) }
                tell("end", rid, if (call.stop) -2 else code, err)
            }
        }
        @JavascriptInterface fun cancel(rid: String) { calls[rid]?.let { c -> c.stop = true; thread { c.conn?.disconnect() } } }

        /** 영상 제목과 채널 이름 (유튜브가 공개로 제공하는 주소) */
        @JavascriptInterface fun title(rid: String, vid: String) {
            if (!Regex("^[A-Za-z0-9_-]{11}$").matches(vid)) return tell("end", rid, 400)
            thread {
                var code = 0; var out = ""
                try {
                    val c = URL("https://www.youtube.com/oembed?format=json&url=" + Uri.encode("https://www.youtube.com/watch?v=$vid")).openConnection() as HttpURLConnection
                    c.connectTimeout = 10000; c.readTimeout = 10000
                    val rc = c.responseCode
                    if (rc == 200) out = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    code = rc; c.disconnect()
                } catch (e: Exception) { code = 0 }
                tell("end", rid, code, out)
            }
        }

        // ---------- 보관함 ----------
        @JavascriptInterface fun notes(): String {
            val a = JSONArray()
            noteDir.listFiles { f -> f.name.endsWith(".json") }?.forEach { f ->
                try { a.put(JSONObject(String(AtomicFile(f).readFully(), Charsets.UTF_8))) } catch (e: Exception) { }
            }
            return a.toString()
        }
        @JavascriptInterface fun noteSave(id: String, json: String): Boolean = noteFile(id)?.let { write(it, json) } ?: false
        @JavascriptInterface fun noteDelete(id: String): Boolean { val f = noteFile(id) ?: return false; f.delete(); return !f.baseFile.exists() }

        // ---------- 내보내기 ----------
        @JavascriptInterface fun copy(t: String) = runOnUiThread {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("대본", t))
        }
        @JavascriptInterface fun paste(): String =
            getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString()?.take(2000) ?: ""
        @JavascriptInterface fun share(title: String, t: String) = runOnUiThread {
            // 아주 긴 글은 공유로 넘길 수 없다 (안드로이드 제한)
            if (t.length > 150000) { js("toast('대본이 너무 길어 공유할 수 없습니다. 파일 저장을 써 주세요.')"); return@runOnUiThread }
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, t), "대본 공유"))
        }
        @JavascriptInterface fun saveFile(name: String, t: String) = runOnUiThread {
            pendingFile = t
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE, name), 7)
            } catch (e: Exception) { pendingFile = null; js("onSaved(false)") }
        }
        @JavascriptInterface fun open(url: String) = runOnUiThread {
            if (url == "https://www.youtube.com/audiolibrary" || url == "https://studio.youtube.com/") {
                // 유튜브 앱이 가로채지 않게 인터넷 앱으로 연다
                try { startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER).setData(Uri.parse(url))) }
                catch (e: Exception) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { js("toast('열 수 있는 앱이 없습니다.')") } }
            } else if (url.startsWith("https://www.youtube.com/") || url.startsWith("https://aistudio.google.com/"))
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { js("toast('열 수 있는 앱이 없습니다.')") }
        }
        /** 유튜브 뮤직 앱을 열고, 없으면 인터넷 화면으로 연다 */
        @JavascriptInterface fun openMusic() = runOnUiThread {
            try {
                startActivity(packageManager.getLaunchIntentForPackage("com.google.android.apps.youtube.music")
                    ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/")))
            } catch (e: Exception) { js("toast('유튜브 뮤직을 열지 못했습니다.')") }
        }
        @JavascriptInterface fun keepOn(on: Boolean) = runOnUiThread {
            if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        @JavascriptInterface fun takeShared(): String { val s = shared ?: ""; shared = null; return s }

        // ---------- 음성 ----------
        @JavascriptInterface fun audioPick() = runOnUiThread {
            if (pulling == null) try {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"), 8)
            } catch (e: Exception) { js("toast('파일을 고르는 화면을 열지 못했습니다.')") }
        }
        @JavascriptInterface fun audioStop() = runOnUiThread { pulling?.stop = true }
        @JavascriptInterface fun audioSave() = runOnUiThread {
            val a = audio
            if (a != null) try {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(a.fileType).putExtra(Intent.EXTRA_TITLE, audioName), 9)
            } catch (e: Exception) { audioTell(JSONObject().put("st", "saved").put("ok", false)) }
        }
        @JavascriptInterface fun audioPlay(on: Boolean) = runOnUiThread {
            stopPlay()
            val f = audio?.file
            if (on && f != null) try {
                player = MediaPlayer().apply {
                    setDataSource(f.path); setOnCompletionListener { stopPlay(); audioTell(JSONObject().put("st", "played")) }
                    prepare(); start()
                }
            } catch (e: Exception) { stopPlay(); audioTell(JSONObject().put("st", "played")); js("toast('들어 볼 수 없는 파일입니다.')") }
        }

        // ---------- 개발자 화면 ----------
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
        @JavascriptInterface @Synchronized fun log(kind: String, text: String, ok: Boolean) {
            val old = readLog()
            val out = JSONArray().put(JSONObject().put("t", System.currentTimeMillis()).put("k", kind.take(40)).put("x", text.take(400)).put("ok", ok))
            for (i in 0 until minOf(old.length(), 199)) out.put(old.get(i))
            write(logFile, out.toString())
        }
        @JavascriptInterface fun logs(): String = if (devOpen) readLog().toString() else "[]"
        @JavascriptInterface fun clearLogs() { if (devOpen) logFile.delete() }
    }
    private fun readLog() = try { JSONArray(String(logFile.readFully(), Charsets.UTF_8)) } catch (e: Exception) { JSONArray() }

    private fun canBio(): Boolean = when {
        Build.VERSION.SDK_INT >= 30 -> getSystemService(BiometricManager::class.java).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        Build.VERSION.SDK_INT == 29 -> @Suppress("DEPRECATION") (getSystemService(BiometricManager::class.java).canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS)
        else -> false
    }

    private fun askBio() {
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
}
