package com.siwhan.picklecall

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * 음성 명령 직후에만, 고른 앱(피클) 화면의 버튼을 대신 눌러 준다.
 * - which = "call": 📞 통화 버튼 ('연락줘')
 * - which = "mic" : 🎤 음성 녹음 버튼 ('녹음 켜/꺼')
 * - which = "end" : 📵 통화 끊기 버튼 ('끊어')
 * 찾는 순서: 직접 알려 준 버튼 → 자동 찾기(설명 글자, 입력창 줄 오른쪽 버튼) → 설정한 버튼 글자
 */
class TapService : AccessibilityService() {

    companion object {
        @Volatile private var inst: TapService? = null
        @Volatile private var pkg: String? = null
        @Volatile private var which = "call"
        @Volatile private var label = ""
        @Volatile private var steps: List<String> = emptyList()
        @Volatile private var step = 0
        @Volatile private var deadline = 0L
        @Volatile private var lastTap = 0L
        @Volatile private var shownAt = 0L
        private var appCtx: Context? = null
        @Volatile private var teachPkg: String? = null
        @Volatile private var teachWhich = "call"
        /** 통화 화면에만 있는 버튼 글자 (채팅 화면의 '나가기' 같은 건 빼고 좁게) */
        private val CALL_UI_KW = Regex("통화\\s*종료|통화\\s*끊기|끊기|통화\\s*끝|끝내기|hang\\s*up|end\\s*call", RegexOption.IGNORE_CASE)

        /**
         * 대상 앱(피클)이 지금 통화 화면인지: 화면에 통화 끊기·종료 버튼이 보이면 true
         * 버튼 자동 누르기(접근성)가 꺼져 있어 알 수 없으면 null
         */
        fun targetInCall(target: String): Boolean? {
            val s = inst ?: return null
            return try {
                // 피클 통화 화면(2026-12-23 확인): 아래에 '휴대전화'·'종료'·'음소거' 글자가 나란히 있다
                var hit = false; var end = false; var mute = false
                s.roots(target).forEach { r -> s.walk(r) { n ->
                    if (n.isVisibleToUser) {
                        // 통화가 끝난 뒤에도 예전 화면 정보가 남아 있을 수 있어, 찾은 버튼이 지금도 있는지 다시 확인한다
                        if (!hit && CALL_UI_KW.containsMatchIn(s.info(n)) && n.refresh() && n.isVisibleToUser) hit = true
                        val t = s.label(n)
                        if (!end && t == "종료" && n.refresh() && n.isVisibleToUser) end = true
                        if (t.startsWith("음소거")) mute = true
                    }
                } }
                hit || (end && mute)
            } catch (_: Exception) { null }
        }

        /** 끊기 버튼 알려주기: 먼저 통화를 건 뒤, 통화 화면에서 안내를 띄운다 */
        @Volatile private var teachEndAfterCall = false
        @Volatile private var teachAfterWhich = "end"

        private val CALL_KW = Regex("통화|전화|call|phone", RegexOption.IGNORE_CASE)
        private val END_KW = Regex("끊기|끊어|종료|끝내기|통화\\s*끝|나가기|hang\\s*up|end\\s*call|leave|disconnect", RegexOption.IGNORE_CASE)
        private val SPK_KW = Regex("스피커|확성|speaker|loud", RegexOption.IGNORE_CASE)
        /** 내비 앱의 안내 시작 버튼: 글자가 똑같을 때만 누른다 */
        private val NAV_KW = Regex("(바로\\s*|길\\s*)?안내(\\s*시작)?|(내비게이션|주행)\\s*시작|开始导航|開始導航")
        private val MIC_KW = Regex("마이크|녹음|음성\\s*입력|받아쓰기|mic|record|dictat|speech", RegexOption.IGNORE_CASE)

        /** 버튼 알려주기: 대상 앱 위에 안내 막을 띄우고, 누른 자리를 기억 */
        fun teach(ctx: Context, target: String, w: String): Boolean {
            appCtx = ctx.applicationContext
            if (inst == null) return false
            pkg = null
            if (w == "end" || w == "spk") { teachEndAfterCall = true; teachAfterWhich = w; return true }   // 통화를 건 뒤 안내
            teachPkg = target; teachWhich = w
            inst?.h?.postDelayed({ inst?.showTeachOverlay() }, 1800)
            return true
        }

        /** w: "call" 또는 "mic" */
        /** 녹음을 끈 뒤 받아쓰기 칸에서 '짱구야 녹음꺼' 글자를 지울 때의 이름 (없으면 안 지움) */
        @Volatile private var cleanName: String? = null

        /** 스피커: 켜야 하면 true, 꺼야 하면 false */
        @Volatile private var spkWant: Boolean? = null

        fun arm(ctx: Context, target: String, w: String, texts: String, cleanName: String? = null, spkWant: Boolean? = null, speakerOn: Boolean = false) {
            // '스피커로 전화해': 잠금을 푸는 시간까지 넉넉히 2분 안에 통화 화면이 뜨면 스피커를 켠다
            autoUntil = if (speakerOn) System.currentTimeMillis() + 120_000L else 0L
            autoSeen = 0L; autoTried = 0
            appCtx = ctx.applicationContext
            this.cleanName = cleanName
            this.spkWant = spkWant
            which = w
            label = when (w) { "mic" -> "🎤 녹음 버튼"; "end" -> "📵 끊기 버튼"; "spk" -> "🔊 스피커 버튼"; "nav" -> "🧭 안내 시작 버튼"; else -> "📞 통화 버튼" }
            steps = if (w != "call") listOf("") else
                texts.split(',', '>', '→').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("") }
            step = 0; lastTap = 0; shownAt = if (w == "spk") System.currentTimeMillis() - 1000 else 0
            deadline = System.currentTimeMillis() + when (w) { "end" -> 15000; "spk" -> 8000; else -> 45000 }
            pkg = target
            if (inst == null) done(false, "접근성 '버튼 자동 누르기'가 꺼져 있어 $label 을(를) 누르지 못했어요")
            else inst?.kick()
        }

