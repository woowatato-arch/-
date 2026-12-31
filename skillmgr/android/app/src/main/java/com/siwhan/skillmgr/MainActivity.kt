package com.siwhan.skillmgr

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader

/**
 * 스킬 관리 — 화면은 전부 웹앱(assets/index.html).
 * 이 래퍼는 지문 확인(개발자 화면), 글 복사, Claude 앱 열기, 바깥 링크 열기, 뒤로 가기만 맡는다.
 */
class MainActivity : Activity() {
    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFFF6F1EA.toInt()
        window.navigationBarColor = 0xFFFFFFFF.toInt()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web = WebView(this)
        web.setBackgroundColor(0xFFF6F1EA.toInt())
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true   // 로그인·임시 저장(localStorage)
        web.settings.textZoom = 100
        web.addJavascriptInterface(Bridge(), "SM")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) =
                loader.shouldInterceptRequest(r.url)

            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (r.url.host == "appassets.androidplatform.net") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (_: Exception) { }
                return true
            }
        }
        setContentView(web)
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); web.saveState(outState)
    }

    private fun devResult(ok: Boolean) = runOnUiThread {
        web.evaluateJavascript("window.onDevAuth&&window.onDevAuth($ok)", null)
    }

    /** 지문으로 개발자 화면 열기 — 실패·'비밀번호로'를 누르면 웹앱이 비밀번호 화면을 띄운다 */
    private fun askFinger() {
        val ex = mainExecutor
        val b = BiometricPrompt.Builder(this)
            .setTitle("개발자 화면").setSubtitle("지문으로 확인해 주세요")
            .setNegativeButton("비밀번호로", ex) { _, _ -> devResult(false) }
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        b.build().authenticate(CancellationSignal(), ex, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) { devResult(true) }
            override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                if (code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) return
                devResult(false)
            }
        })
    }

    inner class Bridge {
        /** 지문이 등록돼 있어 쓸 수 있는지 */
        @JavascriptInterface fun canBio(): Boolean = try {
            if (Build.VERSION.SDK_INT >= 30) getSystemService(BiometricManager::class.java)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
            else if (Build.VERSION.SDK_INT >= 29) @Suppress("DEPRECATION") getSystemService(BiometricManager::class.java)
                .canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
            else false
        } catch (_: Exception) { false }

        @JavascriptInterface fun authBio() = runOnUiThread { askFinger() }

        /** Claude 앱을 문장이 채워진 채로 연다. 앱이 없으면 claude.ai 새 대화를 연다 */
        @JavascriptInterface fun openClaude(text: String): Boolean {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                .setPackage("com.anthropic.claude").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try { startActivity(send); true } catch (_: Exception) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/new?q=" + Uri.encode(text))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
                } catch (_: Exception) { false }
            }
        }

        @JavascriptInterface fun copy(text: String) = runOnUiThread {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("스킬 관리", text))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("window.smBack?String(window.smBack()):'false'") { r ->
            if (r != "\"true\"") {
                if (web.canGoBack()) web.goBack() else finish()
            }
        }
    }
}
