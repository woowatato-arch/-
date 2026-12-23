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
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/**
 * 휴대폰 얼굴 인식이 실패했을 때만: 카메라를 켜서 얼굴이 잘 보이는 위치로 안내한다.
 * - 펼침: 안쪽 화면 위 앞면 카메라 / 접힘: 커버 화면 옆 바깥(뒷면) 카메라
 * - 얼굴이 가운데에 잘 보이면(0.5초 유지) 카메라를 끄고 끝 → 그다음 휴대폰 얼굴 인식으로 잠금 해제
 * - 카메라는 휴대폰 얼굴 인식과 동시에 쓰면 부딪히므로, 확인이 끝나면 반드시 먼저 놓는다
 */
@Suppress("DEPRECATION")
class FaceCheck(
    private val act: Activity,
    private val box: FrameLayout,
    private val msg: TextView,
    private val folded: Boolean,
    private val maxMs: Long = 8000,
    private val onDone: (found: Boolean) -> Unit,
) : TextureView.SurfaceTextureListener {
    private val h = Handler(Looper.getMainLooper())
    private var cam: Camera? = null
    private var orient = 0
    private val tv = TextureView(act)
    private val frame = View(act)
    private var lastFace = 0L
    private var goodSince = 0L
    private var dark = false
    private var lastLuma = 0L
    private var finished = false
    private var everSaw = false
    val running get() = !finished

    fun start() {
        if (act.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { fail("카메라 권한이 없어요"); return }
        val dp = act.resources.displayMetrics.density
        tv.surfaceTextureListener = this
        if (folded) tv.scaleX = -1f   // 바깥 카메라도 거울처럼 보이게
        frame.background = GradientDrawable().apply { setStroke((4 * dp).toInt(), Color.parseColor("#E5A23B")); cornerRadius = 20 * dp }
        box.removeAllViews()
        box.addView(tv, FrameLayout.LayoutParams(-1, -1))
        box.addView(frame, FrameLayout.LayoutParams(-1, -1))
        box.visibility = View.VISIBLE
        msg.text = if (folded) "커버 화면 옆 카메라로 얼굴을 확인할게요" else "▲ 화면 위쪽 카메라로 얼굴을 확인할게요"
        h.postDelayed({ if (!finished) finish(everSaw) }, maxMs)
        h.postDelayed(watchdog, 1500)
        // 2.5초 안에 미리보기 판이 안 생기면 이 화면이 실제로 보이지 않는 것 (예: 접힌 상태에서 안쪽 화면에 뜸)
        h.postDelayed({ if (!finished && cam == null) fail("카메라 미리보기가 만들어지지 않았어요 (호출 화면이 보이지 않는 화면에 떴어요)") }, 2500)
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, hh: Int) { open(st) }
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, hh: Int) {}
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { release(); return true }
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    private fun open(st: SurfaceTexture) {
        if (cam != null || finished) return
        try {
            val info = Camera.CameraInfo()
            val want = if (folded) Camera.CameraInfo.CAMERA_FACING_BACK else Camera.CameraInfo.CAMERA_FACING_FRONT
            var id = -1
            for (i in 0 until Camera.getNumberOfCameras()) { Camera.getCameraInfo(i, info); if (info.facing == want) { id = i; break } }
            if (id < 0) { fail("${if (folded) "바깥" else "앞면"} 카메라를 찾지 못했어요"); return }
            Camera.getCameraInfo(id, info)
            val rot = when (act.windowManager.defaultDisplay.rotation) {
                Surface.ROTATION_90 -> 90; Surface.ROTATION_180 -> 180; Surface.ROTATION_270 -> 270; else -> 0 }
            orient = if (folded) (info.orientation - rot + 360) % 360 else (360 - (info.orientation + rot) % 360) % 360
            val c = Camera.open(id)
            c.setDisplayOrientation(orient)
            val prm = c.parameters
            prm.supportedPreviewSizes.minByOrNull { Math.abs(it.width * it.height - 640 * 480) }?.let { prm.setPreviewSize(it.width, it.height) }
            c.parameters = prm
            c.setPreviewTexture(st)
            c.setPreviewCallback { data, camera ->
                val now = System.currentTimeMillis()
                if (now - lastLuma < 500 || data == null) return@setPreviewCallback
                lastLuma = now
                val sz = camera.parameters.previewSize
                val n = sz.width * sz.height
                var sum = 0L; var cnt = 0; var i = 0
                while (i < n && i < data.size) { sum += (data[i].toInt() and 255); cnt++; i += 97 }
                dark = cnt > 0 && sum / cnt < 55
            }
            c.setFaceDetectionListener { faces, _ -> onFaces(faces) }
            c.startPreview()
            cam = c
            if (c.parameters.maxNumDetectedFaces > 0) c.startFaceDetection() else finish(false)
        } catch (e: Exception) { fail("카메라를 켜지 못했어요 (${e.javaClass.simpleName}: ${e.message ?: ""})") }
    }

    private fun fail(why: String) {
        Prefs(act).log("error", "얼굴 확인: $why", null, false)
        ListenService.emit(org.json.JSONObject().put("type", "log"))
        finish(false)
    }

    private val watchdog = object : Runnable {
        override fun run() {
            if (finished) return
            if (System.currentTimeMillis() - lastFace > 1200) {
                say(if (dark) "너무 어두워요 · 밝은 곳으로 가 주세요"
                    else if (folded) "얼굴이 안 보여요 · 커버 화면 옆 카메라(렌즈 두 개)를 보세요"
                    else "얼굴이 안 보여요 · 화면 위쪽 가운데 카메라를 보세요", false)
            }
            h.postDelayed(this, 700)
        }
    }

    private fun onFaces(faces: Array<Camera.Face>?) {
        if (finished) return
        val f = faces?.maxByOrNull { it.rect.width() * it.rect.height() } ?: return
        lastFace = System.currentTimeMillis(); everSaw = true
        val m = Matrix()
        m.setScale(if (folded) 1f else -1f, 1f)
        m.postRotate(orient.toFloat())
        m.postScale(tv.width / 2000f, tv.height / 2000f)
        m.postTranslate(tv.width / 2f, tv.height / 2f)
        val r = RectF(f.rect); m.mapRect(r)
        var cx = r.centerX() / tv.width - 0.5f
        if (folded) cx = -cx
        val cy = r.centerY() / tv.height - 0.5f
        val size = r.width() / tv.width
        val t = when {
            dark -> "너무 어두워요 · 밝은 곳으로 가 주세요"
            size < 0.28f -> "조금 더 가까이 와 주세요"
            size > 0.80f -> "조금 더 멀리 떨어져 주세요"
            cy < -0.18f -> "휴대폰을 조금 위로 들어 주세요"
            cy > 0.18f -> "휴대폰을 조금 아래로 내려 주세요"
            cx < -0.18f -> "휴대폰을 조금 왼쪽으로 옮겨 주세요"
            cx > 0.18f -> "휴대폰을 조금 오른쪽으로 옮겨 주세요"
            else -> null
        }
        if (t == null) {
            if (goodSince == 0L) goodSince = System.currentTimeMillis()
            say("✓ 얼굴이 잘 보여요 · 잠금을 풀게요", true)
            if (System.currentTimeMillis() - goodSince > 500) finish(true)
        } else { goodSince = 0L; say(t, false) }
    }

    private fun say(t: String, good: Boolean) = act.runOnUiThread {
        if (finished) return@runOnUiThread
        msg.text = t
        msg.setTextColor(Color.parseColor(if (good) "#1F9D62" else "#5F6B63"))
        (frame.background as? GradientDrawable)?.setStroke((4 * act.resources.displayMetrics.density).toInt(),
            Color.parseColor(if (good) "#1F9D62" else "#E5A23B"))
    }

    /** 카메라를 놓고 화면에서 미리보기를 치운 뒤 알린다 */
    private fun finish(found: Boolean) {
        if (finished) return
        finished = true
        h.removeCallbacksAndMessages(null)
        release()
        act.runOnUiThread {
            box.removeAllViews(); box.visibility = View.GONE
            if (!found) msg.text = "얼굴을 확인하지 못했어요 · 그래도 잠금 해제를 시도할게요"
            onDone(found)
        }
    }

    fun cancel() { finished = true; h.removeCallbacksAndMessages(null); release() }

    private fun release() {
        cam?.let {
            try { it.setPreviewCallback(null); it.stopFaceDetection() } catch (_: Exception) {}
            try { it.stopPreview(); it.release() } catch (_: Exception) {}
        }
        cam = null
    }
}
