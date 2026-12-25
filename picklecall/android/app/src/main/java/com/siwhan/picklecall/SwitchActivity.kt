package com.siwhan.picklecall

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * '네비게이션' 아이콘. "하이 빅스비, 네비게이션 켜줘"로 열린다.
 * 안드로이드는 화면에 보이는 앱에서만 마이크를 새로 켤 수 있어, 작은 안내를 띄우고 첫 질문이 시작되면 스스로 닫힌다
 */
class SwitchActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private var done = false
    private var title: TextView? = null
    private var sub: TextView? = null
    /** 누가 열었는지 (기록용) */
    private val by get() = try { referrer?.host?.let { h -> if ("launcher" in h) " · 아이콘을 눌러" else " · ${h.substringAfterLast('.')}에서" } ?: "" } catch (_: Exception) { "" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        draw()
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); h.removeCallbacksAndMessages(null); done = false; draw() }

    override fun onResume() {
        super.onResume()
        if (done) return
        done = true
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, MainActivity::class.java)); finish(); return   // 마이크 허용부터
        }
        if (NavTalk.busy) { finish(); return }
        if (!NavTalk.start(this, "네비게이션으로 시작$by")) {
            Actions.failBeep(applicationContext, force = true)
            Prefs(this).log("nav", "내비 대화를 시작하지 못했어요$by", null, false)
            say("시작하지 못했어요", "피클 호출을 열어 주세요"); h.postDelayed({ finish() }, 3000); return
        }
        val from = System.currentTimeMillis()
        h.postDelayed(object : Runnable {
            override fun run() {
                if (NavTalk.asked || System.currentTimeMillis() - from > 12000) {
                    if (NavTalk.busy) say("어디로 갈까요?", "그만두려면 “취소”라고 말해요")
                    h.postDelayed({ finish() }, 2500)
                } else h.postDelayed(this, 200)
            }
        }, 200)
    }

    private fun say(a: String, b: String) { title?.text = a; sub?.text = b }

    private fun draw() {
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val dp = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding((28 * dp).toInt(), (8 * dp).toInt(), (28 * dp).toInt(), (22 * dp).toInt())
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 26 * dp }
        }
        card.addView(ImageView(this).apply { setImageResource(R.drawable.ic_nav) }, LinearLayout.LayoutParams((132 * dp).toInt(), (132 * dp).toInt()))
        card.addView(TextView(this).apply {
            title = this; text = "내비를 준비하고 있어요"
            textSize = 19f; setTextColor(Color.parseColor("#17211B")); gravity = Gravity.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            sub = this; text = "잠시만 기다려 주세요"
            textSize = 14f; setTextColor(Color.parseColor("#5F6B63")); gravity = Gravity.CENTER; setPadding(0, (6 * dp).toInt(), 0, 0)
        })
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#B30E1A14")) }
        root.addView(card, FrameLayout.LayoutParams((minOf(300f, resources.displayMetrics.widthPixels / dp - 24f) * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        setContentView(root)
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
