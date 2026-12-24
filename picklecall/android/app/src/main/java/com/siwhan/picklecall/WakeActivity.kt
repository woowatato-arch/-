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
    /** 얼굴 인식 테스트: 피클은 열지 않고 잠금이 풀리기까지 걸린 시간만 잰다 */
    private val faceTest get() = intent.getBooleanExtra("faceTest", false)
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
        check?.cancel(); check = null
        dl?.let { try { getSystemService(android.hardware.display.DisplayManager::class.java)?.unregisterDisplayListener(it) } catch (_: Exception) {} }
        dl = null
        opened = false; guided = false; camFirstUsed = false; retries = 0; covered = false; early = false
        coverTry = 0L; lastAsk = 0L; asks = 0; cancels = 0; errors = 0; quick = 0; steps.setLength(0)
        getSystemService(NotificationManager::class.java)?.cancel(Actions.NOTI_ID)
        Prefs(this).log("open", "앞 호출의 잠금 화면이 남아 있어 처음부터 다시 시작해요", null, true)
        begin()
    }

    private fun begin() {
        buildUi()
        t0 = System.currentTimeMillis()
        if (faceTest) {
            val km0 = getSystemService(KeyguardManager::class.java)
            if (km0 == null || !km0.isKeyguardLocked) {
                testDone(false, 0.0, skip = true, text = "잠금이 걸려 있지 않아 테스트할 수 없어요 · 전원 버튼으로 화면을 끄면 바로 잠기게(‘전원 버튼으로 즉시 잠금’) 해 두고 다시 해 보세요")
                return
            }
            h.postDelayed({ if (!opened) testDone(false, 25.0,
                if (folded()) "시간 안에 잠금이 풀리지 않았어요 · 접힌 상태에서는 휴대폰 얼굴 인식이 안 될 수 있어요. 측면 버튼 지문으로 풀거나 펼쳐 주세요"
                else "25초 동안 잠금이 풀리지 않았어요 (${how()} · [$steps])") }, 25000)
        } else {
            h.postDelayed({ if (!opened) {
                Prefs(this).log("open", "30초 동안 잠금이 풀리지 않아 멈췄어요 · 해제 요청 ${asks}번 · 취소 ${cancels}번 · 오류 ${errors}번 · 휴대폰 잠금 화면 ${if (covered) "뜸" else "안 뜸"} · ${if (folded()) "접힘" else "펼침"} · [$steps]", null, false)
                ListenService.emit(org.json.JSONObject().put("type", "log"))
                finish()
            } }, 30000)
        }
        val km1 = getSystemService(KeyguardManager::class.java)
        wasLocked = km1?.isKeyguardLocked == true
        // 휴대폰은 화면이 켜지는 순간 스스로 얼굴 인식을 시작한다. 그때 이 앱이 카메라를 잡으면 방해가 될 수 있다
        // (2026-12-23 실측: 카메라 먼저 8~10초, 휴대폰 먼저 0.7~2.4초) → 순서는 사용자가 설정에서 고른다
        // 펼친 상태에서는 이 앱과 휴대폰 얼굴 인식이 같은 앞면 카메라를 쓴다 (2026-12-23 실측: 카메라 먼저일 때 4번 중 3번 늦거나 실패)
        // → 카메라 먼저는 바깥 카메라를 쓰는 접은 상태에서만 한다
        if (!(Prefs(this).camFirst && folded() && guideFace(first = true))) firstAsk()
        // 3.5초가 지나도 잠겨 있고 비밀번호 화면이 덮고 있지 않으면 카메라로 얼굴 위치를 안내한다
        // (방금 다시 요청했으면 휴대폰이 얼굴을 보는 중이므로 3초는 기다린다)
        h.postDelayed(object : Runnable {
            override fun run() {
                if (opened || guided) return
                val left = 3000 - (System.currentTimeMillis() - lastAsk)
                if (left > 0) { h.postDelayed(this, left); return }
                if (hasWindowFocus()) guideFace()
            }
        }, 3500)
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
    /** 휴대폰의 비밀번호·지문 화면이 이 화면을 덮은 적이 있는지 */
    private var covered = false
    /** 화면이 켜지는 도중 첫 요청이 취소됐는지 */
    private var early = false
    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (!has && !opened) covered = true
        if (!opened && asks > 0) step(if (has) "보임" else "가림")
    }
    /** 어떻게 풀렸는지 (얼굴·지문·비밀번호 중 무엇인지는 앱이 알 수 없다) */
    private fun how(): String {
        val slow = System.currentTimeMillis() - t0 > 3500
        val cam = checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
        return when {
            guided -> (if (camFirstUsed) "카메라로 먼저 확인한 뒤" else "카메라 위치 안내 뒤") + if (early) " · 바로 취소되어 ${quick}번 다시 요청" else ""
            !slow -> "휴대폰이 바로 풂" + if (early) " (${quick}번 다시 요청)" else ""
            covered -> "늦게 풀림 · 비밀번호·지문 화면이 떴음"
            !cam -> "늦게 풀림 · 카메라 허용 안 됨"
            early -> "늦게 풀림 · 바로 취소되어 ${quick}번 다시 요청"
            else -> "늦게 풀림"
        }
    }
    /** 카메라 위치 안내를 이미 했는지 (한 번만) */
    private var guided = false

    /** 카메라로 먼저 확인한 경우 */
    private var camFirstUsed = false

    /** 먼저 확인하거나(first), 휴대폰 얼굴 인식이 실패했을 때: 카메라로 얼굴 위치 안내 → 카메라를 놓고 → 잠금 해제 다시 요청 */
    private fun guideFace(first: Boolean = false): Boolean {
        val km = getSystemService(KeyguardManager::class.java) ?: return false
        if (guided || opened || Prefs(this).unlockMode != "face" || !km.isKeyguardLocked || !km.isDeviceSecure) return false
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        guided = true; camFirstUsed = first
        val fd = folded()
        Prefs(this).log("open", (if (first) "카메라로 얼굴을 먼저 확인해요 · " else "휴대폰 얼굴 인식이 안 돼서 카메라로 위치를 안내해요 · ") + "${if (fd) "접힘(바깥 카메라)" else "펼침(앞면 카메라)"}", null, true)
        check = FaceCheck(this, camBox, msg, fd) { found ->
            if (first) {
                Prefs(this).log("open", "카메라 확인 ${if (found) "완료" else "실패"} · ${(System.currentTimeMillis() - t0) / 100 / 10.0}초 → 잠금 풀기", null, found)
                t0 = System.currentTimeMillis()   // 잠금 푸는 시간은 확인 뒤부터 잰다
            }
            // 카메라가 완전히 놓인 뒤에 휴대폰 얼굴 인식이 시작되도록 조금 기다린다
            h.postDelayed({ if (!opened) { cue(); unlockAndGo() } }, if (first) 600 else 300)
        }
        check?.start()
        return true
    }

    /** 얼굴 인식 등으로 잠금이 풀리는 순간을 0.25초마다 확인해서 바로 연다 (해제 요청 결과를 기다리지 않음) */
    private fun watchUnlock() {
        val km = getSystemService(KeyguardManager::class.java) ?: return
        h.postDelayed(object : Runnable {
            override fun run() {
                if (opened) return
                if (!km.isKeyguardLocked) { go(); return }
                // 얼굴은 확인됐는데 잠금 화면만 남아 있으면(밀어서 열기) 치워 달라고 바로 요청한다
                if (km.isDeviceSecure && !km.isDeviceLocked && System.currentTimeMillis() - lastAsk > 1000) unlockAndGo()
                // 해제를 요청했는데 휴대폰이 아무 대답도 없고 잠금 화면도 안 뜨는 경우가 있다 (2026-12-23 22:16) → 5초마다 다시 요청 (모두 4번까지)
                else if (lastAsk > 0 && asks in 1..3 && hasWindowFocus() && check?.running != true && System.currentTimeMillis() - lastAsk > 5000) unlockAndGo()
                h.postDelayed(this, 250)
            }
        }, 250)
    }

    private var retries = 0
    /** 마지막으로 잠금 해제를 요청한 시각 */
    private var lastAsk = 0L
    private var check: FaceCheck? = null
    private lateinit var camBox: FrameLayout

    private fun buildUi() {
        val p = Prefs(this)
        val call = intent.getBooleanExtra("call", false)
        val dp = resources.displayMetrics.density
        // 커버 화면처럼 작은 화면이면 카드와 카메라 미리보기를 줄인다
        val sw = resources.displayMetrics.widthPixels / dp
        val sh = resources.displayMetrics.heightPixels / dp
        val small = sw < 380 || sh < 560
        val cardW = minOf(300f, sw - 16f)
        val camW = if (small) minOf(150f, cardW - 40f) else 220f
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((24 * dp).toInt(), (26 * dp).toInt(), (24 * dp).toInt(), (20 * dp).toInt())
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 26 * dp }
        }
        val title = TextView(this).apply {
            text = if (intent.getBooleanExtra("faceTest", false)) "얼굴 인식 테스트"
                else if (isNav) "🧭 ${Place.parse(p.navPlace)?.name ?: ""} 안내" else "${p.targetLabel.ifEmpty { "앱" }} " + when (intent.getStringExtra("kind")) {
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
        // 얼굴 확인용 카메라 미리보기 (얼굴 인식 때만 잠깐 보임)
        camBox = FrameLayout(this).apply { visibility = android.view.View.GONE }
        card.addView(camBox, LinearLayout.LayoutParams((camW * dp).toInt(), (camW * 4 / 3 * dp).toInt()).apply { bottomMargin = (12 * dp).toInt() })
        card.addView(title); card.addView(msg); card.addView(retry); card.addView(close)
        // 얼굴 인식: 어두운 곳에서도 얼굴이 잘 보이도록 화면 전체를 흰 조명처럼 밝힌다 (셀카 앞면 조명 방식)
        val light = Prefs(this).unlockMode == "face" && Prefs(this).faceLight
        val root = FrameLayout(this).apply { setBackgroundColor(if (light) Color.WHITE else Color.parseColor("#B30E1A14")) }
        if (light) {
            window.attributes = window.attributes.apply { screenBrightness = 1f }
            // 카메라 위치 표시 (펼친 화면 기준 위쪽 가운데)
            root.addView(TextView(this).apply {
                text = if (folded()) "커버 화면 옆 바깥 카메라를 봐 주세요" else "▲ 카메라를 봐 주세요"; textSize = 15f; setTextColor(Color.parseColor("#1F9D62")); gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = (40 * dp).toInt() })
        }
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
                faceTest -> "얼굴을 보여 주세요 · 풀리는 시간을 재고 있어요"
                Prefs(this).unlockMode == "face" -> "얼굴을 보여 주세요 · 잠금이 풀리면 바로 열려요"
                km.isDeviceSecure -> "얼굴이나 지문으로 잠금을 풀면 바로 열려요"
                else -> "잠금을 푸는 중…"
            }
            asks++; step("요청")
            // 얼굴 인식이 여러 번 실패하면 안드로이드가 얼굴을 막고 비밀번호를 먼저 요구한다 (앱은 알 수 없다) → 안내한다
            if (km.isDeviceSecure) h.postDelayed({ if (!opened && check?.running != true && km.isDeviceLocked)
                msg.text = "얼굴로 안 풀리면 지문이나 비밀번호로 한 번 풀어 주세요 · 풀리면 바로 이어져요" }, 6000)
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = go()
                override fun onDismissCancelled() {
                    cancels++; step("취소")
                    if (opened) return
                    if (!km.isKeyguardLocked) { go(); return }
                    // 화면이 켜지는 도중에는 요청이 바로 취소되기도 한다. 취소되면 휴대폰은 얼굴을 더 보지 않으므로
                    // 기다리지 말고 0.4초 뒤 다시 요청한다 (세 번까지). 카메라는 켜지 않는다
                    val age = System.currentTimeMillis() - t0
                    if (System.currentTimeMillis() - lastAsk < 1500 && quick < 3) {
                        quick++; early = true
                        h.postDelayed({ if (!opened && check?.running != true) unlockAndGo() }, 400); return
                    }
                    if (age < 3500) {
                        early = true
                        h.postDelayed({ if (!opened && !guideFace()) unlockAndGo() }, 3500 - age); return
                    }
                    // 첫 실패: 카메라로 얼굴 위치를 안내한 뒤 다시 시도 (안내 중이면 끝날 때까지 기다림)
                    if (guideFace() || check?.running == true) return
                    // 얼굴이 늦게 잡히면 최대 3번까지 저절로 다시 요청 (그때마다 짧은 진동으로 '화면을 보세요')
                    if (retries < 3) {
                        retries++
                        msg.text = "얼굴이 안 잡혀요 · 화면 위쪽 가운데 ▲ 카메라를 정면으로, 30cm쯤 떨어져서 봐 주세요"
                        h.postDelayed({ if (!opened) { cue(); unlockAndGo() } }, 900); return
                    }
                    if (faceTest) { testDone(false, (System.currentTimeMillis() - t0) / 1000.0, "잠금 해제가 취소됐어요 · 얼굴이 잡히지 않았어요"); return }
                    msg.text = "잠금 해제가 취소됐어요"
                    retry.visibility = android.view.View.VISIBLE
                }
                override fun onDismissError() { errors++; if (!km.isKeyguardLocked) go() }
            })
        } else go()
    }

    /** 테스트 결과 저장·표시 */
    private fun testDone(ok: Boolean, sec: Double, text: String, skip: Boolean = false) {
        if (opened) return
        opened = true
        val p = Prefs(this)
        val r = org.json.JSONObject().put("ok", ok).put("skip", skip).put("sec", sec).put("msg", text).put("t", System.currentTimeMillis())
        p.faceTestResult = r.toString()
        p.log("open", "얼굴 인식 테스트: ${if (skip) "시험 안 됨" else if (ok) "합격" else "불합격"} · $text", null, ok)
        ListenService.emit(org.json.JSONObject().put("type", "status"))
        msg.text = (if (skip) "시험하지 못했어요\n" else if (ok) "✓ 합격\n" else "✗ 불합격\n") + text
        h.postDelayed({ finish() }, 4000)
    }

    private fun go() {
        if (faceTest) {
            val sec = Math.round((System.currentTimeMillis() - t0) / 100.0) / 10.0
            // 무엇으로 풀었는지는 앱이 알 수 없다. 3.5초 안이면 바로 풀린 것으로 본다
            if (sec <= 3.5) testDone(true, sec, "${sec}초 만에 잠금이 풀렸어요")
            else testDone(false, sec, "${sec}초 걸렸어요 (${how()} · [$steps]) · 얼굴이 늦게 잡혔거나 비밀번호로 풀었어요. 밝은 곳에서 화면을 정면으로 보세요")
            return
        }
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
            msg.text = "📱 휴대폰을 펼치면 바로 ${if (isNav) Nav.current(this, Prefs(this)).label else Prefs(this).targetLabel.ifEmpty { "앱" }}이(가) 열려요"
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
        check?.cancel()
        h.removeCallbacksAndMessages(null)
        dl?.let { try { getSystemService(android.hardware.display.DisplayManager::class.java)?.unregisterDisplayListener(it) } catch (_: Exception) {} }
        super.onDestroy()
    }
}
