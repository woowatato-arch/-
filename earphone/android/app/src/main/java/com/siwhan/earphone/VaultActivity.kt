package com.siwhan.earphone

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 이어폰 보관함 (v1.1)
 *  - 이어폰으로 찍어 이어폰 메모리에 저장된 사진·동영상만 보관 (검색용 작은 사진·녹음은 넣지 않음)
 *  - [이어폰에서 가져오기]: 블루투스로 와이파이 켜기 → 이어폰 와이파이에 붙기 → 목록 → 새 파일 받기
 *    → (허락하면) 이어폰에서 지우기 → 와이파이 끄기
 *  - 격자 화면, 누르면 크게 보기·재생, 길게 눌러 여러 개 고르기 → 앱에서 지우기 / 서버에 올리기
 *  - 앱에서 지우기는 이 앱 안의 복사본만 지운다
 */
class VaultActivity : Activity() {

    companion object {
        const val PREF_PASS = "ear_wifi_pass"
        const val PREF_SSID = "ear_wifi_ssid"
        const val PREF_DEL_OK = "ear_delete_ok"          // 지우기 주소가 확인됐는지 (첫 시험은 1개만)
        const val PREF_DEL_IDX = "ear_delete_idx"        // 확인된 지우기 후보 번호
        const val PREF_REMOVED = "vault_removed"         // 앱에서 지운 파일 이름 (다시 가져오지 않음)
        const val PREF_UPLOADED = "vault_uploaded"
        fun dir(a: Activity) = File(a.getExternalFilesDir(null), "vault").apply { mkdirs() }
    }

    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("earphone", MODE_PRIVATE) }
    private val pool = Executors.newFixedThreadPool(2)
    private val thumbs = object : LruCache<String, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount }
    private val chosen = LinkedHashSet<String>()
    private var selecting = false
    @Volatile private var busy = false

    private val C_PRIMARY = Color.parseColor("#2F6BFF")   // v1.4 렌즈 파랑
    private val C_DARK = Color.parseColor("#12151C")      // 그래파이트
    private val C_TINT = Color.parseColor("#E8EFFF")
    private val C_BG = Color.parseColor("#F3F7FB")        // 얼음빛
    private val C_TEXT = Color.parseColor("#12151C")
    private val C_SUB = Color.parseColor("#5B6472")
    private val C_WARN = Color.parseColor("#D9483B")

    private lateinit var status: TextView
    private lateinit var grid: LinearLayout
    private lateinit var importBtn: TextView
    private lateinit var selBar: LinearLayout
    private lateinit var selInfo: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(c: Int, r: Int = 14) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun tv(t: String, size: Float, color: Int = C_TEXT, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD)
    }
    private fun pill(t: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = t; textSize = 15f; gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD); maxLines = 1
        setTextColor(if (primary) Color.WHITE else C_PRIMARY); background = round(if (primary) C_DARK else C_TINT)
        isClickable = true; setOnClickListener { onClick() }
    }
    private fun log(s: String) = EarBridge.log("📁 $s")
    private fun say(s: String) = main.post { status.text = s; status.setTextColor(if (s.startsWith("❌") || s.startsWith("⚠")) C_WARN else C_TEXT) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = C_BG
        if (Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C_BG) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(10), dp(12), dp(4)) }
        top.addView(tv("‹", 30f, C_DARK, true).apply { setPadding(dp(10), 0, dp(12), 0); isClickable = true; setOnClickListener { finish() } })
        top.addView(tv("이어폰 보관함", 22f, C_DARK, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(top)

        val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(8)) }
        head.addView(tv("이어폰으로 찍은 사진·동영상만 모아요. 검색용 사진은 들어오지 않아요.", 14f, C_SUB))
        importBtn = pill("⬇  이어폰에서 바로 가져오기 (비밀번호 필요)", false) { startImport() }
        // v1.3: 제조사 앱을 열어 다운로드 → 돌아오면 자동으로 갤러리에서 담기
        head.addView(pill("📲  제조사 앱에서 받아 오기", true) { openGlassX() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)).apply { topMargin = dp(10) })
        head.addView(tv("제조사 앱 › 스마트 › 앨범 › ✏ › 전체 선택 › 다운로드 → 이 앱으로 돌아오면 자동으로 담겨요", 13f, C_SUB).apply { setPadding(dp(2), dp(6), 0, 0) })
        // v1.2: 비밀번호를 모를 때 — 제조사 앱으로 갤러리에 받은 이어폰 파일(DH-…)을 담기
        head.addView(pill("🖼  갤러리에서 가져오기", false) { startGallery() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
        head.addView(importBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
        status = tv("", 14f).apply { setPadding(dp(2), dp(8), 0, 0) }
        head.addView(status)
        root.addView(head)

        // 고르기 막대
        selBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(8)); visibility = View.GONE }
        selInfo = tv("", 15f, C_DARK, true)
        selBar.addView(selInfo, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        selBar.addView(pill("☁ 올리기", false) { uploadChosen() }, LinearLayout.LayoutParams(dp(92), dp(44)).apply { marginEnd = dp(6) })
        selBar.addView(pill("🗑 지우기", false) { deleteChosen() }, LinearLayout.LayoutParams(dp(92), dp(44)).apply { marginEnd = dp(6) })
        selBar.addView(pill("취소", false) { endSelect() }, LinearLayout.LayoutParams(dp(64), dp(44)))
        root.addView(selBar)

        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), dp(24)) }
        root.addView(ScrollView(this).apply { addView(grid) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        refresh()
        say(if (EarBridge.connected) "새로 찍은 것을 받으려면 [이어폰에서 가져오기]를 눌러요" else "⚠ 이어폰이 연결돼 있지 않아요 · 홈에서 연결한 뒤 가져올 수 있어요")
    }

    override fun onDestroy() { pool.shutdownNow(); super.onDestroy() }

    // ---------------- 제조사 앱에서 받아 오기 (v1.3) ----------------
    private val GLASSX = "com.glassx.app"
    private var autoGallery = false

    private fun openGlassX() {
        val i = packageManager.getLaunchIntentForPackage(GLASSX)
        if (i == null) { say("⚠ 제조사 앱(GlassX)을 찾지 못했어요 · 설치돼 있는지 확인해 주세요"); return }
        autoGallery = true
        log("제조사 앱 열기 → 돌아오면 자동으로 갤러리에서 담기")
        startActivity(i)
    }

    override fun onResume() {
        super.onResume()
        if (autoGallery) {
            autoGallery = false
            main.postDelayed({ startGallery(afterGlassX = true) }, 600)
        }
    }

    /** 제조사 앱이 이어폰 블루투스를 계속 잡고 있으면 우리 앱이 못 붙음 → 강제 중지 화면을 연다 */
    private fun offerStopGlassX() = main.post {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("제조사 앱을 꺼 둘까요?")
            .setMessage("제조사 앱이 켜져 있으면 이어폰을 붙잡고 있어서 이 앱의 \"Hi Luma\"·사진 질문이 안 될 수 있어요. 다음 화면에서 [강제 중지]를 눌러 주세요.")
            .setPositiveButton("강제 중지 화면 열기") { _, _ ->
                runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$GLASSX"))) }
            }.setNegativeButton("나중에", null).show()
    }

    // ---------------- 격자 ----------------
    private fun files(): List<File> = (dir(this).listFiles { f -> f.isFile && !f.name.endsWith(".part") } ?: emptyArray())
        .filter { EarCam.Media("x/" + it.name).let { m -> m.isPhoto || m.isVideo } }
        .sortedByDescending { EarCam.takenAt(it.name) ?: it.lastModified() }

    private fun refresh() {
        grid.removeAllViews()
        val list = files()
        if (list.isEmpty()) {
            grid.addView(tv("아직 없어요.\n[이어폰에서 가져오기]를 누르면 이어폰에 저장된 사진·동영상을 받아와요.", 15f, C_SUB).apply { setPadding(dp(4), dp(24), 0, 0); setLineSpacing(0f, 1.3f) })
            return
        }
        val dayF = SimpleDateFormat("yyyy년 M월 d일", Locale.KOREA)
        val up = prefs.getStringSet(PREF_UPLOADED, emptySet()) ?: emptySet()
        list.groupBy { dayF.format(Date(EarCam.takenAt(it.name) ?: it.lastModified())) }.forEach { (day, items) ->
            grid.addView(tv(day, 15f, C_DARK, true).apply { setPadding(dp(4), dp(14), 0, dp(6)) })
            items.chunked(3).forEach { row ->
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.forEach { f -> r.addView(cell(f, f.name in up), LinearLayout.LayoutParams(0, dp(116), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }) }
                repeat(3 - row.size) { r.addView(View(this), LinearLayout.LayoutParams(0, dp(116), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }) }
                grid.addView(r)
            }
        }
        selInfo.text = "${chosen.size}개 고름"
    }

    private fun cell(f: File, uploaded: Boolean): View {
        val isVideo = f.name.endsWith(".mp4", true) || f.name.endsWith(".mov", true)
        val box = FrameLayout(this).apply { background = round(Color.parseColor("#E3EAF2"), 12); clipToOutline = true }
        val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        box.addView(img, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        thumbs.get(f.name)?.let { img.setImageBitmap(it) } ?: pool.execute {
            val b = try { makeThumb(f, isVideo) } catch (_: Throwable) { null }
            if (b != null) { thumbs.put(f.name, b); main.post { img.setImageBitmap(b) } }
        }
        if (isVideo) box.addView(tv("▶ " + videoLen(f), 12f, Color.WHITE, true).apply {
            background = round(Color.parseColor("#99000000"), 8); setPadding(dp(6), dp(2), dp(6), dp(2))
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(6), dp(6)) })
        if (uploaded) box.addView(tv("☁", 14f, Color.WHITE, true).apply { background = round(Color.parseColor("#99000000"), 8); setPadding(dp(5), 0, dp(5), 0) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(6), 0, 0, dp(6)) })
        if (selecting) box.addView(tv(if (f.name in chosen) "☑" else "☐", 22f, if (f.name in chosen) C_PRIMARY else Color.WHITE, true).apply {
            if (f.name in chosen) background = round(Color.WHITE, 6)
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply { setMargins(0, dp(4), dp(6), 0) })
        if (f.name in chosen) box.foreground = round(Color.parseColor("#552F6BFF"), 12)
        box.isClickable = true
        box.setOnClickListener { if (selecting) toggle(f) else open(f, isVideo) }
        box.setOnLongClickListener { if (!selecting) { selecting = true; selBar.visibility = View.VISIBLE }; toggle(f); true }
        return box
    }

    private fun makeThumb(f: File, video: Boolean): Bitmap? {
        if (!video) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, o)
            var s = 1; while (o.outWidth / (s * 2) >= 360) s *= 2
            return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s })
        }
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.absolutePath)
            val b = r.getFrameAtTime(500_000) ?: return null
            val w = 360; val h = (b.height * w / b.width.coerceAtLeast(1)).coerceAtLeast(1)
            return Bitmap.createScaledBitmap(b, w, h, true)
        } finally { runCatching { r.release() } }
    }

    private val lens = HashMap<String, String>()
    private fun videoLen(f: File): String = lens.getOrPut(f.name) {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(f.absolutePath)
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val sec = (ms + 500) / 1000                       // 반올림 (제조사 앱과 같게)
            "%d:%02d".format(sec / 60, sec % 60)
        } catch (_: Exception) { "" } finally { runCatching { r.release() } }
    }

    private fun toggle(f: File) { if (!chosen.remove(f.name)) chosen += f.name; refresh() }
    private fun endSelect() { selecting = false; chosen.clear(); selBar.visibility = View.GONE; refresh() }

    private fun open(f: File, video: Boolean) {
        if (video) {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
            try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
            catch (_: Exception) { say("⚠ 동영상을 열 앱이 없어요") }
            return
        }
        val d = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(Color.BLACK)
            setImageBitmap(BitmapFactory.decodeFile(f.absolutePath)); setOnClickListener { d.dismiss() } }
        d.setContentView(iv); d.show()
    }

    // ---------------- 앱에서 지우기 (앱 안의 복사본만) ----------------
    private fun deleteChosen() {
        if (chosen.isEmpty()) { say("지울 것을 먼저 골라 주세요"); return }
        val n = chosen.size
        AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("앱 보관함에서 ${n}개를 지울까요?")
            .setMessage("이 앱 안의 복사본만 지워요. 서버에 올린 것은 그대로 남고, 지운 파일은 다시 가져오지 않아요. 되돌릴 수 없어요.")
            .setPositiveButton("지우기") { _, _ ->
                val removed = HashSet(prefs.getStringSet(PREF_REMOVED, emptySet()) ?: emptySet())
                var ok = 0
                chosen.forEach { name -> if (File(dir(this), name).delete()) { ok++; removed += name; thumbs.remove(name) } }
                prefs.edit().putStringSet(PREF_REMOVED, removed).apply()
                log("앱 보관함에서 ${ok}개 지움")
                say("🗑 ${ok}개를 앱 보관함에서 지웠어요")
                endSelect()
            }.setNegativeButton("취소", null).show()
    }

    // ---------------- 서버에 올리기 ----------------
    private fun uploadChosen() {
        if (chosen.isEmpty()) { say("올릴 것을 먼저 골라 주세요"); return }
        val cloud = Cloud(this)
        if (!cloud.loggedIn) { say("⚠ 먼저 메인서버에 로그인해 주세요 (보관함 › 서버 올리기 화면)"); startActivity(Intent(this, UploadActivity::class.java)); return }
        val list = chosen.map { File(dir(this), it) }.filter { it.exists() }
        say("☁ 올리는 중… 0/${list.size}")
        Thread {
            var ok = 0; val fails = mutableListOf<String>()
            list.forEachIndexed { i, f ->
                val video = f.name.endsWith(".mp4", true) || f.name.endsWith(".mov", true)
                try {
                    cloud.upload(f.name, if (video) "video/mp4" else "image/jpeg", f.length(), { f.inputStream() },
                        if (video) "video" else "photo", "earphone", EarCam.takenAt(f.name))
                    ok++
                    val up = HashSet(prefs.getStringSet(PREF_UPLOADED, emptySet()) ?: emptySet()); up += f.name
                    prefs.edit().putStringSet(PREF_UPLOADED, up).apply()
                } catch (e: Exception) { fails += "${f.name}: ${e.message}" }
                say("☁ 올리는 중… ${i + 1}/${list.size}")
            }
            say("✅ ${ok}개 올림" + if (fails.isNotEmpty()) "\n❌ 실패 ${fails.size}개\n" + fails.joinToString("\n") else "")
            main.post { endSelect() }
        }.start()
    }

    // ---------------- 갤러리에서 가져오기 (v1.2) ----------------
    private fun mediaPerms(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun startGallery(afterGlassX: Boolean = false) {
        if (busy) return
        if (afterGlassX) pendingStopOffer = true
        val granted = mediaPerms().any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        if (!granted) { requestPermissions(mediaPerms(), 8); return }
        busy = true
        say("🔎 갤러리에서 이어폰 사진·동영상(DH-…)을 찾는 중…")
        Thread {
            try { runGallery() } catch (e: Exception) { say("❌ ${e.message}"); log("갤러리 가져오기 오류: ${e.message}") }
            finally { busy = false }
        }.start()
    }

    @Volatile private var pendingStopOffer = false

    private fun runGallery() {
        try { runGalleryInner() } finally { if (pendingStopOffer) { pendingStopOffer = false; offerStopGlassX() } }
    }

    private fun runGalleryInner() {
        val removed = prefs.getStringSet(PREF_REMOVED, emptySet()) ?: emptySet()
        val found = ArrayList<Pair<android.net.Uri, String>>()     // (주소, 보관함 이름)
        val sources = listOf(
            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        for (base in sources) {
            val proj = arrayOf(android.provider.MediaStore.MediaColumns._ID, android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
            contentResolver.query(base, proj, android.provider.MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?", arrayOf("DH-%"), null)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    val vname = EarCam.vaultName(name) ?: continue
                    found += android.content.ContentUris.withAppendedId(base, c.getLong(0)) to vname
                }
            }
        }
        val todo = found.filter { (_, n) -> !File(dir(this), n).exists() && n !in removed }
        log("갤러리: 이어폰 파일 ${found.size}개, 새로 담을 것 ${todo.size}개")
        if (found.isEmpty()) {
            say("⚠ 갤러리에 이어폰 파일(DH-…)이 없어요 · 제조사 앱 › 앨범 › [가져오기]를 먼저 해 주세요"); return
        }
        var ok = 0
        todo.forEachIndexed { i, (uri, n) ->
            say("📥 담는 중 ${i + 1}/${todo.size}")
            val dest = File(dir(this), n); val tmp = File(dir(this), "$n.part")
            try {
                contentResolver.openInputStream(uri)?.use { inp -> tmp.outputStream().use { inp.copyTo(it) } } ?: throw RuntimeException("열 수 없음")
                if (tmp.length() == 0L || !tmp.renameTo(dest)) throw RuntimeException("저장 실패")
                ok++
            } catch (e: Exception) { tmp.delete(); log("담기 실패 $n: ${e.message}") }
        }
        main.post { refresh() }
        say(if (todo.isEmpty()) "✅ 새로 담을 것이 없어요 (이어폰 파일 ${found.size}개 모두 보관함에 있음)" else "✅ ${ok}개를 보관함에 담았어요" + if (ok < todo.size) " · 실패 ${todo.size - ok}개" else "")
    }

    // ---------------- 이어폰에서 가져오기 ----------------
    private fun needWifiPerm(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun startImport() {
        if (busy) return
        if (Build.VERSION.SDK_INT < 29) { say("❌ 안드로이드 10 이상에서만 이어폰 와이파이로 받을 수 있어요"); return }
        if (!EarBridge.connected) { say("⚠ 이어폰이 연결돼 있지 않아요 · 홈에서 연결한 뒤 다시 눌러 주세요"); return }
        val pass = prefs.getString(PREF_PASS, "") ?: ""
        if (pass.isEmpty()) { askPassword { startImport() }; return }
        val perms = needWifiPerm().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (perms.isNotEmpty()) { requestPermissions(perms.toTypedArray(), 7); return }
        busy = true; importBtn.alpha = 0.5f
        Thread { try { runImport(pass) } catch (e: Exception) { say("❌ ${e.message}"); log("가져오기 오류: ${e.message}") } finally { busy = false; main.post { importBtn.alpha = 1f } } }.start()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == 8) { if (res.isNotEmpty() && res.any { it == PackageManager.PERMISSION_GRANTED }) startGallery() else say("⚠ 사진·동영상 권한이 있어야 갤러리에서 찾을 수 있어요"); return }
        if (code == 7) { if (res.isNotEmpty() && res.all { it == PackageManager.PERMISSION_GRANTED }) startImport() else say("⚠ '근처 기기' 권한이 있어야 이어폰 와이파이에 붙을 수 있어요") }
    }

    /** 비밀번호 입력 창 (휴대폰 안에만 저장) */
    fun askPassword(then: (() -> Unit)? = null) {
        val e = EditText(this).apply {
            hint = "이어폰 와이파이 비밀번호"; setTextColor(C_TEXT); setHintTextColor(C_SUB); isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            addView(tv("비밀번호를 알 때만 넣어 주세요 (모르면 [갤러리에서 가져오기]를 써요). 이 휴대폰 안에만 저장돼요.", 13f, C_SUB))
            addView(e) }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("이어폰 와이파이 비밀번호").setView(box)
            .setPositiveButton("저장") { _, _ ->
                val p = e.text.toString()
                if (p.length < 8) say("⚠ 비밀번호는 8글자 이상이에요") else { prefs.edit().putString(PREF_PASS, p).apply(); say("💾 비밀번호를 저장했어요"); then?.invoke() }
            }.setNegativeButton("취소", null).show()
    }

    private fun askOnMain(title: String, msg: String, yes: String): Boolean {
        val latch = CountDownLatch(1); var ok = false
        main.post {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(title).setMessage(msg).setCancelable(false)
                .setPositiveButton(yes) { _, _ -> ok = true; latch.countDown() }
                .setNegativeButton("아니요") { _, _ -> latch.countDown() }.show()
        }
        latch.await(10, TimeUnit.MINUTES)
        return ok
    }

    private fun runImport(pass: String) {
        val wifi = EarWifi(this)
        var wifiOn = false
        try {
            // 1) 블루투스로 핫스팟 켜기 → 25 [이름]
            say("📶 이어폰 와이파이 켜는 중…")
            val ssidLatch = CountDownLatch(1); var ssid: String? = null
            val l: (Protocol.Frame) -> Unit = { f -> if (f.cmd == 0x25 && f.data.isNotEmpty()) { ssid = String(f.data, Charsets.US_ASCII).trim { it <= ' ' }; ssidLatch.countDown() } }
            EarBridge.listen(l)
            try {
                if (!EarBridge.send(EarCam.WIFI_ON, "와이파이 켜기 39 30")) throw RuntimeException("이어폰이 연결돼 있지 않아요")
                wifiOn = true
                ssidLatch.await(12, TimeUnit.SECONDS)
            } finally { EarBridge.unlisten(l) }
            val name = ssid ?: prefs.getString(PREF_SSID, null)
            if (name.isNullOrEmpty()) throw RuntimeException("이어폰이 와이파이 이름을 알려 주지 않았어요 (12초)")
            if (ssid != null) prefs.edit().putString(PREF_SSID, ssid).apply()
            log("와이파이 이름: $name" + if (ssid == null) " (저장된 이름)" else "")

            // 2) 이어폰 와이파이에 붙기 (이 앱만 쓰는 연결)
            say("📶 $name 에 연결하는 중… (처음엔 연결 허락 창이 떠요)")
            val why = wifi.connect(name, pass)
            if (why != null) throw RuntimeException("와이파이 연결 실패: $why")
            log("이어폰 와이파이 연결됨")
            Thread.sleep(800)

            // 3) 목록
            say("📋 이어폰 파일 목록 받는 중…")
            val found = LinkedHashMap<String, EarCam.Media>()
            for ((path, hint) in EarCam.LIST_CANDIDATES) {
                val (code, body) = wifi.getText(path)
                val items = if (code in 200..299) EarCam.parseList(body, hint) else emptyList()
                log("목록 시험 $path → $code, ${body.length}글자, 파일 ${items.size}개 · ${body.take(160).replace('\n', ' ')}")
                items.forEach { found.putIfAbsent(it.path, it) }
            }
            if (found.isEmpty()) throw RuntimeException("파일 목록 주소를 찾지 못했어요 · 개발자 화면 › [로그 공유]로 기록을 보내 주세요")
            val removed = prefs.getStringSet(PREF_REMOVED, emptySet()) ?: emptySet()
            val all = found.values.filter { EarCam.wanted(it) }
            val todo = all.filter { !File(dir(this), it.name).exists() && it.name !in removed }
            log("이어폰 사진·동영상 ${all.size}개, 새로 받을 것 ${todo.size}개")

            // 4) 받기
            var got = 0; val fails = mutableListOf<String>()
            todo.forEachIndexed { i, m ->
                say("⬇ 받는 중 ${i + 1}/${todo.size} · ${if (m.isVideo) "동영상" else "사진"}")
                try {
                    val n = wifi.download(m.path, File(dir(this), m.name)) { b -> if (m.isVideo && b % (1024 * 1024) < 65536) say("⬇ 받는 중 ${i + 1}/${todo.size} · 동영상 ${b / 1024 / 1024}MB") }
                    got++; log("받음 ${m.path} (${n / 1024}KB)")
                } catch (e: Exception) { fails += m.name; log("받기 실패 ${m.path}: ${e.message}") }
            }
            main.post { refresh() }
            say("✅ ${got}개 받음" + if (fails.isNotEmpty()) " · 실패 ${fails.size}개" else "")

            // 5) 이어폰에서 지우기 (허락할 때만). 지우기 주소가 확인 전이면 1개만 시험
            val inVault = all.filter { File(dir(this), it.name).exists() || it.name in removed }
            if (inVault.isNotEmpty()) deleteOnEarphone(wifi, inVault, all)
            say("✅ ${got}개 받음" + (if (fails.isNotEmpty()) " · 실패 ${fails.size}개" else "") + " · 끝")
        } finally {
            if (wifiOn) EarBridge.send(EarCam.WIFI_OFF, "와이파이 끄기 44 30 00")
            wifi.release()
            log("이어폰 와이파이 연결 해제")
        }
    }

    private fun deleteOnEarphone(wifi: EarWifi, targets: List<EarCam.Media>, before: List<EarCam.Media>) {
        val confirmed = prefs.getBoolean(PREF_DEL_OK, false)
        val list = if (confirmed) targets else targets.take(1)
        val msg = if (confirmed) "앱 보관함에 들어온 ${list.size}개를 이어폰 메모리에서 지워요. 되돌릴 수 없어요."
        else "이어폰에서 지우는 방법은 아직 시험 전이에요. 먼저 1개(${list[0].name})만 지워 보고, 정말 지워졌는지 목록으로 확인해요. 되돌릴 수 없어요."
        if (!askOnMain("이어폰에서 ${list.size}개를 지울까요?", msg, "지우기")) { log("이어폰에서 지우기 안 함 (사용자 선택)"); return }
        val startIdx = if (confirmed) prefs.getInt(PREF_DEL_IDX, 0) else 0
        var deleted = 0
        for (m in list) {
            var done = false
            val cands = EarCam.deleteCandidates(m.path)
            for (k in (startIdx until cands.size) + (0 until startIdx)) {
                val (code, body) = wifi.getText(cands[k])
                log("지우기 시험 ${cands[k]} → $code · ${body.take(120).replace('\n', ' ')}")
                if (EarCam.deleteLooksOk(code, body)) { prefs.edit().putInt(PREF_DEL_IDX, k).apply(); done = true; break }
            }
            if (done) deleted++
        }
        // 정말 지워졌는지 목록을 다시 받아 확인
        val still = HashSet<String>()
        for ((path, hint) in EarCam.LIST_CANDIDATES) {
            val (code, body) = wifi.getText(path)
            if (code in 200..299) EarCam.parseList(body, hint).forEach { still += it.path }
        }
        val gone = list.count { it.path !in still }
        log("이어폰 지우기: 요청 성공 $deleted, 목록에서 사라짐 $gone / ${list.size} (전 ${before.size}개 → 지금 ${still.size}개)")
        if (gone == list.size && gone > 0) {
            if (!confirmed) prefs.edit().putBoolean(PREF_DEL_OK, true).apply()
            say("🗑 이어폰에서 ${gone}개 지움" + if (!confirmed) " · 지우기 확인 완료, 다음부터는 전부 지워요" else "")
        } else say("⚠ 이어폰에서 지우지 못했어요 (${gone}/${list.size}) · 개발자 화면 › [로그 공유]로 기록을 보내 주세요")
    }
}
