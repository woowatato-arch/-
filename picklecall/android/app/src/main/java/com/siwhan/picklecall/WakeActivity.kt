package com.siwhan.picklecall

import android.app.Activity
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 화면이 꺼져 있거나 잠겨 있어도: 화면을 켜고 잠금 화면 위에 안내 카드를 띄운 뒤,
 * 잠금이 풀리면(얼굴·지문·Smart Lock) 바로 대상 앱(피클)을 연다.
 */
class WakeActivity : Activity() {
    private lateinit var msg: TextView
    private lateinit var retry: Button
    private val h = Handler(Looper.getMainLooper())
    private var opened = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getSystemService(NotificationManager::class.java)?.cancel(Actions.NOTI_ID)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildUi()
        h.postDelayed({ if (!opened) finish() }, 30000)
        // 얼굴 인식: 화면이 켜지고 인식이 시작될 틈을 준 뒤 요청 / 그냥 해제: 바로 요청
        h.postDelayed({ unlockAndGo() }, if (Prefs(this).unlockMode == "face") 350L else 0L)
        watchUnlock()
    }

    /** 얼굴 인식 등으로 잠금이 풀리는 순간을 0.25초마다 확인해서 바로 연다 (해제 요청 결과를 기다리지 않음) */
    private fun watchUnlock() {
        val km = getSystemService(KeyguardManager::class.java) ?: return
        h.postDelayed(object : Runnable {
            override fun run() {
                if (opened) return
                if (!km.isKeyguardLocked) { go(); return }
                h.postDelayed(this, 250)
            }
        }, 250)
    }

    private var retried = false

    private fun buildUi() {
        val p = Prefs(this)
        val call = intent.getBooleanExtra("call", false)
        val dp = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((24 * dp).toInt(), (26 * dp).toInt(), (24 * dp).toInt(), (20 * dp).toInt())
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 26 * dp }
        }
        val title = TextView(this).apply {
            text = "${p.targetLabel.ifEmpty { "앱" }} " + when (intent.getStringExtra("kind")) {
                "hangup" -> "통화 끊기"; "micOn" -> "녹음 켜기"; "micOff" -> "녹음 끄기"
                else -> if (call) "통화하기" else "여는 중" }
            textSize = 21f; setTextColor(Color.parseColor("#17211B")); gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        msg = TextView(this).apply {
            text = "잠금을 풀면 바로 열려요"
            textSize = 15f; setTextColor(Color.parseColor("#5F6B63")); gravity = Gravity.CENTER
            setPadding(0, (8 * dp).toInt(), 0, (14 * dp).toInt())
        }
        retry = Button(this).apply {
            text = "잠금 풀기"; visibility = android.view.View.GONE
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(Color.parseColor("#1F9D62")); cornerRadius = 14 * dp }
            setOnClickListener { unlockAndGo() }
        }
        val close = TextView(this).apply {
            text = "닫기"; textSize = 14f; setTextColor(Color.parseColor("#9AA59E"))
            setPadding((16 * dp).toInt(), (12 * dp).toInt(), (16 * dp).toInt(), 0)
            setOnClickListener { finish() }
        }
        card.addView(title); card.addView(msg); card.addView(retry); card.addView(close)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#B30E1A14")) }
        root.addView(card, FrameLayout.LayoutParams((300 * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        setContentView(root)
    }

    private fun unlockAndGo() {
        retry.visibility = android.view.View.GONE
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) {
            msg.text = when {
                Prefs(this).unlockMode == "face" -> "얼굴을 보여 주세요 · 잠금이 풀리면 바로 열려요"
                km.isDeviceSecure -> "비밀번호·패턴 잠금이 걸려 있어 ‘그냥 해제’는 안 돼요 · 잠금을 풀면 바로 열려요"
                else -> "잠금을 푸는 중…"
            }
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = go()
                override fun onDismissCancelled() {
                    if (opened) return
                    if (!km.isKeyguardLocked) { go(); return }
                    // 얼굴 인식이 늦게 잡히면 한 번은 저절로 다시 요청
                    if (!retried) { retried = true; h.postDelayed({ if (!opened) unlockAndGo() }, 700); return }
                    msg.text = "잠금 해제가 취소됐어요"
                    retry.visibility = android.view.View.VISIBLE
                }
                override fun onDismissError() = go()
            })
        } else go()
    }

    private fun go() {
        if (opened) return
        opened = true
        val p = Prefs(this)
        // 잠금 푸는 데 걸린 시간만큼 '통화하기' 누르기 대기 시간을 다시 잰다
        if (intent.getBooleanExtra("call", false)) TapService.restartClock()
        val li = packageManager.getLaunchIntentForPackage(p.targetPkg)
        if (li != null) {
            li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            try { startActivity(li) } catch (_: Exception) {}
        }
        finish()
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
