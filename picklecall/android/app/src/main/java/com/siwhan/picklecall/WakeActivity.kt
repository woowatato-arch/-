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
 * 대상 앱(피클)을 연다. 신뢰 기기(시계)로 잠금 해제가 유지되고 있으면 바로, 아니면 지문·비밀번호로 푼 뒤에 이어진다.
 */
class WakeActivity : Activity() {
    private lateinit var msg: TextView
    private lateinit var retry: Button
    private val h = Handler(Looper.getMainLooper())
    private var opened = false
    private var t0 = 0L
    private val isNav get() = intent.getStringExtra("kind") == "nav"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getSystemService(NotificationManager::class.java)?.cancel(Actions.NOTI_ID)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        begin()
    }

    /** 잠금이 안 풀린 채 이 화면이 남아 있을 때 다시 부르면 새로 만들지 않고 여기로 온다 → 처음부터 다시 시작한다 */
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        h.removeCallbacksAndMessages(null)
        dl?.let { try { getSystemService(android.hardware.display.DisplayManager::class.java)?.unregisterDisplayListener(it) } catch (_: Exception) {} }
        dl = null
        opened = false; covered = false; early = false
        coverTry = 0L; lastAsk = 0L; asks = 0; cancels = 0; errors = 0; quick = 0; steps.setLength(0)
        getSystemService(NotificationManager::class.java)?.cancel(Actions.NOTI_ID)
        Prefs(this).log("open", "앞 호출의 잠금 화면이 남아 있어 처음부터 다시 시작해요", null, true)
        begin()
    }

    private fun begin() {
        buildUi()
        t0 = System.currentTimeMillis()
        h.postDelayed({ if (!opened) {
            Prefs(this).log("open", "45초 동안 잠금이 풀리지 않아 멈췄어요 · 해제 요청 ${asks}번 · 취소 ${cancels}번 · 오류 ${errors}번 · 휴대폰 잠금 화면 ${if (covered) "뜸" else "안 뜸"} · ${if (folded()) "접힘" else "펼침"} · [$steps]", null, false)
            ListenService.emit(org.json.JSONObject().put("type", "log"))
            finish()
        } }, 45000)
        val km1 = getSystemService(KeyguardManager::class.java)
        wasLocked = km1?.isKeyguardLocked == true
        needHand = km1?.isDeviceLocked == true
        if (needHand) {
            Prefs(this).log("open", "잠금 해제 유지가 안 되고 있어 직접 풀어야 해요 · ${if (folded()) "접힘" else "펼침"}", null, false)
            cue()
        }
        firstAsk()
        watchUnlock()
    }

    /**
     * 첫 잠금 해제 요청. 펼친 상태에서는 화면이 완전히 켜지고 이 화면이 앞에 나온 뒤에 요청한다
     * (2026-12-24 실측: 켜지는 도중에 요청하면 바로 취소되어 6~7초 걸림). 접은 상태는 바로 요청해도 잘 되므로 그대로 둔다
     */
    private fun firstAsk() {
        if (folded()) { h.post { unlockAndGo() }; return }
        val from = System.currentTimeMillis()
        h.post(object : Runnable {
            override fun run() {
                if (opened || asks > 0) return
                val on = window.decorView.display?.state == android.view.Display.STATE_ON
                val late = System.currentTimeMillis() - from > 1200
                if ((on && hasWindowFocus()) || late) h.postDelayed({ if (!opened && asks == 0) unlockAndGo() }, if (late) 0 else 120)
                else h.postDelayed(this, 50)
            }
        })
    }

    /** 언제 무슨 일이 있었는지 (기록용): 요청 0.2 · 취소 0.4 · 가림 0.9 … */
    private val steps = StringBuilder()
    private fun step(w: String) {
        if (steps.length < 160) steps.append(if (steps.isEmpty()) "" else " · ").append(w).append(' ').append((System.currentTimeMillis() - t0) / 100 / 10.0)
    }
    /** 첫 요청이 바로 취소됐을 때 곧바로 다시 요청한 횟수 */
    private var quick = 0

    private var asks = 0; private var cancels = 0; private var errors = 0
    private var wasLocked = false
    /** 지문이나 비밀번호로 직접 풀어야 하는지 (신뢰 기기 유지가 끝났거나 연결이 끊김) */
    private var needHand = false
    /** 휴대폰의 비밀번호·지문 화면이 이 화면을 덮은 적이 있는지 */
    private var covered = false
    /** 화면이 켜지는 도중 첫 요청이 취소됐는지 */
    private var early = false
    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (!has && !opened) covered = true
        if (!opened && asks > 0) step(if (has) "보임" else "가림")
    }
    private fun how() = (if (needHand) "직접 풂" else "신뢰 기기로 유지 중이라 바로 열림") + if (early) " · 바로 취소되어 ${quick}번 다시 요청" else ""

    /** 잠금이 풀리는 순간을 0.25초마다 확인해서 바로 연다 (해제 요청 결과를 기다리지 않음) */
    private fun watchUnlock() {
        val km = getSystemService(KeyguardManager::class.java) ?: return
        h.postDelayed(object : Runnable {
            override fun run() {
                if (opened) return
                if (!km.isKeyguardLocked) { go(); return }
                // 잠금은 풀려 있는데 잠금 화면만 남아 있으면(밀어서 열기) 치워 달라고 바로 요청한다
                if (km.isDeviceSecure && !km.isDeviceLocked && System.currentTimeMillis() - lastAsk > 1000) unlockAndGo()
                // 해제를 요청했는데 휴대폰이 아무 대답도 없고 잠금 화면도 안 뜨는 경우가 있다 (2026-12-23 22:16) → 5초마다 다시 요청 (모두 4번까지)
                else if (lastAsk > 0 && asks in 1..3 && hasWindowFocus() && System.currentTimeMillis() - lastAsk > 5000) unlockAndGo()
                h.postDelayed(this, 250)
            }
        }, 250)
    }

    /** 마지막으로 잠금 해제를 요청한 시각 */
    private var lastAsk = 0L

    private fun buildUi() {
        val p = Prefs(this)
        val call = intent.getBooleanExtra("call", false)
        val dp = resources.displayMetrics.density
        // 커버 화면처럼 작은 화면이면 카드를 줄인다
        val sw = resources.displayMetrics.widthPixels / dp
        val sh = resources.displayMetrics.heightPixels / dp
        val small = sw < 380 || sh < 560
        val cardW = minOf(300f, sw - 16f)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((24 * dp).toInt(), (26 * dp).toInt(), (24 * dp).toInt(), (20 * dp).toInt())
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 26 * dp }
        }
        val title = TextView(this).apply {
            text = if (isNav) "${Place.parse(p.navPlace)?.name ?: ""} 안내" else "${p.targetLabel.ifEmpty { "앱" }} " + when (intent.getStringExtra("kind")) {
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
            background = GradientDrawable().apply { setColor(Color.parseColor("#1B8F50")); cornerRadius = 14 * dp }
            setOnClickListener { unlockAndGo() }
        }
        val close = TextView(this).apply {
            text = "닫기"; textSize = 14f; setTextColor(Color.parseColor("#9AA59E"))
            setPadding((16 * dp).toInt(), (12 * dp).toInt(), (16 * dp).toInt(), 0)
            setOnClickListener { finish() }
        }
        card.addView(title); card.addView(msg); card.addView(retry); card.addView(close)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#B30E1A14")) }
        if (small) { title.textSize = 17f; msg.textSize = 13f; card.setPadding((14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt()) }
        root.addView(card, FrameLayout.LayoutParams((cardW * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        setContentView(root)
    }

    private fun unlockAndGo() {
        retry.visibility = android.view.View.GONE
        val km = getSystemService(KeyguardManager::class.java)
        lastAsk = System.currentTimeMillis()
        if (km != null && km.isKeyguardLocked) {
            msg.text = when {
                km.isDeviceLocked -> "지문이나 비밀번호로 한 번 풀어 주세요. 풀리면 바로 이어져요"
                else -> "잠금을 푸는 중…"
            }
            asks++; step("요청")
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = go()
                override fun onDismissCancelled() {
                    cancels++; step("취소")
                    if (opened) return
                    if (!km.isKeyguardLocked) { go(); return }
                    // 화면이 켜지는 도중에는 요청이 바로 취소되기도 한다. 
                    // 기다리지 말고 0.4초 뒤 다시 요청한다 (세 번까지)
                    if (System.currentTimeMillis() - lastAsk < 1500 && quick < 3) {
                        quick++; early = true
                        h.postDelayed({ if (!opened) unlockAndGo() }, 400); return
                    }
                    msg.text = "잠금이 아직 안 풀렸어요. ‘잠금 풀기’를 눌러 주세요"
                    retry.visibility = android.view.View.VISIBLE
                }
                override fun onDismissError() { errors++; if (!km.isKeyguardLocked) go() }
            })
        } else go()
    }

    private fun go() {
        if (opened) return
        opened = true
        if (wasLocked) Prefs(this).log("open", "잠금 풀림 · ${(System.currentTimeMillis() - t0) / 100 / 10.0}초 · ${how()}${if (System.currentTimeMillis() - t0 > 3500) " · [$steps]" else ""}", null, true)
        // 플립이 접혀 있으면(안쪽 큰 화면이 꺼져 있으면) 피클이 커버 화면에서 열리지 않는다.
        // → 한 번 열어 보고, 펼치는 순간 다시 열어 준다 (최대 60초 기다림)
        if (folded()) {
            // 잠금이 너무 빨리 풀리면 커버 화면이 아직 켜지는 중이라 앱이 안 나올 수 있다 → 켜진 지 0.8초가 되면 띄운다
            val wait = 800 - (System.currentTimeMillis() - t0)
            if (wait > 0 && wasLocked) { h.postDelayed({ openOnCover() }, wait); return }
            openOnCover()
            return
        }
        launchTarget()
        Prefs(this).log("open", "펼친 상태 · 앱을 띄웠어요 · 켜진 화면 ${litDisplays()}", null, true)
        finish()
    }

    private fun openOnCover() {
            // 굿락 멀티스타 '런처 위젯'에 피클을 넣어 두면 커버 화면에서 바로 열린다 → 지금 화면(커버)에 연다
            coverTry = System.currentTimeMillis()
            launchTarget(onCover = true)
            msg.text = "휴대폰을 펼치면 바로 ${if (isNav) Nav.current(this, Prefs(this)).label else Prefs(this).targetLabel.ifEmpty { "앱" }}이(가) 열려요"
            retry.visibility = android.view.View.GONE
            vibrate()
            waitUnfold()
    }

    /** 커버 화면에 피클을 띄워 본 시각. 곧바로 이 화면이 가려지면(onPause) 커버 화면에서 열린 것 */
    private var coverTry = 0L

    override fun onPause() {
        super.onPause()
        if (coverTry > 0 && System.currentTimeMillis() - coverTry < 3000 && dl != null) {
            // 피클이 커버 화면 위로 떴다 → 펼치기 기다릴 필요 없음
            dl?.let { try { getSystemService(android.hardware.display.DisplayManager::class.java)?.unregisterDisplayListener(it) } catch (_: Exception) {} }
            dl = null
            finish()
        }
    }

    private fun launchTarget(onCover: Boolean = false) {
        val p = Prefs(this)
        // 잠금 푸는 데 걸린 시간만큼 '통화하기' 누르기 대기 시간을 다시 잰다
        if (intent.getBooleanExtra("call", false)) TapService.restartClock()
        val li = if (isNav) navIntent(p) ?: return else packageManager.getLaunchIntentForPackage(p.targetPkg) ?: return
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            // 펼친 상태: 안쪽 큰 화면 / 접힌 상태: 커버 화면(굿락으로 허용했을 때만 보임)
            val target = if (onCover) coverDisplay() else android.view.Display.DEFAULT_DISPLAY
            if (onCover) p.log("open", "접힌 상태 · 호출 화면 ${if (Build.VERSION.SDK_INT >= 30) display?.displayId else "?"}번 · 앱을 띄운 화면 ${target}번 · 켜진 화면 ${litDisplays()}", null, true)
            val opts = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(target)
            startActivity(li, opts.toBundle())
            if (!isNav) TapService.ensureShown(p.targetPkg, target)
        } catch (_: Exception) {
            try { startActivity(li) } catch (e: Exception) {
                if (isNav) p.log("nav", "내비를 열지 못했어요 (${e.javaClass.simpleName})", null, false)
            }
        }
    }

    private fun litDisplays(): List<Int> = try {
        getSystemService(android.hardware.display.DisplayManager::class.java).displays
            .filter { it.state == android.view.Display.STATE_ON }.map { it.displayId }
    } catch (_: Exception) { emptyList() }
    /** 접힌 상태에서 앱을 띄울 화면: 이 화면이 안쪽(꺼진) 화면으로 잡혀 있으면, 실제로 켜져 있는 다른 화면을 쓴다 */
    private fun coverDisplay(): Int {
        val mine = if (Build.VERSION.SDK_INT >= 30) display?.displayId ?: 0 else 0
        val lit = litDisplays()
        return if (mine != 0 || 0 in lit) mine else lit.firstOrNull() ?: Fold.coverId(this) ?: 0
    }

    private fun navIntent(p: Prefs): android.content.Intent? {
        val d = Place.parse(p.navPlace) ?: return null
        val a = Nav.current(this, p)
        return try { Nav.intent(this, p, a, d) } catch (e: Throwable) {
            p.log("nav", "${a.label} 여는 준비를 못 했어요 (${e.message ?: e.javaClass.simpleName})", null, false); null
        }
    }

    /** 플립이 접혀 있는지: 기본(안쪽) 화면이 꺼져 있거나, 이 화면이 커버 화면에 떠 있으면 접힌 것 */
    private fun folded(): Boolean = try {
        val dm = getSystemService(android.hardware.display.DisplayManager::class.java)
        val main = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val myId = if (Build.VERSION.SDK_INT >= 30) display?.displayId ?: 0 else 0
        dm.displays.size > 1 && (main == null || main.state != android.view.Display.STATE_ON || myId != android.view.Display.DEFAULT_DISPLAY)
    } catch (_: Exception) { false }

    private var dl: android.hardware.display.DisplayManager.DisplayListener? = null

    /** 펼쳐서 안쪽 화면이 켜지는 순간 피클을 연다 */
    private fun waitUnfold() {
        val dm = getSystemService(android.hardware.display.DisplayManager::class.java) ?: run { finish(); return }
        val l = object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) {}
            override fun onDisplayRemoved(id: Int) {}
            override fun onDisplayChanged(id: Int) {
                if (!folded()) {
                    h.postDelayed({ launchTarget(); finish() }, 300)
                    dm.unregisterDisplayListener(this); dl = null
                }
            }
        }
        dl = l
        dm.registerDisplayListener(l, h)
        h.postDelayed({
            if (dl != null) {
                dm.unregisterDisplayListener(l); dl = null
                Prefs(this).log("open", "접힌 상태라 60초 동안 펼치기를 기다렸지만 펼치지 않았어요", null, false)
                finish()
            }
        }, 60000)
    }

    /** '화면을 봐 주세요' 신호: 짧은 진동 한 번 */
    private fun cue() {
        try {
            @Suppress("DEPRECATION")
            getSystemService(android.os.Vibrator::class.java)?.vibrate(android.os.VibrationEffect.createOneShot(90, 200))
        } catch (_: Exception) {}
    }

    private fun vibrate() {
        try {
            @Suppress("DEPRECATION")
            getSystemService(android.os.Vibrator::class.java)?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 60, 80, 60), -1))
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        dl?.let { try { getSystemService(android.hardware.display.DisplayManager::class.java)?.unregisterDisplayListener(it) } catch (_: Exception) {} }
        super.onDestroy()
    }
}
