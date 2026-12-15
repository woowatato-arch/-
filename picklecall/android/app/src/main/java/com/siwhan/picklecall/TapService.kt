package com.siwhan.picklecall

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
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

    private val h = Handler(Looper.getMainLooper())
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
        val m = resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    private fun learn(e: AccessibilityEvent) {
        val src = e.source ?: return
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
