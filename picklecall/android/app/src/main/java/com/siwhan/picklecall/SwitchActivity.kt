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
import org.json.JSONObject

/**
 * 듣기 켜기(초록이)·끄기(분홍이) 아이콘. "하이 빅스비, 초록이 실행해줘"로도 열 수 있다.
 * 안드로이드는 화면에 보이는 앱에서만 마이크 서비스를 새로 켤 수 있어, 작은 안내를 1.5초 띄우고 스스로 닫힌다.
 * 이름에 '피클'·'듣기'를 넣지 않는다 (2026-12-24 시험: '피클'은 피클 앱이 열리고, '듣기'는 음악이 재생됨)
 */
class SwitchActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private var done = false
    private val on get() = intent?.component?.className?.endsWith("SwitchOff") != true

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
        if (on && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, MainActivity::class.java)); finish(); return   // 마이크 허용부터
        }
        val p = Prefs(this)
        val was = ListenService.alive && p.wantRunning
        val ok = try { ListenService.send(this, if (on) ListenService.ACT_START else ListenService.ACT_STOP); true } catch (_: Exception) { false }
        p.log("mic", (if (on) "초록이로 듣기를 켰어요" else "분홍이로 듣기를 껐어요") + (if (!ok) " · 실패" else if (was == on) " · 이미 ${if (on) "켜져" else "꺼져"} 있었어요" else ""), null, ok)
        ListenService.emit(JSONObject().put("type", "log"))
        if (on && ok) beepWhenReady(applicationContext)
        h.postDelayed({ finish() }, 1500)
    }

    /** 실제로 듣기 시작하면 띵동으로 알린다 (처음 켤 때는 음성 모델 준비에 10초쯤 걸린다) */
    private fun beepWhenReady(app: android.content.Context) {
        val from = System.currentTimeMillis(); val m = Handler(Looper.getMainLooper())
        m.postDelayed(object : Runnable {
            override fun run() {
                if (ListenService.alive && ListenService.ready && Engine.ready) Actions.wakeBeep(app)
                else if (System.currentTimeMillis() - from < 25000) m.postDelayed(this, 300)
            }
        }, 900)
    }

    private fun draw() {
        val dp = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding((28 * dp).toInt(), (8 * dp).toInt(), (28 * dp).toInt(), (22 * dp).toInt())
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 26 * dp }
        }
        card.addView(ImageView(this).apply { setImageResource(if (on) R.drawable.ic_on else R.drawable.ic_off) }, LinearLayout.LayoutParams((132 * dp).toInt(), (132 * dp).toInt()))
        card.addView(TextView(this).apply {
            text = if (on) "듣기를 켜요" else "듣기를 껐어요"
            textSize = 19f; setTextColor(Color.parseColor("#17211B")); gravity = Gravity.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            text = if (on) "띵동 소리가 나면 불러 주세요" else "다시 켜려면 초록이를 불러요"
            textSize = 14f; setTextColor(Color.parseColor("#5F6B63")); gravity = Gravity.CENTER; setPadding(0, (6 * dp).toInt(), 0, 0)
        })
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#B30E1A14")) }
        root.addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        setContentView(root)
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
