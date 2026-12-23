package com.siwhan.glasses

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
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

/**
 * 안경 보관함 (v0.19, 카메라이어폰 앱 보관함을 옮겨 옴)
 *  - 제조사 앱(Genimiro)으로 휴대폰에 받은 안경 사진·동영상을 이 앱 안에 복사해 모은다
 *  - [제조사 앱에서 받아 오기]: Genimiro를 열고, 돌아오면 갤러리의 Genimiro 폴더를 자동으로 담는다
 *  - [갤러리에서 직접 고르기]: 폴더 이름을 못 찾을 때 직접 골라 담기
 *  - 날짜별 격자, 누르면 크게 보기·재생, 길게 눌러 여러 개 고르기 → 앱에서 지우기 / 서버에 올리기
 *  - 지우기는 이 앱 안의 복사본만 지운다 (갤러리·안경의 원본은 그대로). 서버 올리기는 사용자가 고를 때만.
 */
class VaultActivity : Activity() {
    companion object {
        const val PREF_REMOVED = "vault_removed"
        const val PREF_UPLOADED = "vault_uploaded"
        fun dir(a: Activity) = File(a.getExternalFilesDir(null), "vault").apply { mkdirs() }
        /** 갤러리에서 안경 파일이 들어 있을 것 같은 폴더 이름 (기록에서 찾으면 더 정확하게 바꾼다) */
        val HINTS = listOf("genimiro", "glasses", "m89", "smartglass")
        fun isVideo(n: String) = n.endsWith(".mp4", true) || n.endsWith(".mov", true) || n.endsWith(".3gp", true)
    }

    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("glasses", MODE_PRIVATE) }
    private val pool = Executors.newFixedThreadPool(2)
    private val thumbs = object : LruCache<String, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount }
    private val chosen = LinkedHashSet<String>()
    private var selecting = false
    @Volatile private var busy = false
    private var autoGallery = false

    private val C_PRIMARY = Color.parseColor("#1F7AE0"); private val C_DARK = Color.parseColor("#0B2A4A")
    private val C_TINT = Color.parseColor("#E8F2FD"); private val C_BG = Color.parseColor("#F4F8FC")
    private val C_TEXT = Color.parseColor("#0E1116"); private val C_SUB = Color.parseColor("#5B6B7C"); private val C_WARN = Color.parseColor("#D85A30")

    private lateinit var status: TextView
    private lateinit var grid: LinearLayout
    private lateinit var selBar: LinearLayout
    private lateinit var selInfo: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(c: Int, r: Int = 14) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun tv(t: String, size: Float, color: Int = C_TEXT, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD)
    }
    private fun pill(t: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = t; textSize = 15f; gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD); maxLines = 1
        setTextColor(if (primary) Color.WHITE else C_DARK); background = round(if (primary) Color.parseColor("#0E1116") else C_TINT)
        isClickable = true; setOnClickListener { onClick() }
    }
    private fun say(s: String) = main.post { status.text = s; status.setTextColor(if (s.startsWith("❌") || s.startsWith("⚠")) C_WARN else C_TEXT) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = C_BG
        if (Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C_BG) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(10), dp(12), dp(4)) }
        top.addView(tv("‹", 30f, C_PRIMARY, true).apply { setPadding(dp(10), 0, dp(12), 0); isClickable = true; setOnClickListener { finish() } })
        top.addView(tv("안경 보관함", 22f, C_DARK, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(top)

        val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(8)) }
        head.addView(tv("안경으로 찍어 휴대폰에 받은 사진·동영상을 모아요. 지워도 갤러리·안경의 원본은 남아요.", 14f, C_SUB))
        head.addView(pill("📲  제조사 앱에서 받아 오기", true) { openMaker() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)).apply { topMargin = dp(10) })
        head.addView(tv("Genimiro › 앨범에서 휴대폰으로 받기 → 이 앱으로 돌아오면 자동으로 담겨요", 13f, C_SUB).apply { setPadding(dp(2), dp(6), 0, 0) })
        head.addView(pill("🖼  갤러리에서 다시 찾기", false) { startGallery() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
        head.addView(pill("✋  갤러리에서 직접 고르기", false) { pickByHand() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
        status = tv("", 14f).apply { setPadding(dp(2), dp(8), 0, 0) }
        head.addView(status)
        root.addView(head)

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
        say("새로 찍은 것은 [제조사 앱에서 받아 오기]로 담아요")
    }

    override fun onDestroy() { pool.shutdownNow(); super.onDestroy() }

    // ---------- 제조사 앱 열기 ----------
    private fun makerIntent(): Intent? {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val hit = packageManager.queryIntentActivities(launcher, 0).firstOrNull {
            val label = it.loadLabel(packageManager).toString().lowercase()
            label.contains("genimiro") || label.contains("지니미로") || it.activityInfo.packageName.lowercase().contains("genimiro")
        } ?: return null
        return packageManager.getLaunchIntentForPackage(hit.activityInfo.packageName)
    }

    private fun openMaker() {
        val i = makerIntent() ?: run { say("⚠ 제조사 앱(Genimiro)을 찾지 못했어요 · [갤러리에서 직접 고르기]를 써 주세요"); return }
        autoGallery = true
        startActivity(i)
    }

    override fun onResume() {
        super.onResume()
        if (autoGallery) { autoGallery = false; main.postDelayed({ startGallery() }, 600) }
    }

    // ---------- 격자 ----------
    private fun files(): List<File> = (dir(this).listFiles { f -> f.isFile && !f.name.endsWith(".part") } ?: emptyArray()).sortedByDescending { it.lastModified() }

    private fun refresh() {
        grid.removeAllViews()
        val list = files()
        if (list.isEmpty()) {
            grid.addView(tv("아직 없어요.\n[제조사 앱에서 받아 오기]를 누르면 휴대폰에 받은 안경 사진·동영상을 담아요.", 15f, C_SUB).apply { setPadding(dp(4), dp(24), 0, 0); setLineSpacing(0f, 1.3f) })
            return
        }
        val dayF = SimpleDateFormat("yyyy년 M월 d일 E요일", Locale.KOREA)
        val up = prefs.getStringSet(PREF_UPLOADED, emptySet()) ?: emptySet()
        list.groupBy { dayF.format(Date(it.lastModified())) }.forEach { (day, items) ->
            grid.addView(tv("$day · ${items.size}개", 15f, C_DARK, true).apply { setPadding(dp(4), dp(14), 0, dp(6)) })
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
        val video = isVideo(f.name)
        val box = FrameLayout(this).apply { background = round(Color.parseColor("#DCE8F4"), 10); clipToOutline = true }
        val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        box.addView(img, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        thumbs.get(f.name)?.let { img.setImageBitmap(it) } ?: pool.execute {
            val b = try { makeThumb(f, video) } catch (_: Throwable) { null }
            if (b != null) { thumbs.put(f.name, b); main.post { img.setImageBitmap(b) } }
        }
        if (video) box.addView(tv("▶", 13f, Color.WHITE, true).apply { background = round(Color.parseColor("#99000000"), 8); setPadding(dp(6), dp(2), dp(6), dp(2)) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(6), dp(6)) })
        if (uploaded) box.addView(tv("☁", 14f, Color.WHITE, true).apply { background = round(Color.parseColor("#99000000"), 8); setPadding(dp(5), 0, dp(5), 0) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(6), 0, 0, dp(6)) })
        if (selecting) box.addView(tv(if (f.name in chosen) "☑" else "☐", 22f, if (f.name in chosen) C_PRIMARY else Color.WHITE, true).apply {
            if (f.name in chosen) background = round(Color.WHITE, 6)
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply { setMargins(0, dp(4), dp(6), 0) })
        box.isClickable = true
        box.setOnClickListener { if (selecting) toggle(f) else open(f, video) }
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

    private fun toggle(f: File) { if (!chosen.remove(f.name)) chosen += f.name; refresh() }
    private fun endSelect() { selecting = false; chosen.clear(); selBar.visibility = View.GONE; refresh() }

    private fun open(f: File, video: Boolean) {
        if (video) {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
            try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
            catch (_: Exception) { say("⚠ 동영상을 열 앱이 없어요") }
            return
        }
        val d = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(Color.BLACK)
            setImageBitmap(BitmapFactory.decodeFile(f.absolutePath)); setOnClickListener { d.dismiss() } }
        d.setContentView(iv); d.show()
    }

    // ---------- 앱에서 지우기 (앱 안의 복사본만) ----------
    private fun deleteChosen() {
        if (chosen.isEmpty()) { say("지울 것을 먼저 골라 주세요"); return }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("앱 보관함에서 ${chosen.size}개를 지울까요?")
            .setMessage("이 앱 안의 복사본만 지워요. 갤러리·안경·서버의 것은 그대로 남고, 지운 파일은 다시 담지 않아요. 되돌릴 수 없어요.")
            .setPositiveButton("지우기") { _, _ ->
                val removed = HashSet(prefs.getStringSet(PREF_REMOVED, emptySet()) ?: emptySet())
                var ok = 0
                chosen.forEach { name -> if (File(dir(this), name).delete()) { ok++; removed += name; thumbs.remove(name) } }
                prefs.edit().putStringSet(PREF_REMOVED, removed).apply()
                say("🗑 ${ok}개를 앱 보관함에서 지웠어요"); endSelect()
            }.setNegativeButton("취소", null).show()
    }

    // ---------- 서버에 올리기 (고른 것만) ----------
    private fun uploadChosen() {
        if (chosen.isEmpty()) { say("올릴 것을 먼저 골라 주세요"); return }
        val cloud = Cloud(this)
        if (!cloud.loggedIn) { say("⚠ 먼저 메인서버에 로그인해 주세요"); startActivity(Intent(this, UploadActivity::class.java)); return }
        val list = chosen.map { File(dir(this), it) }.filter { it.exists() }
        say("☁ 올리는 중… 0/${list.size}")
        Thread {
            var ok = 0; val fails = mutableListOf<String>()
            list.forEachIndexed { i, f ->
                val video = isVideo(f.name)
                try {
                    cloud.upload(f.name, if (video) "video/mp4" else "image/jpeg", f.length(), { f.inputStream() }, if (video) "video" else "photo", "vault", f.lastModified())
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

    // ---------- 갤러리에서 안경 폴더 찾아 담기 ----------
    private fun mediaPerms(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun startGallery() {
        if (busy) return
        if (mediaPerms().none { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) { requestPermissions(mediaPerms(), 8); return }
        busy = true
        say("🔎 갤러리에서 안경 사진·동영상 폴더를 찾는 중…")
        Thread { try { runGallery() } catch (e: Exception) { say("❌ ${e.message}") } finally { busy = false } }.start()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == 8) { if (res.any { it == PackageManager.PERMISSION_GRANTED }) startGallery() else say("⚠ 사진·동영상 권한이 있어야 갤러리에서 찾을 수 있어요") }
    }

    private fun runGallery() {
        val removed = prefs.getStringSet(PREF_REMOVED, emptySet()) ?: emptySet()
        val found = ArrayList<Triple<Uri, String, Long>>()
        val buckets = HashMap<String, Int>()
        for (base in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)) {
            val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DATE_ADDED)
            contentResolver.query(base, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    val bucket = c.getString(2) ?: ""; val path = c.getString(3) ?: ""
                    buckets[bucket] = (buckets[bucket] ?: 0) + 1
                    val hay = (bucket + " " + path).lowercase()
                    if (HINTS.none { hay.contains(it) }) continue
                    found += Triple(android.content.ContentUris.withAppendedId(base, c.getLong(0)), name, c.getLong(4) * 1000)
                }
            }
        }
        if (found.isEmpty()) {
            say("⚠ 갤러리에서 안경 폴더를 찾지 못했어요 · [갤러리에서 직접 고르기]를 써 주세요\n(휴대폰 폴더: " + buckets.entries.sortedByDescending { it.value }.take(6).joinToString { it.key } + ")")
            return
        }
        val todo = found.filter { (_, n, _) -> !File(dir(this), n).exists() && n !in removed }
        var ok = 0
        todo.forEachIndexed { i, (uri, n, t) -> say("📥 담는 중 ${i + 1}/${todo.size}"); if (copyIn(uri, n, t)) ok++ }
        main.post { refresh() }
        say(if (todo.isEmpty()) "✅ 새로 담을 것이 없어요 (안경 파일 ${found.size}개 모두 보관함에 있음)" else "✅ ${ok}개를 보관함에 담았어요" + if (ok < todo.size) " · 실패 ${todo.size - ok}개" else "")
    }

    private fun copyIn(uri: Uri, name: String, takenAt: Long): Boolean {
        val dest = File(dir(this), name); val tmp = File(dir(this), "$name.part")
        return try {
            contentResolver.openInputStream(uri)?.use { inp -> tmp.outputStream().use { inp.copyTo(it) } } ?: throw RuntimeException("열 수 없음")
            if (tmp.length() == 0L || !tmp.renameTo(dest)) throw RuntimeException("저장 실패")
            if (takenAt > 0) dest.setLastModified(takenAt)
            true
        } catch (_: Exception) { tmp.delete(); false }
    }

    // ---------- 직접 고르기 ----------
    private fun pickByHand() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        startActivityForResult(i, 21)
    }

    @Deprecated("old api")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req != 21 || res != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        data.clipData?.let { cd -> for (k in 0 until cd.itemCount) uris += cd.getItemAt(k).uri } ?: data.data?.let { uris += it }
        Thread {
            var ok = 0
            uris.forEach { u ->
                var name = "pick_${System.currentTimeMillis()}"
                contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) name = c.getString(0) ?: name }
                if (copyIn(u, name, System.currentTimeMillis())) ok++
            }
            main.post { refresh() }; say("✅ ${ok}개를 보관함에 담았어요")
        }.start()
    }
}
