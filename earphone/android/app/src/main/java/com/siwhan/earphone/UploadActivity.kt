package com.siwhan.earphone

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import java.io.File

/**
 * 서버 보관함: 사진·동영상·음성을 사용자가 골라서 직접 올린다 (자동 업로드 없음).
 *  - 이 앱이 받은 AI 사진·녹음
 *  - 폰 갤러리의 사진·동영상 (GlassX로 이어폰에서 받아 저장한 것 포함)
 */
class UploadActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var cloud: Cloud
    private lateinit var status: TextView
    private lateinit var loginBox: LinearLayout
    private lateinit var list: LinearLayout
    private val chosen = LinkedHashMap<String, Item>()
    private val prefs by lazy { getSharedPreferences("uploaded", MODE_PRIVATE) }

    class Item(val key: String, val name: String, val mime: String, val size: Long, val kind: String, val source: String,
               val takenAt: Long?, val open: () -> java.io.InputStream)

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#F3F7FB")   // v1.4 얼음빛
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        cloud = Cloud(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(14), px(14), px(14), px(14)); setBackgroundColor(Color.parseColor("#F3F7FB")) }
        col.addView(TextView(this).apply { text = "서버 보관함 올리기"; textSize = 22f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#12151C")) })
        col.addView(TextView(this).apply { text = "메인서버 › earphone 보관함 · 고른 파일만 올라가요 (파일당 50MB까지)"; textSize = 13f; setTextColor(Color.parseColor("#5B6472")) })
        status = TextView(this).apply { textSize = 14f; setPadding(0, px(8), 0, px(4)); setTextColor(Color.parseColor("#12151C")) }
        col.addView(status)

        // 로그인
        loginBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // v1.1: 어두운 기본 테마 때문에 입력 글씨가 흰색이라 안 보이던 문제 → 진한 글씨·회색 안내
        val em = EditText(this).apply { hint = "이메일"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS; setText(cloud.email ?: "")
            setTextColor(Color.parseColor("#12151C")); setHintTextColor(Color.parseColor("#8A93A3")) }
        val pw = EditText(this).apply { hint = "비밀번호"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Color.parseColor("#12151C")); setHintTextColor(Color.parseColor("#8A93A3")) }
        loginBox.addView(em); loginBox.addView(pw)
        loginBox.addView(row("로그인" to { if (em.text.isBlank() || pw.text.isEmpty()) { status.text = "이메일과 비밀번호를 넣어 주세요" } else bg("로그인 중…") { cloud.login(em.text.toString().trim(), pw.text.toString()); "로그인 완료" } },
            "처음이면 가입" to { if (em.text.isBlank() || pw.text.isEmpty()) { status.text = "이메일과 비밀번호를 넣어 주세요" } else bg("가입 중…") { cloud.signup(em.text.toString().trim(), pw.text.toString()) } }))
        col.addView(loginBox)

        col.addView(row("🖼 폰 갤러리에서 고르기" to { pickGallery() }, "⬆ 고른 것 올리기" to { uploadChosen() }))
        col.addView(row("모두 선택 해제" to { chosen.clear(); refresh() }, "로그아웃" to { cloud.logout(); refresh() }))
        col.addView(TextView(this).apply { text = "이 앱이 받은 사진·녹음 (눌러서 선택)"; textSize = 15f; setTypeface(null, Typeface.BOLD); setPadding(0, px(10), 0, px(4)) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list)
        setContentView(ScrollView(this).apply { addView(col) })
        refresh()
    }

    private fun row(vararg items: Pair<String, () -> Unit>): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(4), 0, 0) }
        items.forEach { (t, a) -> r.addView(TextView(this).apply {   // v1.4: 그래파이트 둥근 단추
                text = t; textSize = 14f; gravity = android.view.Gravity.CENTER; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
                minHeight = px(46); setPadding(px(8), px(10), px(8), px(10))
                background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.parseColor("#33FFFFFF")),
                    android.graphics.drawable.GradientDrawable().apply { setColor(Color.parseColor("#12151C")); cornerRadius = px(14).toFloat() }, null)
                isClickable = true; setOnClickListener { a() } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = px(4) }) }
        return r
    }

    private fun bg(wait: String, job: () -> String) {
        status.text = wait
        Thread { val msg = try { job() } catch (e: Exception) { "❌ ${e.message}" }; main.post { status.text = msg; refresh() } }.start()
    }

    private fun localFiles(): List<File> {
        val base = getExternalFilesDir(null) ?: return emptyList()
        val photos = base.listFiles { f -> f.name.endsWith(".jpg") }?.toList() ?: emptyList()
        val voices = File(base, "voice").listFiles { f -> f.name.endsWith(".wav") }?.toList() ?: emptyList()
        return (photos + voices).sortedByDescending { it.lastModified() }.take(60)
    }

    private fun refresh() {
        loginBox.visibility = if (cloud.loggedIn) android.view.View.GONE else android.view.View.VISIBLE
        if (!status.text.startsWith("❌") && !status.text.contains("올림"))
            status.text = if (cloud.loggedIn) "로그인됨: ${cloud.email} · 선택 ${chosen.size}개" else "먼저 메인서버 계정으로 로그인해 주세요 (다른 앱과 같은 계정)"
        list.removeAllViews()
        val tf = java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.KOREA)
        // 갤러리에서 고른 것
        chosen.values.filter { it.source == "gallery" }.forEach { addRow(it, null, "🖼 갤러리 · ${it.name} · ${it.size / 1024}KB", true) }
        for (f in localFiles()) {
            val isPhoto = f.name.endsWith(".jpg")
            val it = Item(f.absolutePath, f.name, if (isPhoto) "image/jpeg" else "audio/wav", f.length(), if (isPhoto) "photo" else "audio",
                if (isPhoto) "ai_photo" else "voice", f.lastModified()) { f.inputStream() }
            val done = prefs.getBoolean(f.absolutePath, false)
            addRow(it, if (isPhoto) f else null, (if (isPhoto) "📷 " else "🎤 ") + tf.format(java.util.Date(f.lastModified())) + " · ${f.length() / 1024}KB" + if (done) " · ✅ 올림" else "", chosen.containsKey(it.key))
        }
        if (list.childCount == 0) list.addView(TextView(this).apply { text = "아직 파일이 없어요"; setTextColor(Color.GRAY) })
    }

    private fun addRow(it: Item, thumb: File?, label: String, on: Boolean) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(6), px(6), px(6), px(6))
            setBackgroundColor(Color.parseColor(if (on) "#E8EFFF" else "#FFFFFF"))
            setOnClickListener { _ -> if (chosen.remove(it.key) == null) chosen[it.key] = it; refresh() }
        }
        if (thumb != null) r.addView(ImageView(this).apply {
            setImageBitmap(BitmapFactory.decodeFile(thumb.absolutePath, BitmapFactory.Options().apply { inSampleSize = 2 }))
        }, LinearLayout.LayoutParams(px(80), px(45)).apply { marginEnd = px(8) })
        r.addView(TextView(this).apply { text = (if (on) "☑ " else "☐ ") + label; textSize = 14f; setTextColor(Color.parseColor("#12151C")) })
        list.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = px(3) })
    }

    private fun pickGallery() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*", "audio/*"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(i, 7)
    }

    @Deprecated("Activity 결과")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 7 || resultCode != RESULT_OK || data == null) return
        val uris = mutableListOf<Uri>()
        data.clipData?.let { c -> for (k in 0 until c.itemCount) uris += c.getItemAt(k).uri } ?: data.data?.let { uris += it }
        for (u in uris) {
            var name = "file"; var size = 0L
            contentResolver.query(u, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
                }
            }
            val mime = contentResolver.getType(u) ?: "application/octet-stream"
            val kind = when { mime.startsWith("video") -> "video"; mime.startsWith("image") -> "photo"; mime.startsWith("audio") -> "audio"; else -> "other" }
            chosen[u.toString()] = Item(u.toString(), name, mime, size, kind, "gallery", null) { contentResolver.openInputStream(u)!! }
        }
        status.text = "갤러리에서 ${uris.size}개 고름"
        refresh()
    }

    private fun uploadChosen() {
        if (!cloud.loggedIn) { status.text = "먼저 로그인해 주세요"; return }
        if (chosen.isEmpty()) { status.text = "올릴 파일을 먼저 골라 주세요"; return }
        val items = chosen.values.toList()
        status.text = "올리는 중… 0/${items.size}"
        Thread {
            var ok = 0; val fails = mutableListOf<String>()
            items.forEachIndexed { i, it ->
                try {
                    cloud.upload(it.name, it.mime, it.size, it.open, it.kind, it.source, it.takenAt)
                    ok++; prefs.edit().putBoolean(it.key, true).apply()
                    main.post { chosen.remove(it.key) }
                } catch (e: Exception) { fails += "${it.name}: ${e.message}" }
                main.post { status.text = "올리는 중… ${i + 1}/${items.size}" }
            }
            main.post {
                status.text = "✅ ${ok}개 올림" + if (fails.isNotEmpty()) "\n❌ 실패 ${fails.size}개\n" + fails.joinToString("\n") else ""
                refresh()
            }
        }.start()
    }
}
