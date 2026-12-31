package com.siwhan.speedkart

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject

/** 스피드 카트 — 게임은 assets 안의 웹 화면이 맡고, 여기서는 휴대폰 기능만 맡는다. */
class MainActivity : Activity() {
    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        web = WebView(this)
        web.setBackgroundColor(Color.rgb(20, 38, 77))
        web.isVerticalScrollBarEnabled = false
        web.isHorizontalScrollBarEnabled = false
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true               // 기록 저장
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.settings.textZoom = 100                         // 휴대폰 글자 크기를 키워도 화면이 깨지지 않게
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = loader.shouldInterceptRequest(r.url)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true   // 다른 곳으로 옮겨 가지 않음
            // 그림 처리가 멈추면 앱이 꺼지지 않고 화면만 다시 연다
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { recreate(); return true }
        }
        web.addJavascriptInterface(Bridge(), "Droid")
        setContentView(web)
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    /** 위아래 막대를 숨기고 화면 전체를 쓴다 */
    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(on: Boolean) {
        super.onWindowFocusChanged(on)
        if (on) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    override fun onPause() { js("window.phoneSleep&&phoneSleep(true)"); web.onPause(); super.onPause() }
    override fun onResume() { super.onResume(); web.onResume(); js("window.phoneSleep&&phoneSleep(false)") }
    override fun onDestroy() { web.destroy(); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("window.goBack?goBack():false") { if (it != "true") finish() }
    }

    private fun js(code: String) { if (!isDestroyed) web.evaluateJavascript(code, null) }

    inner class Bridge {
        @JavascriptInterface fun info(): String = JSONObject()
            .put("ver", packageManager.getPackageInfo(packageName, 0).versionName)
            .put("phone", Build.MODEL + " · 안드로이드 " + Build.VERSION.RELEASE)
            .put("web", WebView.getCurrentWebViewPackage()?.versionName ?: "모름")
            .put("canBio", canBio()).toString()
        @JavascriptInterface fun keepOn(on: Boolean) = runOnUiThread {
            if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        @JavascriptInterface fun share(t: String) = runOnUiThread {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t.take(50000)), "점검 기록 공유"))
        }
        @JavascriptInterface fun bio() = runOnUiThread { askBio() }
    }

    private fun canBio(): Boolean = when {
        Build.VERSION.SDK_INT >= 30 -> getSystemService(BiometricManager::class.java).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        Build.VERSION.SDK_INT == 29 -> @Suppress("DEPRECATION") (getSystemService(BiometricManager::class.java).canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS)
        else -> false
    }

    /** 지문이 안 되면 화면의 비밀번호 칸을 그대로 쓴다 */
    private fun askBio() {
        BiometricPrompt.Builder(this).setTitle("개발자 화면").setSubtitle("지문으로 들어갑니다")
            .setNegativeButton("비밀번호로", mainExecutor) { _, _ -> }.build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) { js("onBio()") }
            })
    }
}
