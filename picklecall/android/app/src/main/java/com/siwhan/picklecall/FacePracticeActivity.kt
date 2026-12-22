package com.siwhan.picklecall

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.Camera
import android.os.Bundle
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

/**
 * 얼굴 위치 연습: 앞면 카메라로 얼굴을 보면서 "조금 위로 / 오른쪽으로 / 더 가까이" 같은 안내를 실시간으로 보여 준다.
 * 실제 잠금 해제 때는 카메라를 쓰지 않는다 (휴대폰 얼굴 인식과 카메라가 부딪히지 않게).
 * 얼굴 찾기는 휴대폰 카메라에 들어 있는 얼굴 검출 기능을 쓴다 (따로 받는 것 없음).
 */
@Suppress("DEPRECATION")
class FacePracticeActivity : Activity(), TextureView.SurfaceTextureListener {
    private var cam: Camera? = null
    private var camId = -1
    private var orient = 0
    private lateinit var tv: TextureView
    private lateinit var msg: TextView
    private lateinit var frame: View
    private var lastFace = 0L
    private var dark = false
    private var lastLuma = 0L
    private var goodSince = 0L
    /** 접힘 모드: 커버 화면 옆 바깥 카메라(뒷면)로 / 펼침 모드: 안쪽 화면 위 앞면 카메라로 */
    private var foldedMode = false
    private lateinit var cameraMark: TextView
    private lateinit var bUnfold: TextView
    private lateinit var bFold: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = 1f }
        val dp = resources.displayMetrics.density
        foldedMode = isFolded()
        val root = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        tv = TextureView(this).apply { surfaceTextureListener = this@FacePracticeActivity }
        // 미리보기는 화면 위쪽(카메라 가까이)에 둔다
        val dm0 = resources.displayMetrics
        // 커버 화면처럼 작은 화면에서도 들어가게 (세로의 절반 안쪽)
        val boxW = minOf(dm0.widthPixels * 0.78f, dm0.heightPixels * 0.42f * 0.75f).toInt()
        val box = FrameLayout(this)
        box.addView(tv, FrameLayout.LayoutParams(boxW, (boxW * 4 / 3f).toInt()))
        frame = View(this).apply {
            background = GradientDrawable().apply { setStroke((4 * dp).toInt(), Color.parseColor("#C7CFC9")); cornerRadius = 22 * dp }
        }
        box.addView(frame, FrameLayout.LayoutParams(boxW, (boxW * 4 / 3f).toInt()))
        root.addView(box, FrameLayout.LayoutParams(boxW, (boxW * 4 / 3f).toInt(), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = (92 * dp).toInt() })
        cameraMark = TextView(this).apply { textSize = 13f; setTextColor(Color.parseColor("#5F6B63")); gravity = Gravity.CENTER }
        root.addView(cameraMark, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = (62 * dp).toInt() })
        // 펼침 / 접힘 고르기 (자동으로 맞춰지지만 직접 바꿀 수도 있음)
        val seg = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun chip(t: String, onClick: () -> Unit) = TextView(this).apply {
            text = t; textSize = 14f; gravity = Gravity.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt())
            setOnClickListener { onClick() }
        }
        bUnfold = chip("📖 펼쳤을 때") { switchMode(false) }
        bFold = chip("📕 접었을 때") { switchMode(true) }
        seg.addView(bUnfold); seg.addView(View(this), android.widget.LinearLayout.LayoutParams((8 * dp).toInt(), 1)); seg.addView(bFold)
        root.addView(seg, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = (14 * dp).toInt() })
        drawMode()
        msg = TextView(this).apply {
            text = "카메라를 켜는 중…"; textSize = 21f; setTextColor(Color.parseColor("#17211B")); gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding((20 * dp).toInt(), 0, (20 * dp).toInt(), 0)
        }
        root.addView(msg, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = (110 * dp).toInt() })
        val close = TextView(this).apply {
            text = "닫기"; textSize = 16f; setTextColor(Color.parseColor("#5F6B63")); gravity = Gravity.CENTER
            setPadding(0, (14 * dp).toInt(), 0, (14 * dp).toInt())
            setOnClickListener { finish() }
        }
        root.addView(close, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = (36 * dp).toInt() })
        setContentView(root)
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 7)
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, g: IntArray) {
        if (rc == 7) {
            if (g.firstOrNull() == PackageManager.PERMISSION_GRANTED) { if (tv.isAvailable) open(tv.surfaceTexture!!) }
            else msg.text = "카메라 권한이 있어야 연습할 수 있어요"
        }
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(st)
    }
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { close(); return true }
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    private fun open(st: SurfaceTexture) {
        if (cam != null) return
        try {
            val info = Camera.CameraInfo()
            // 펼침: 앞면 카메라 / 접힘: 커버 화면 쪽 바깥(뒷면) 카메라
            val want = if (foldedMode) Camera.CameraInfo.CAMERA_FACING_BACK else Camera.CameraInfo.CAMERA_FACING_FRONT
            camId = -1
            for (i in 0 until Camera.getNumberOfCameras()) {
                Camera.getCameraInfo(i, info)
                if (info.facing == want) { camId = i; break }
            }
            if (camId < 0) { msg.text = "카메라를 찾지 못했어요"; return }
            Camera.getCameraInfo(camId, info)
            val rot = when ((if (android.os.Build.VERSION.SDK_INT >= 30) display?.rotation else null) ?: windowManager.defaultDisplay.rotation) {
                Surface.ROTATION_90 -> 90; Surface.ROTATION_180 -> 180; Surface.ROTATION_270 -> 270; else -> 0 }
            orient = if (foldedMode) (info.orientation - rot + 360) % 360
                     else (360 - (info.orientation + rot) % 360) % 360
            // 바깥 카메라는 거울처럼 보이게 좌우를 뒤집어 보여 준다 (앞면 카메라와 같은 느낌)
            tv.scaleX = if (foldedMode) -1f else 1f
            val c = Camera.open(camId)
            c.setDisplayOrientation(orient)
            val prm = c.parameters
            prm.supportedPreviewSizes.minByOrNull { Math.abs(it.width * it.height - 640 * 480) }?.let { prm.setPreviewSize(it.width, it.height) }
            c.parameters = prm
            c.setPreviewTexture(st)
            // 밝기: 미리보기 화면의 평균 밝기(0~255)를 0.5초마다 잰다
            c.setPreviewCallback { data, camera ->
                val now = System.currentTimeMillis()
                if (now - lastLuma < 500 || data == null) return@setPreviewCallback
                lastLuma = now
                val sz = camera.parameters.previewSize
                val n = sz.width * sz.height
                var sum = 0L; var cnt = 0
                var i = 0
                while (i < n && i < data.size) { sum += (data[i].toInt() and 255); cnt++; i += 97 }
                dark = cnt > 0 && sum / cnt < 55
            }
            c.setFaceDetectionListener { faces, _ -> onFaces(faces) }
            c.startPreview()
            if (c.parameters.maxNumDetectedFaces > 0) c.startFaceDetection()
            else msg.text = "이 휴대폰은 얼굴 위치 안내를 지원하지 않아요"
            cam = c
            msg.text = "얼굴을 화면 가운데 틀에 맞춰 주세요"
            tv.postDelayed(watchdog, 1500)
        } catch (e: Exception) {
            msg.text = "카메라를 열지 못했어요 (다른 앱이 쓰는 중일 수 있어요)"
        }
    }

    /** 얼굴이 한동안 안 보이면 안내 */
    private val watchdog = object : Runnable {
        override fun run() {
            if (cam == null) return
            if (System.currentTimeMillis() - lastFace > 1200) {
                show(if (dark) "너무 어두워요 · 밝은 곳으로 가 주세요"
                     else if (foldedMode) "얼굴이 안 보여요 · 커버 화면 옆 카메라(렌즈 두 개)를 정면으로 보세요"
                     else "얼굴이 안 보여요 · 화면 위쪽 가운데 카메라를 정면으로 보세요", false)
            }
            tv.postDelayed(this, 700)
        }
    }

    private fun onFaces(faces: Array<Camera.Face>?) {
        val f = faces?.maxByOrNull { it.rect.width() * it.rect.height() } ?: return
        lastFace = System.currentTimeMillis()
        // 카메라 좌표(-1000~1000) → 미리보기 화면 좌표
        val m = Matrix()
        m.setScale(if (foldedMode) 1f else -1f, 1f)   // 앞면 카메라는 시스템이 거울처럼 좌우 반전해 보여 줌
        m.postRotate(orient.toFloat())
        m.postScale(tv.width / 2000f, tv.height / 2000f)
        m.postTranslate(tv.width / 2f, tv.height / 2f)
        val r = RectF(f.rect); m.mapRect(r)
        var cx = r.centerX() / tv.width - 0.5f      // -0.5(왼쪽) ~ 0.5(오른쪽)
        if (foldedMode) cx = -cx                    // 화면에 뒤집어 보여 주므로 같이 뒤집기
        val cy = r.centerY() / tv.height - 0.5f     // -0.5(위) ~ 0.5(아래)
        val size = r.width() / tv.width             // 얼굴 너비 비율
        val t = when {
            dark -> "너무 어두워요 · 밝은 곳으로 가 주세요"
            size < 0.30f -> "조금 더 가까이 와 주세요"
            size > 0.75f -> "조금 더 멀리 떨어져 주세요"
            cy < -0.14f -> "얼굴이 위에 있어요 · 휴대폰을 조금 위로 들어 주세요"
            cy > 0.14f -> "얼굴이 아래에 있어요 · 휴대폰을 조금 아래로 내려 주세요"
            cx < -0.14f -> "얼굴이 왼쪽에 있어요 · 휴대폰을 조금 왼쪽으로 옮겨 주세요"
            cx > 0.14f -> "얼굴이 오른쪽에 있어요 · 휴대폰을 조금 오른쪽으로 옮겨 주세요"
            else -> null
        }
        if (t == null) {
            if (goodSince == 0L) goodSince = System.currentTimeMillis()
            show("✓ 좋아요! 이 위치·거리에서 잠금이 잘 풀려요", true)
        } else { goodSince = 0L; show(t, false) }
    }

    private fun switchMode(f: Boolean) {
        if (f == foldedMode) return
        foldedMode = f; drawMode(); close()
        msg.text = "카메라를 바꾸는 중…"
        if (tv.isAvailable && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(tv.surfaceTexture!!)
    }

    private fun drawMode() {
        val dp = resources.displayMetrics.density
        fun style(v: TextView, on: Boolean) {
            v.setTextColor(Color.parseColor(if (on) "#FFFFFF" else "#5F6B63"))
            v.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (on) "#1F9D62" else "#EEF2EF")); cornerRadius = 18 * dp }
        }
        style(bUnfold, !foldedMode); style(bFold, foldedMode)
        cameraMark.text = if (foldedMode) "접힘: 커버 화면 옆 바깥 카메라(렌즈 두 개)로 봐요 · 휴대폰을 접은 채 커버 화면을 얼굴 쪽으로"
                          else "▲ 펼침: 카메라는 화면 위쪽 가운데예요"
    }

    /** 플립이 접혀 있는지 (안쪽 큰 화면이 꺼져 있거나 이 화면이 커버 화면에 떠 있으면) */
    private fun isFolded(): Boolean = try {
        val dm = getSystemService(android.hardware.display.DisplayManager::class.java)
        val main = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val myId = if (android.os.Build.VERSION.SDK_INT >= 30) display?.displayId ?: 0 else 0
        dm.displays.size > 1 && (main == null || main.state != android.view.Display.STATE_ON || myId != android.view.Display.DEFAULT_DISPLAY)
    } catch (_: Exception) { false }

    private fun show(t: String, good: Boolean) = runOnUiThread {
        msg.text = t
        msg.setTextColor(Color.parseColor(if (good) "#1F9D62" else "#17211B"))
        (frame.background as GradientDrawable).setStroke((4 * resources.displayMetrics.density).toInt(),
            Color.parseColor(if (good) "#1F9D62" else "#E5A23B"))
    }

    private fun close() {
        tv.removeCallbacks(watchdog)
        cam?.let { try { it.setPreviewCallback(null); it.stopFaceDetection() } catch (_: Exception) {}
            try { it.stopPreview(); it.release() } catch (_: Exception) {} }
        cam = null
    }

    override fun onPause() { close(); super.onPause() }
    override fun onResume() { super.onResume(); if (::tv.isInitialized && tv.isAvailable && cam == null &&
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(tv.surfaceTexture!!) }
}
