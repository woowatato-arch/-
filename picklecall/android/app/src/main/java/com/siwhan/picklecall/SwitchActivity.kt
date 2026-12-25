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
 * 노랑이는 피클과 바로 통화, 파랑이는 "어디로 갈까요?"부터 바로 시작한다 (2026-12-25). 이 둘은 듣기가 꺼져 있어도 된다
 * 이름에 '피클'·'듣기'를 넣지 않는다 (2026-12-24 시험: '피클'은 피클 앱이 열리고, '듣기'는 음악이 재생됨)
 */
class SwitchActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private var done = false
    private val cls get() = intent?.component?.className.orEmpty()
    private val call get() = "SwitchCall" in cls
    private val spk get() = cls.endsWith("SwitchCallSpk")
    private val nav get() = "SwitchNav" in cls
    /** 어느 이름으로 열었는지 (기록용) */
    private val label get() = when { spk -> "피클스피커통화"; cls.endsWith("SwitchCallName") -> "피클통화"; call -> "노랑이"; cls.endsWith("SwitchNavName") -> "네비게이션"; nav -> "파랑이"; else -> "" }
    /** 누가 열었는지: 빅스비인지 홈 화면에서 누른 것인지 (기록용) */
    private val by get() = try { referrer?.host?.let { h -> if ("bixby" in h) " · 빅스비로" else if ("launcher" in h) " · 아이콘을 눌러" else if ("routine" in h) " · 루틴으로" else " · ${h.substringAfterLast('.')}에서" } ?: "" } catch (_: Exception) { "" }
    private val on get() = !cls.endsWith("SwitchOff")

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
        if (call) { startCall(); return }
        if (on && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, MainActivity::class.java)); finish(); return   // 마이크 허용부터
        }
        if (nav) { startNav(); return }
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

    private fun note(kind: String, t: String, ok: Boolean) { Prefs(this).log(kind, t, null, ok); ListenService.emit(JSONObject().put("type", "log")) }
    /** 이 앱이 같은 말을 직접 듣고 방금 시작했으면 두 번 하지 않는다 */
    private fun again(name: String): Boolean {
        val now = System.currentTimeMillis()
        if (now - ListenService.lastDirect < 12000) { note("open", "$name 아이콘을 열었지만 방금 시작한 일이라 넘어가요$by", true); finish(); return true }
        ListenService.lastDirect = now
        return false
    }

    private fun startCall() {
        val p = Prefs(this)
        if (TapService.targetInCall(p.targetPkg) == true) { note("call", "$label 아이콘을 열었지만 이미 통화 중이에요$by", true); say("이미 통화 중이에요", ""); h.postDelayed({ finish() }, 1200); return }
        if (!TapService.enabled(this)) {
            // 이 권한이 없으면 피클만 열리고 전화는 걸리지 않는다 (2026-12-25 11:09, 앱을 새로 설치한 뒤)
            Actions.failBeep(applicationContext, force = true)
            note("call", "$label 아이콘을 열었지만 ‘버튼 자동 누르기’가 꺼져 있어 전화를 걸 수 없어요$by", false)
            say("권한이 꺼져 있어요", "설정의 접근성에서 ‘피클 호출 - 버튼 자동 누르기’를 켜 주세요")
            Speaker.say(applicationContext, "버튼 자동 누르기 권한이 꺼져 있어요. 접근성 설정에서 켜 주세요") {}
            h.postDelayed({ try { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}; finish() }, 4500)
            return
        }
        if (again(label)) return
        note("call", "$label 아이콘으로 통화를 시작해요$by", true)
        ListenService.pausedUntil = System.currentTimeMillis() + 8000L   // 듣는 중이면 마이크를 내려놓는다
        // 이 안내 창을 먼저 닫고 나서 띄운다. 함께 하면 창이 닫힐 때 피클까지 뒤로 밀릴 수 있다 (2026-12-25 10:27)
        val app = applicationContext; val kind = if (spk) "callSpk" else "call"
        finishAndRemoveTask()
        Handler(Looper.getMainLooper()).postDelayed({ Actions.fire(app, kind) }, 700)
    }

    private fun startNav() {
        if (again(label)) return
        ListenService.navFrom = "$label 아이콘으로 시작$by"
        ListenService.navAt = System.currentTimeMillis()
        ListenService.pausedUntil = 0L
        val ok = try { ListenService.send(this, ListenService.ACT_NAV); true } catch (_: Exception) { false }
        if (!ok) { Actions.failBeep(applicationContext, force = true); note("nav", "$label 아이콘으로 내비를 시작하지 못했어요$by", false); say("시작하지 못했어요", "피클 호출을 열어 주세요"); h.postDelayed({ finish() }, 3000); return }
        val from = System.currentTimeMillis()
        h.postDelayed(object : Runnable {
            override fun run() {
                if (!ListenService.navRequest) { say("어디로 갈까요?", "그만두려면 “취소해”라고 말해요"); h.postDelayed({ finish() }, 2500) }
                else if (System.currentTimeMillis() - from > 25000) {
                    ListenService.navRequest = false; ListenService.navFrom = null
                    Actions.failBeep(applicationContext, force = true); note("nav", "25초가 지나도 내비를 시작하지 못했어요", false)
                    say("시작하지 못했어요", "피클 호출을 열어 확인해 주세요"); h.postDelayed({ finish() }, 3000)
                } else h.postDelayed(this, 200)
            }
        }, 200)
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
        card.addView(ImageView(this).apply { setImageResource(if (spk) R.drawable.ic_callspk else if (call) R.drawable.ic_call else if (nav) R.drawable.ic_nav else if (on) R.drawable.ic_on else R.drawable.ic_off) }, LinearLayout.LayoutParams((132 * dp).toInt(), (132 * dp).toInt()))
        card.addView(TextView(this).apply {
            title = this; text = if (spk) "스피커로 통화할게요" else if (call) "피클과 통화할게요" else if (nav) "내비를 준비하고 있어요" else if (on) "듣기를 켜는 중이에요" else "듣기를 껐어요"
            textSize = 19f; setTextColor(Color.parseColor("#17211B")); gravity = Gravity.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            sub = this; text = if (call) "잠시만 기다려 주세요" else if (nav) "처음에는 10초쯤 걸려요" else if (on) "처음에는 10초쯤 걸려요. 띵동 소리를 기다려 주세요" else "다시 켜려면 초록이를 불러요"
            textSize = 14f; setTextColor(Color.parseColor("#5F6B63")); gravity = Gravity.CENTER; setPadding(0, (6 * dp).toInt(), 0, 0)
        })
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#B30E1A14")) }
        root.addView(card, FrameLayout.LayoutParams((minOf(300f, resources.displayMetrics.widthPixels / dp - 24f) * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        setContentView(root)
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
