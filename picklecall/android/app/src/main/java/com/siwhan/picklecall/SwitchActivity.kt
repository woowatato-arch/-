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
 * 안드로이드는 화면에 보이는 앱에서만 마이크 서비스를 새로 켤 수 있어, 작은 안내를 띄우고 켜지면 스스로 닫힌다.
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
        // 이미 켜져 있는데 또 눌렀으면 안 들려서일 수 있다 → 그동안 들은 것을 남기고 마이크를 새로 연다
        val info = if (on && was) {
            val ago = System.currentTimeMillis() - ListenService.lastSegAt
            " · 그동안 들은 말소리 ${ListenService.segCount}번" + (if (ListenService.lastSegAt > 0) "(마지막 ${ago / 1000}초 전)" else "") +
                " · 지금 소리 ${ListenService.levelNow.toInt()}dB · 마이크를 새로 열어요"
        } else ""
        if (on) { ListenService.segCount = 0; if (was && !ListenService.callOn && !ListenService.pendingOpen) { ListenService.hearing = false; ListenService.refresh = true } }
        val ok = try { ListenService.send(this, if (on) ListenService.ACT_START else ListenService.ACT_STOP); true } catch (_: Exception) { false }
        p.log("mic", (if (on) "초록이로 듣기를 켰어요" else "분홍이로 듣기를 껐어요") + (if (!ok) " · 실패" else if (was == on) " · 이미 ${if (on) "켜져" else "꺼져"} 있었어요$info" else ""), null, ok)
        ListenService.emit(JSONObject().put("type", "log"))
        if (!on) { buzz(); h.postDelayed({ finish() }, 1500); return }
        if (!ok) { say("켜지 못했어요", "피클 호출을 열어 듣기 시작을 눌러 주세요"); h.postDelayed({ finish() }, 4000); return }
        waitReady()
    }

    /**
     * 실제로 듣기 시작할 때까지 안내를 띄워 두고, 그때 띵동으로 알린다.
     * (2026-12-24: 1.5초 만에 닫혀서, 처음 켤 때 켜졌는지 알 수 없었다. 처음에는 음성 준비에 10초쯤 걸린다)
     */
    private fun waitReady() {
        val from = System.currentTimeMillis()
        h.postDelayed(object : Runnable {
            override fun run() {
                val t = System.currentTimeMillis() - from
                if (ListenService.alive && ListenService.hearing && Engine.ready) {
                    say("이제 불러 주세요", "“${Prefs(this@SwitchActivity).name}”")
                    Actions.wakeBeep(applicationContext, force = true)
                    Prefs(this@SwitchActivity).log("mic", "듣기 준비 끝 · ${t / 100 / 10.0}초", null, true)
                    ListenService.emit(JSONObject().put("type", "log"))
                    h.postDelayed({ finish() }, 1800)
                } else if (t > 25000) {
                    Actions.failBeep(applicationContext, force = true)
                    say("아직 켜지지 않았어요", "피클 호출을 열어 확인해 주세요")
                    Prefs(this@SwitchActivity).log("mic", "25초가 지나도 듣기가 시작되지 않았어요 · 서비스 ${ListenService.alive} · 음성 준비 ${Engine.ready} · 마이크 ${ListenService.hearing}", null, false)
                    h.postDelayed({ finish() }, 4000)
                } else h.postDelayed(this, 200)
            }
        }, 200)
    }

    private fun buzz() = try {
        @Suppress("DEPRECATION")
        getSystemService(android.os.Vibrator::class.java)?.vibrate(android.os.VibrationEffect.createOneShot(70, 200)) ?: Unit
    } catch (_: Exception) {}

    private var title: TextView? = null
    private var sub: TextView? = null
    private fun say(a: String, b: String) { title?.text = a; sub?.text = b }

    private fun draw() {
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val dp = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding((28 * dp).toInt(), (8 * dp).toInt(), (28 * dp).toInt(), (22 * dp).toInt())
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 26 * dp }
        }
        card.addView(ImageView(this).apply { setImageResource(if (on) R.drawable.ic_on else R.drawable.ic_off) }, LinearLayout.LayoutParams((132 * dp).toInt(), (132 * dp).toInt()))
        card.addView(TextView(this).apply {
            title = this; text = if (on) "듣기를 켜는 중이에요" else "듣기를 껐어요"
            textSize = 19f; setTextColor(Color.parseColor("#17211B")); gravity = Gravity.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            sub = this; text = if (on) "처음에는 10초쯤 걸려요. 띵동 소리를 기다려 주세요" else "다시 켜려면 초록이를 불러요"
            textSize = 14f; setTextColor(Color.parseColor("#5F6B63")); gravity = Gravity.CENTER; setPadding(0, (6 * dp).toInt(), 0, 0)
        })
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#B30E1A14")) }
        root.addView(card, FrameLayout.LayoutParams((minOf(300f, resources.displayMetrics.widthPixels / dp - 24f) * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        setContentView(root)
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