        /** '스피커로 전화해': 이때까지 피클 통화 화면이 뜨면 스피커를 한 번 켜 준다 (0 = 안 함) */
        @Volatile private var autoUntil = 0L
        private var autoSeen = 0L
        private var autoTried = 0

        /** 잠금 해제 뒤 앱이 열리는 순간부터 다시 15초 동안 버튼을 찾는다 */
        fun restartClock() {
            if (pkg == null) return
            deadline = System.currentTimeMillis() + 15000
            shownAt = 0
            inst?.kick()
        }

        fun enabled(ctx: Context): Boolean {
            val me = ComponentName(ctx, TapService::class.java).flattenToString()
            val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
            return list.split(':').any { it.equals(me, true) }
        }

        private fun done(ok: Boolean, msg: String) {
            val wasCall = which == "call"
            if (wasCall && !ok) autoUntil = 0L
            val target = pkg
            pkg = null
            // '녹음 꺼'로 끈 뒤: 받아쓰기로 들어간 명령 글자를 지운다 (글자가 늦게 들어올 수 있어 세 번 확인)
            val cn = cleanName; cleanName = null
            if (ok && cn != null && which == "mic" && target != null) {
                inst?.let { s -> listOf(900L, 2200L, 4000L).forEach { d -> s.h.postDelayed({ s.stripCommand(target, cn) }, d) } }
            }
            if (teachEndAfterCall && wasCall) {
                teachEndAfterCall = false
                val t = appCtx?.let { Prefs(it).targetPkg }
                if (ok && t != null) {
                    teachPkg = t; teachWhich = teachAfterWhich
                    inst?.h?.postDelayed({ inst?.showTeachOverlay() }, 3500)
                }
            }
            appCtx?.let { Prefs(it).log("tap", msg, null, ok) }
            ListenService.emit(JSONObject().put("type", "log"))
        }
    }

    val h = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private val tick = object : Runnable {
        override fun run() {
            if (pkg == null) return
            tryTap()
            if (pkg != null) h.postDelayed(this, 400)
        }
    }

    override fun onServiceConnected() { inst = this; appCtx = applicationContext }
    override fun onDestroy() { h.removeCallbacks(spkTick); hideSpk(); hideOverlay(); if (inst === this) inst = null; super.onDestroy() }
    override fun onInterrupt() {}

    fun kick() { h.removeCallbacks(tick); h.postDelayed(tick, 300) }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null) return
        if (e.packageName?.toString() == Prefs(this).targetPkg) watchSpk()
        // 단추가 떠 있을 때 화면이 바뀌면 1초를 기다리지 않고 바로 다시 확인한다
        if (spkView != null && e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) { h.removeCallbacks(spkTick); h.postDelayed(spkTick, 200) }
        if (teachPkg != null) return
        val target = pkg ?: return
        if (e.packageName?.toString() == target || which == "spk") {
            if (shownAt == 0L) shownAt = System.currentTimeMillis()
            tryTap()
        }
    }

    // ---------- 피클 통화 중 스피커 켜기·끄기 단추 ----------
    // 통화 중에는 마이크를 피클이 쓰고 있어 음성 명령을 들을 수 없다 → 통화 화면 위에 단추를 띄운다
    private var spkView: TextView? = null
    private var spkOn: Boolean? = null
    private var spkWatching = false
    private val spkTick = object : Runnable {
        override fun run() {
            val why = try { spkHideWhy() } catch (_: Exception) { "화면을 읽지 못함" }
            if (why == null) {
                if (spkView == null) { showSpk(); if (spkView != null) spkLog("스피커 단추 표시") }
                try { refreshSpk() } catch (_: Exception) {}
            } else if (spkView != null) { hideSpk(); spkLog("스피커 단추 숨김 · $why") }
            try { autoSpeaker() } catch (_: Exception) {}
            // 통화 모드이거나 단추가 떠 있는 동안 1초마다 본다.
            // (단추가 떠 있는데 확인을 멈추면 통화가 끝나도 단추가 남는다 → 반드시 숨긴 뒤에만 멈춘다)
            if (spkMode() || spkView != null) h.postDelayed(this, 1000) else spkWatching = false
        }
    }
    private fun spkMode() = getSystemService(android.media.AudioManager::class.java).mode == android.media.AudioManager.MODE_IN_COMMUNICATION
    private fun watchSpk() {
        if (spkWatching || !spkMode()) return
        spkWatching = true
        h.postDelayed(spkTick, 300)
    }
    private fun spkLog(t: String) { Prefs(this).log("tap", t, null, true); ListenService.emit(JSONObject().put("type", "log")) }
    /** '스피커로 전화해': 통화 화면이 뜨고 조금 뒤 스피커를 켠다. 안 켜졌으면 한 번만 더 해 본다 */
    private fun autoSpeaker() {
        val now = System.currentTimeMillis()
        if (autoUntil == 0L) return
        if (now > autoUntil) { autoUntil = 0L; return }
        if (!spkMode() || teachPkg != null || targetInCall(Prefs(this).targetPkg) != true) { if (autoTried > 0) autoUntil = 0L; return }
        if (Actions.earDevice(this) != null) { autoUntil = 0L; spkLog("스피커로 전화해: 이어폰이 연결돼 있어 스피커를 켜지 않았어요"); return }
        if (autoSeen == 0L) { autoSeen = now; return }
        // 화면이 다 그려지고 소리가 붙을 시간을 준다. 두 번째는 첫 번째 결과(1.7초)를 본 뒤에
        if (now - autoSeen < if (autoTried == 0) 1200L else 3500L) return
        val b = routeButton()?.let { label(it) }
        if (b in SPK_L) { autoUntil = 0L; spkLog("스피커로 전화해: 스피커가 켜져 있어요"); return }
        // 두 번째는 여전히 '휴대전화'이고 소리 길도 스피커가 아닐 때만 (켜진 것을 다시 눌러 끄지 않게)
        if (autoTried >= 1 && !(autoTried == 1 && b in EAR_L && spkRoute() != true)) { autoUntil = 0L; return }
        autoTried++; autoSeen = now
        toggleSpk()
    }

    /** 단추를 숨길 이유. 피클 통화 화면이고 이어폰(블루투스·유선)이 없으면 null(= 보이기) */
    private fun spkHideWhy(): String? {
        val p = Prefs(this)
        return when {
            !p.spkBtn -> "설정에서 꺼짐"
            !spkMode() -> "통화가 끝남"
            teachPkg != null -> "버튼 알려주는 중"
            Actions.earDevice(this) != null -> "이어폰 연결됨"
            targetInCall(p.targetPkg) != true -> "피클 통화 화면이 아님"
            else -> null
        }
    }

    /** 피클의 소리 나오는 곳 글자: '휴대전화'(귀에 대고) / '스피커' */
    private val EAR_L = setOf("휴대전화", "휴대폰", "수화기", "전화기")
    private val SPK_L = setOf("스피커", "스피커폰", "외부 스피커")
    private fun routeLabels(): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        for (r in roots(Prefs(this).targetPkg)) walk(r) { n -> if (n.isVisibleToUser && label(n).let { it in EAR_L || it in SPK_L }) out += n }
        return out
    }
    private fun top(n: AccessibilityNodeInfo) = Rect().also { n.getBoundsInScreen(it) }
    /** 통화 화면의 소리 버튼 글자: '종료'와 같은 줄에 있는 것 (고르는 창의 글자와 구별) */
    private fun routeButton(): AccessibilityNodeInfo? {
        var endY = -1
        for (r in roots(Prefs(this).targetPkg)) walk(r) { n -> if (n.isVisibleToUser && label(n) == "종료") endY = top(n).centerY() }
        val (_, sh) = screen()
        return routeLabels().firstOrNull { endY >= 0 && Math.abs(top(it).centerY() - endY) < sh * 0.05f }
    }
    /** 글자 바로 위의 동그란 버튼을 누른다 (글자 자체가 버튼이면 그대로) */
    private fun pressRoute(n: AccessibilityNodeInfo): Boolean {
        var c: AccessibilityNodeInfo? = n
        while (c != null && !c.isClickable) c = c.parent
        val (sw, sh) = screen()
        if (c != null && top(c).width() < sw * 0.5f && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val lb = top(n)
        var best: AccessibilityNodeInfo? = null; var gap = Int.MAX_VALUE
        for (r in roots(Prefs(this).targetPkg)) walk(r) { x ->
            if (x.isClickable && x.isVisibleToUser) {
                val b = top(x); val d = lb.centerY() - b.centerY()
                if (b.width() < sw * 0.5f && Math.abs(b.centerX() - lb.centerX()) < sw * 0.08f && d in 0..(sh * 0.12f).toInt() && d < gap) { best = x; gap = d }
            }
        }
        if (best?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        return tapAt(lb.exactCenterX(), lb.exactCenterY() - sh * 0.064f)
    }

    /** 피클 통화 화면의 스피커 버튼 찾기 (알려 준 버튼 → 이름으로 찾기) */
    private fun findSpk(): AccessibilityNodeInfo? {
        val p = Prefs(this); val b = p.btn("spk")
        for (r in roots(p.targetPkg)) {
            if (b.id.isNotEmpty()) r.findAccessibilityNodeInfosByViewId(b.id).firstOrNull { it.isVisibleToUser }?.let { return it }
            if (b.desc.isNotEmpty()) r.findAccessibilityNodeInfosByText(b.desc).firstOrNull { it.isVisibleToUser }?.let { return it }
            autoFind(r, "spk")?.let { return it }
        }
        return null
    }

    private fun toggleSpk() {
        val p = Prefs(this)
        // 단추가 떠 있는 1초 사이에 이어폰이 연결됐을 수 있다
        if (Actions.earDevice(this) != null) { hideSpk(); return }
        val b = p.btn("spk")
        val rb = if (b.learned) null else routeButton()
        if (rb != null) {
            val before = label(rb); val want = if (before in SPK_L) EAR_L else SPK_L
            val ok = pressRoute(rb)
            // 누르면 바로 바뀌거나, 고르는 창이 뜰 수 있다 → 창이 뜨면 원하는 쪽을 한 번 더 누른다
            h.postDelayed({
                val now = routeButton()?.let { label(it) }
                if (now == before || now == null) routeLabels().firstOrNull { label(it) in want && it != routeButton() }?.let { press(it) }
            }, 700)
            h.postDelayed({
                val after = routeButton()?.let { label(it) }
                val done = after != null && after in want
                p.log("tap", "통화 스피커: $before → ${after ?: "글자 안 보임"}" + if (done) "" else " · 안 바뀜 (누르기 ${if (ok) "됨" else "안 됨"}) · 화면 아래 버튼: ${bottomButtons(p.targetPkg)}", null, done)
                ListenService.emit(JSONObject().put("type", "log")); refreshSpk()
            }, 1700)
            return
        }
        val node = findSpk()
        if (node != null && press(node)) {
            p.log("tap", "통화 스피커: 피클의 스피커 버튼을 눌렀어요 (${info(node).trim().ifEmpty { "설명 없음" }.take(30)})", null, true)
        } else if (b.fx >= 0f) {
            val (sw, sh) = screen()
            spkView?.visibility = View.GONE      // 이 단추가 가리고 있으면 이 단추가 눌리므로 잠깐 숨긴다
            h.postDelayed({ tapAt(b.fx * sw, b.fy * sh) }, 80)
            h.postDelayed({ spkView?.visibility = View.VISIBLE }, 500)
            p.log("tap", "통화 스피커: 알려 준 자리를 눌렀어요", null, true)
        } else {
            val want = spkRoute() != true
            val ok = setRoute(want)
            p.log("tap", "통화 스피커: 피클 화면에서 스피커 버튼을 못 찾아 소리 길을 직접 바꿔 봤어요 → ${if (ok) "휴대폰은 바뀌었다고 해요 (실제 소리 확인 필요)" else "안 바뀜 · ‘스피커 버튼 알려주기’를 해 주세요"}", null, ok)
        }
        ListenService.emit(JSONObject().put("type", "log"))
        h.postDelayed({ refreshSpk() }, 700)
    }

    private fun spkRoute(): Boolean? = try {
        val am = getSystemService(android.media.AudioManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 31) am.communicationDevice?.let { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        else { @Suppress("DEPRECATION") val v = am.isSpeakerphoneOn; v }
    } catch (_: Exception) { null }

    private fun setRoute(on: Boolean): Boolean = try {
        val am = getSystemService(android.media.AudioManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val t = if (on) android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            am.availableCommunicationDevices.firstOrNull { it.type == t }?.let { am.setCommunicationDevice(it) } == true && spkRoute() == on
        } else { @Suppress("DEPRECATION") am.isSpeakerphoneOn = on; spkRoute() == on }
    } catch (_: Exception) { false }

    private fun refreshSpk() {
        val v = spkView ?: return
        spkOn = routeButton()?.let { label(it) in SPK_L } ?: findSpk()?.let { spkState(it) } ?: spkRoute()
        val on = spkOn
        v.text = when (on) { true -> "🔊 스피커 끄기"; false -> "🔈 스피커 켜기"; null -> "🔊 스피커" }
        (v.background as? android.graphics.drawable.GradientDrawable)?.setColor(Color.parseColor(if (on == true) "#178A4A" else "#E6191F28"))
    }

    private fun showSpk() {
        val dp = resources.displayMetrics.density
        val wm = getSystemService(WindowManager::class.java)
        val v = TextView(this).apply {
            text = "🔊 스피커"; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            minHeight = (52 * dp).toInt(); minWidth = (124 * dp).toInt()
            setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), 0)
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 26 * dp; setColor(Color.parseColor("#E6191F28")) }
            contentDescription = "피클 호출 통화 소리 바꾸기"
        }
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.END; x = (12 * dp).toInt(); y = (Prefs(this@TapService).spkBtnY * screen().second).toInt() }
        // 짧게 누르면 켜기·끄기, 위아래로 끌면 자리 옮기기
        var downY = 0f; var startY = 0; var moved = false
        v.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { downY = ev.rawY; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> if (moved || Math.abs(ev.rawY - downY) > 12 * dp) {
                    moved = true; lp.y = (startY + (ev.rawY - downY).toInt()).coerceIn(0, (screen().second * 0.85f).toInt())
                    try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
                }
                MotionEvent.ACTION_UP -> if (moved) Prefs(this).spkBtnY = lp.y / screen().second.toFloat() else { autoUntil = 0L; toggleSpk() }
            }
            true
        }
        try { wm.addView(v, lp); spkView = v } catch (_: Exception) {}
    }

    private fun hideSpk() {
        spkView?.let { try { getSystemService(WindowManager::class.java).removeViewImmediate(it) } catch (_: Exception) {} }
        spkView = null
    }

    // ---------- 찾기·누르기 ----------
    private fun roots(target: String): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        // 스피커: 피클 통화든 일반 전화든 지금 화면에 있는 모든 창에서 찾는다 (이 앱 창은 빼고)
        if (pkg != null && which == "spk") {
            try { windows?.forEach { w -> w.root?.let { if (it.packageName?.toString() != packageName) out.add(it) } } } catch (_: Exception) {}
            rootInActiveWindow?.let { if (it.packageName?.toString() != packageName && out.none { o -> o == it }) out.add(it) }
            return out
        }
        try { windows?.forEach { w -> w.root?.let { if (it.packageName?.toString() == target) out.add(it) } } } catch (_: Exception) {}
        rootInActiveWindow?.let { if (it.packageName?.toString() == target && out.none { o -> o == it }) out.add(it) }
        return out
    }

    private fun screen(): Pair<Int, Int> {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val b = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
            return b.width() to b.height()
        }
        val m = resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    private fun walk(n: AccessibilityNodeInfo, depth: Int = 0, f: (AccessibilityNodeInfo) -> Unit) {
        if (depth > 40) return
        f(n)
        for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1, f) }
    }

    /** 버튼에 적힌 글자 그대로 */
    private fun label(n: AccessibilityNodeInfo) = (n.text ?: n.contentDescription ?: "").toString().trim()

    private fun info(n: AccessibilityNodeInfo) =
        "${n.contentDescription ?: ""} ${n.text ?: ""} ${n.viewIdResourceName ?: ""}"

    /** 자동 찾기: 설명 글자로, 없으면 입력창 줄의 오른쪽 버튼들 (피클: + 입력창 🎤 📞) */
    private fun autoFind(root: AccessibilityNodeInfo, w: String): AccessibilityNodeInfo? {
        val clicks = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        var edit: Rect? = null
        walk(root) { n ->
            if (!n.isVisibleToUser) return@walk
            val r = Rect(); n.getBoundsInScreen(r)
            if (n.className?.toString()?.contains("EditText") == true) edit = r
            if (n.isClickable) clicks += n to r
        }
        val byWord = when (w) {
            "mic" -> clicks.firstOrNull { MIC_KW.containsMatchIn(info(it.first)) && !CALL_KW.containsMatchIn(info(it.first)) }
            "end" -> clicks.firstOrNull { END_KW.containsMatchIn(info(it.first)) }
            "spk" -> clicks.firstOrNull { SPK_KW.containsMatchIn(info(it.first)) }
            else -> clicks.firstOrNull { CALL_KW.containsMatchIn(info(it.first)) && !END_KW.containsMatchIn(info(it.first)) }
        }
        if (byWord != null) return byWord.first
        if (w == "end" || w == "spk") return null   // 끊기·스피커 버튼은 자리로 짐작하지 않는다 (잘못 누르면 곤란)
        val e = edit ?: return null
        val row = clicks.filter { (_, r) -> r.centerY() in (e.top - 40)..(e.bottom + 40) && r.centerX() > e.centerX() }
            .sortedByDescending { it.second.right }
        // 맨 오른쪽 = 📞, 그 왼쪽 = 🎤
        return if (w == "mic") row.getOrNull(1)?.first else row.firstOrNull()?.first
    }

    /** 직접 알려 준 버튼: ID → 설명 → 같은 자리 */
    private fun learnedTap(root: AccessibilityNodeInfo, w: String, now: Long): Boolean {
        val b = Prefs(this).btn(w)
        if (!b.learned) return false
        if (b.id.isNotEmpty()) root.findAccessibilityNodeInfosByViewId(b.id).firstOrNull { it.isVisibleToUser }?.let { if (press(it)) return true }
        if (b.desc.isNotEmpty()) root.findAccessibilityNodeInfosByText(b.desc).firstOrNull { it.isVisibleToUser }?.let { if (press(it)) return true }
        if (b.fx >= 0f && shownAt > 0 && now - shownAt > 2500) {
            val (sw, sh) = screen()
            return tapAt(b.fx * sw, b.fy * sh)
        }
        return false
    }

    private fun tryTap() {
        val target = pkg ?: return
        val now = System.currentTimeMillis()
        val want = steps.getOrNull(step) ?: return
        if (which == "nav") {
            // 내비가 스스로 안내를 시작했으면 버튼이 없는 게 정상이다
            if (now > deadline) { done(true, "안내 시작 버튼이 보이지 않아 누르지 않았어요 (이미 안내 중일 수 있어요)"); return }
            if (shownAt == 0L || now - shownAt < 1500) return
            for (r in roots(target)) {
                var hit: AccessibilityNodeInfo? = null
                walk(r) { n ->
                    if (hit == null && n.isVisibleToUser && n.isEnabled &&
                        listOf(n.text, n.contentDescription).any { it != null && NAV_KW.matches(it.toString().trim()) }) hit = n
                }
                val b = hit ?: continue
                if (press(b)) { done(true, "내비의 ‘${(b.text ?: b.contentDescription).toString().trim()}’ 버튼을 눌렀어요"); return }
            }
            return
        }
        if (now > deadline) {
            done(false, "$label 을(를) 찾지 못했어요 · '${btnName(which)} 버튼 알려주기'를 해 주세요 · 화면 아래 버튼: ${bottomButtons(target)}")
            return
        }
        if (now - lastTap < 1200) return
        val last = step == steps.size - 1
        val rs = roots(target)
        if (last) {
            // 1) 직접 알려 준 버튼
            if (Prefs(this).btn(which).learned) {
                for (r in rs) if (learnedTap(r, which, now)) { finish(now, "알려 준 $label 을(를) 눌렀어요"); return }
                return
            }
            // 2) 자동 찾기 (앱이 다 뜨도록 2초 뒤)
            // 통화 화면은 이미 떠 있으니 끊기는 바로 찾는다
            if (shownAt > 0 && now - shownAt > (if (which == "end" || which == "spk") 300 else 2000)) {
                for (r in rs) {
                    val a = autoFind(r, which) ?: continue
                    // 스피커 버튼이 켜짐/꺼짐 상태를 알려 주면, 이미 원하는 상태일 땐 누르지 않는다
                    val want = spkWant
                    if (which == "spk" && want != null && spkState(a) == want) {
                        finish(now, if (want) "스피커가 이미 켜져 있어요" else "스피커가 이미 꺼져 있어요"); return
                    }
                    if (press(a)) { finish(now, "$label 을(를) 자동으로 찾아 눌렀어요 (${info(a).trim().ifEmpty { "설명 없음" }})"); return }
                }
            }
            // 3) 그래도 못 찾으면: 알려 준 통화 버튼 바로 왼쪽(🎤) 또는 피클 화면 기본 위치
            // 휴대폰이 '통화 중' 상태면, 채팅 화면(메시지 입력 칸이 보임)일 때만 자리로 누른다 (통화 화면 오작동 방지)
            val chatShown = !ListenService.callOn || rs.any { r -> var e = false; walk(r) { n -> if (n.isVisibleToUser && n.isEditable) e = true }; e }
            if (which != "end" && which != "spk" && chatShown && shownAt > 0 && now - shownAt > 3500) {
                val (sw, sh) = screen()
                val callB = Prefs(this).btn("call")
                val pt: Pair<Float, Float>? = when {
                    which == "mic" && callB.fx >= 0f -> (callB.fx - 0.13f) to callB.fy
                    target.contains("pickle", true) -> (if (which == "mic") 0.752f else 0.881f) to 0.842f
                    else -> null
                }
                if (pt != null && tapAt(pt.first * sw, pt.second * sh)) {
                    finish(now, "$label 을(를) 찾지 못해 기본 위치(${(pt.first * 100).toInt()}%, ${(pt.second * 100).toInt()}%)를 눌렀어요 · 안 맞으면 '버튼 알려주기'를 해 주세요")
                    return
                }
            }
        }
        // 3) 버튼 글자 (여러 단계일 때 앞 단계들)
        if (want.isEmpty()) return
        for (r in rs) {
            val found = r.findAccessibilityNodeInfosByText(want).filter { it.isVisibleToUser && it.className?.toString()?.contains("EditText") != true }
            val node = found.firstOrNull { (it.text?.toString() ?: it.contentDescription?.toString())?.trim() == want } ?: continue
            if (press(node)) {
                lastTap = now; step++
                if (step >= steps.size) done(true, "'${steps.joinToString(" → ")}' 자동으로 눌렀어요")
                else deadline = now + 10000
                return
            }
        }
    }

    /** 진단용: 화면 아래쪽 누를 수 있는 것들 (설명·위치) */
    private fun bottomButtons(target: String): String {
        val (sw, sh) = screen()
        val out = mutableListOf<String>()
        for (r in roots(target)) walk(r) { n ->
            val b = Rect(); n.getBoundsInScreen(b)
            if (n.isVisibleToUser && (n.isClickable || n.className?.toString()?.contains("EditText") == true) && b.centerY() > sh / 2) {
                val name = info(n).trim().ifEmpty { n.className?.toString()?.substringAfterLast('.') ?: "?" }.take(14)
                out += "$name(${b.centerX() * 100 / sw},${b.centerY() * 100 / sh})"
            }
        }
        return if (out.isEmpty()) "없음(피클 화면이 안 보임)" else out.take(10).joinToString(" ")
    }

    private fun finish(now: Long, msg: String) { lastTap = now; step++; done(true, msg) }

    private fun press(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val r = Rect(); node.getBoundsInScreen(r)
        if (r.isEmpty) return false
        return tapAt(r.exactCenterX(), r.exactCenterY())
    }

    private fun tapAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null)
    }

    // ---------- 버튼 알려주기 (화면 위 안내 막) ----------
    fun showTeachOverlay() {
        if (teachPkg == null || overlay != null) return
        val wm = getSystemService(WindowManager::class.java)
        val dp = resources.displayMetrics.density
        val what = when (teachWhich) { "mic" -> "🎤 녹음(마이크) 버튼"; "end" -> "📵 통화 끊기 버튼"; "spk" -> "🔊 스피커 버튼"; else -> "📞 통화 버튼" }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#55000000")) }
        val tip = TextView(this).apply {
            text = "$what 자리를 눌러 주세요\n(이 글씨를 누르면 취소)"
            textSize = 17f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#E61F9D62"))
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
            setOnClickListener { hideOverlay(); teachPkg = null }
        }
        root.addView(tip, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply { topMargin = (90 * dp).toInt() })
        root.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_UP) saveTouch(ev.rawX, ev.rawY)
            true
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT)
        try { wm.addView(root, lp); overlay = root } catch (_: Exception) {}
        h.postDelayed({ if (overlay === root) { hideOverlay(); teachPkg = null } }, 45000)
    }

    private fun hideOverlay() {
        overlay?.let { try { getSystemService(WindowManager::class.java).removeView(it) } catch (_: Exception) {} }
        overlay = null
    }

    private fun saveTouch(x: Float, y: Float) {
        val target = teachPkg ?: return
        val w = teachWhich
        hideOverlay(); teachPkg = null
        val (sw, sh) = screen()
        // 그 자리에 있는 가장 작은 버튼의 ID·설명도 함께 기억 (배치가 조금 바뀌어도 찾게)
        var best: AccessibilityNodeInfo? = null; var bestArea = Int.MAX_VALUE
        for (root in roots(target)) walk(root) { n ->
            val r = Rect(); n.getBoundsInScreen(r)
            if (n.isClickable && n.isVisibleToUser && r.contains(x.toInt(), y.toInt())) {
                val a = r.width() * r.height()
                if (a in 1 until bestArea) { best = n; bestArea = a }
            }
        }
        val p = Prefs(this)
        val desc = (best?.contentDescription ?: best?.text ?: "").toString().trim()
        p.setBtn(w, Prefs.Btn(best?.viewIdResourceName ?: "", desc, x / sw, y / sh))
        val name = desc.ifEmpty { "아이콘 버튼" }
        p.log("tap", "${btnName(w)} 버튼을 배웠어요: $name", null, true)
        ListenService.emit(JSONObject().put("type", "taught").put("which", w).put("name", name))
        try {
            startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (_: Exception) {}
    }

    /** 입력 칸 끝에 받아써진 '이름 녹음꺼'를 지운다 (녹음 내용에 명령이 남지 않게) */
    fun stripCommand(target: String, name: String) {
        val p = Prefs(this)
        val keys = (listOf(name) + p.nameVariants).map { Match.norm(it) }.filter { it.isNotEmpty() }.distinct()
            .flatMap { n -> listOf("${n}녹음꺼", "${n}녹음꺼줘", "${n}녹음") }
        for (r in roots(target)) {
            var edit: AccessibilityNodeInfo? = null
            walk(r) { n -> if (edit == null && n.isVisibleToUser && n.isEditable) edit = n }
            val e = edit ?: continue
            val txt = e.text?.toString() ?: continue
            if (e.hintText != null && txt == e.hintText.toString()) continue
            if (txt.isBlank()) continue
            // 끝에서부터 잘라 보며 명령과 가장 닮은 꼬리를 찾는다
            var bestCut = -1; var bestS = 0f
            val from = maxOf(0, txt.length - 30)
            for (st in from until txt.length) {
                val tail = Match.norm(txt.substring(st))
                if (tail.length < 3) break
                val tj = Match.jamo(tail)
                for (k in keys) {
                    val kj = Match.jamo(k)
                    val s = 1f - lev(tj, kj).toFloat() / maxOf(tj.length, kj.length)
                    if (s > bestS) { bestS = s; bestCut = st }
                }
            }
            if (bestCut < 0 || bestS < 0.62f) return
            val keep = txt.substring(0, bestCut).trimEnd(' ', ',', '.', '!', '?', '\n')
            val args = android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, keep) }
            if (e.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                p.log("tap", "녹음 내용에서 명령 ‘${txt.substring(bestCut).trim()}’을(를) 지웠어요", null, true)
                ListenService.emit(JSONObject().put("type", "log"))
            }
            return
        }
    }

    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val t = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = t
            }
        }
        return d[b.length]
    }

    /** 스피커 버튼이 지금 켜져 있는지: 버튼이 알려 주면 그 값, 아니면 휴대폰 소리 경로, 모르면 null */
    private fun spkState(a: AccessibilityNodeInfo): Boolean? {
        var n: AccessibilityNodeInfo? = a
        while (n != null) {
            if (n.isCheckable) return n.isChecked
            if (n.isSelected) return true
            val st = (if (android.os.Build.VERSION.SDK_INT >= 30) n.stateDescription?.toString() ?: "" else "") +
                " " + (n.contentDescription?.toString() ?: "")
            if (Regex("켜짐|사용 중|on\\b", RegexOption.IGNORE_CASE).containsMatchIn(st)) return true
            if (Regex("꺼짐|사용 안|off\\b", RegexOption.IGNORE_CASE).containsMatchIn(st)) return false
            if (n.isClickable) break
            n = n.parent
        }
        return try {
            val am = getSystemService(android.media.AudioManager::class.java)
            if (android.os.Build.VERSION.SDK_INT >= 31)
                am.communicationDevice?.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            else { @Suppress("DEPRECATION") val v = am.isSpeakerphoneOn; v }
        } catch (_: Exception) { null }
    }

    private fun btnName(w: String) = when (w) { "mic" -> "녹음"; "end" -> "끊기"; "spk" -> "스피커"; else -> "통화" }
}
