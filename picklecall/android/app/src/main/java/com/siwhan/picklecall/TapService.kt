package com.siwhan.picklecall

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject

/**
 * '전화줘' 명령 직후에만, 고른 앱(피클) 화면에서 정해 둔 버튼 글자('통화하기')를 찾아 눌러 준다.
 * (구글 '음성 액세스'처럼 화면의 버튼 이름으로 누르는 방식)
 */
class TapService : AccessibilityService() {

    companion object {
        @Volatile private var inst: TapService? = null
        @Volatile private var pkg: String? = null
        @Volatile private var steps: List<String> = emptyList()
        @Volatile private var step = 0
        @Volatile private var deadline = 0L
        @Volatile private var lastTap = 0L
        private var appCtx: Context? = null
        @Volatile private var teachPkg: String? = null
        @Volatile private var teachUntil = 0L
        @Volatile private var shownAt = 0L

        /** 다음에 사용자가 대상 앱에서 누르는 버튼을 '통화 버튼'으로 기억한다 (1분 동안) */
        fun teach(ctx: Context, target: String): Boolean {
            appCtx = ctx.applicationContext
            if (inst == null) return false
            pkg = null
            teachPkg = target; teachUntil = System.currentTimeMillis() + 60000
            // 피클이 뜬 뒤 화면 위에 안내 막을 띄워, 누른 자리를 기억한다
            inst?.h?.postDelayed({ inst?.showTeachOverlay() }, 1800)
            return true
        }

        fun arm(ctx: Context, target: String, texts: String) {
            appCtx = ctx.applicationContext
            steps = texts.split(',', '>', '→').map { it.trim() }.filter { it.isNotEmpty() }
            if (steps.isEmpty()) return
            step = 0; lastTap = 0; shownAt = 0; deadline = System.currentTimeMillis() + 45000
            pkg = target
            if (inst == null) {
                done(false, "접근성 '버튼 자동 누르기'가 꺼져 있어 '${steps[0]}'을(를) 누르지 못했어요")
            } else inst?.kick()
        }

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
            pkg = null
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
    override fun onDestroy() { if (inst === this) inst = null; super.onDestroy() }
    override fun onInterrupt() {}

    fun kick() { h.removeCallbacks(tick); h.postDelayed(tick, 300) }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null) return
        val tp = teachPkg
        if (tp != null) {
            if (System.currentTimeMillis() > teachUntil) teachPkg = null
            else if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && e.packageName?.toString() == tp) learn(e)
            return
        }
        val target = pkg ?: return
        if (e.packageName?.toString() == target) {
            if (shownAt == 0L) shownAt = System.currentTimeMillis()
            tryTap()
        }
    }

    private fun screen(): Pair<Int, Int> {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val b = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
            return b.width() to b.height()
        }
        val m = resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    /** 반투명 안내 막: 사용자가 누른 위치를 '통화 버튼'으로 저장 */
    fun showTeachOverlay() {
        if (teachPkg == null || overlay != null) return
        val wm = getSystemService(WindowManager::class.java)
        val dp = resources.displayMetrics.density
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#55000000")) }
        val tip = TextView(this).apply {
            text = "📞 통화 버튼 자리를 눌러 주세요\n(위쪽 이 글씨를 누르면 취소)"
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
        hideOverlay(); teachPkg = null
        val p = Prefs(this)
        val (w, hh) = screen()
        p.tapFx = x / w; p.tapFy = y / hh
        // 그 자리에 있는 버튼의 ID·설명도 함께 기억 (화면 배치가 조금 바뀌어도 찾게)
        var best: AccessibilityNodeInfo? = null; var bestArea = Int.MAX_VALUE
        for (root in roots(target)) walk(root) { n ->
            val r = Rect(); n.getBoundsInScreen(r)
            if (n.isClickable && n.isVisibleToUser && r.contains(x.toInt(), y.toInt())) {
                val a = r.width() * r.height()
                if (a in 1 until bestArea) { best = n; bestArea = a }
            }
        }
        p.tapId = best?.viewIdResourceName ?: ""
        p.tapDesc = (best?.contentDescription ?: best?.text ?: "").toString().trim()
        val name = p.tapDesc.ifEmpty { "아이콘 버튼" }
        p.log("tap", "통화 버튼을 배웠어요: $name (화면 ${(p.tapFx * 100).toInt()}%, ${(p.tapFy * 100).toInt()}%)", null, true)
        ListenService.emit(JSONObject().put("type", "taught").put("name", name))
        try {
            startActivity(android.content.Intent(this, MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (_: Exception) {}
    }

    private fun walk(n: AccessibilityNodeInfo, depth: Int = 0, f: (AccessibilityNodeInfo) -> Unit) {
        if (depth > 40) return
        f(n)
        for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1, f) }
    }

    /**
     * 알려 주지 않았을 때 자동으로 통화 버튼 찾기
     * 1) 설명·ID에 '통화/전화/call/phone'이 있는 버튼
     * 2) 메시지 입력창과 같은 줄에서 맨 오른쪽 버튼 (피클: + 입력창 🎤 📞)
     */
    private fun autoFind(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val clicks = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        var edit: Rect? = null
        walk(root) { n ->
            if (!n.isVisibleToUser) return@walk
            val r = Rect(); n.getBoundsInScreen(r)
            if (n.className?.toString()?.contains("EditText") == true) edit = r
            if (n.isClickable) clicks += n to r
        }
        val kw = Regex("통화|전화|call|phone", RegexOption.IGNORE_CASE)
        clicks.firstOrNull { (n, _) ->
            kw.containsMatchIn("${n.contentDescription ?: ""} ${n.text ?: ""} ${n.viewIdResourceName ?: ""}")
        }?.let { return it.first }
        val e = edit ?: return null
        return clicks.filter { (_, r) -> r.centerY() in (e.top - 40)..(e.bottom + 40) && r.left >= e.right - 10 }
            .maxByOrNull { it.second.right }?.first
    }

    private fun learn(e: AccessibilityEvent) {
        val src = e.source ?: return
        hideOverlay()
        val p = Prefs(this)
        val r = Rect(); src.getBoundsInScreen(r)
        val (w, h) = screen()
        p.tapId = src.viewIdResourceName ?: ""
        p.tapDesc = (src.contentDescription ?: src.text ?: e.contentDescription ?: "").toString().trim()
        if (!r.isEmpty && w > 0 && h > 0) { p.tapFx = r.exactCenterX() / w; p.tapFy = r.exactCenterY() / h }
        teachPkg = null
        val where = "화면 ${(p.tapFx * 100).toInt()}%, ${(p.tapFy * 100).toInt()}% 위치"
        val name = p.tapDesc.ifEmpty { "아이콘 버튼" }
        p.log("tap", "통화 버튼을 배웠어요: $name ($where)", null, true)
        ListenService.emit(JSONObject().put("type", "taught").put("name", name))
        // 배운 뒤 피클 호출 화면으로 돌아간다
        try {
            startActivity(android.content.Intent(this, MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (_: Exception) {}
    }

    /** 배워 둔 버튼 찾기: 버튼 ID → 버튼 설명 → 같은 위치 톡 누르기 */
    private fun learnedTap(root: AccessibilityNodeInfo, now: Long): Boolean {
        val p = Prefs(this)
        if (!p.tapLearned) return false
        if (p.tapId.isNotEmpty()) {
            root.findAccessibilityNodeInfosByViewId(p.tapId).firstOrNull { it.isVisibleToUser }?.let { if (press(it)) return true }
        }
        if (p.tapDesc.isNotEmpty()) {
            root.findAccessibilityNodeInfosByText(p.tapDesc).firstOrNull { it.isVisibleToUser }?.let { if (press(it)) return true }
        }
        // 화면이 다 그려지도록 앱이 뜬 뒤 2.5초 기다렸다가 같은 자리를 누른다
        if (p.tapFx >= 0f && shownAt > 0 && now - shownAt > 2500) {
            val (w, h) = screen()
            return tapAt(p.tapFx * w, p.tapFy * h)
        }
        return false
    }

    private fun tapAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null)
    }

    private fun roots(target: String): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        try { windows?.forEach { w -> w.root?.let { if (it.packageName?.toString() == target) out.add(it) } } } catch (_: Exception) {}
        rootInActiveWindow?.let { if (it.packageName?.toString() == target) out.add(it) }
        return out
    }

    private fun tryTap() {
        val target = pkg ?: return
        val now = System.currentTimeMillis()
        val want = steps.getOrNull(step) ?: return
        if (now > deadline) { done(false, "'$want' 버튼을 찾지 못했어요 · 설정에서 '통화 버튼 알려주기'를 해 주세요"); return }
        if (now - lastTap < 1200) return
        val last = step == steps.size - 1
        // 직접 알려 준 버튼이 있으면 마지막 단계는 그것만 누른다 (대화 글자 '통화하기'를 잘못 누르지 않게)
        if (last && Prefs(this).tapLearned) {
            for (root in roots(target)) {
                if (learnedTap(root, now)) {
                    lastTap = now; step++
                    done(true, "배워 둔 통화 버튼을 눌렀어요"); return
                }
            }
            return
        }
        if (last && shownAt > 0 && now - shownAt > 2000) {
            for (root in roots(target)) {
                val a = autoFind(root) ?: continue
                if (press(a)) {
                    lastTap = now; step++
                    done(true, "통화 버튼을 자동으로 찾아 눌렀어요 (${a.contentDescription ?: "입력창 오른쪽 버튼"})"); return
                }
            }
        }
        for (root in roots(target)) {
            val found = root.findAccessibilityNodeInfosByText(want).filter { it.isVisibleToUser }
            val node = found.firstOrNull { (it.text?.toString() ?: it.contentDescription?.toString())?.trim() == want }
                ?: found.firstOrNull() ?: continue
            if (press(node)) {
                lastTap = now
                step++
                if (step >= steps.size) done(true, "'${steps.joinToString(" → ")}' 자동으로 눌렀어요")
                else deadline = now + 10000
                return
            }
        }
    }

    private fun press(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        // 눌리는 부모가 없으면 그 자리를 손가락처럼 톡 누른다
        val r = Rect(); node.getBoundsInScreen(r)
        if (r.isEmpty) return false
        return tapAt(r.exactCenterX(), r.exactCenterY())
    }
}
