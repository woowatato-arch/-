package com.siwhan.earphone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothGattCharacteristic
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * AI 이어폰 v0.2 — 1단계 진단 앱 (v0.2: 주변 BLE 찾기, 자동 연결 대기 · v0.3: 일반 블루투스 SPP 통로 확인)
 *  - 등록된 이어폰에 바로 연결, 서비스·특성 목록 기록
 *  - 모든 알림 신호를 원본 바이트로 기록, JPEG가 오면 모아서 보여 줌
 *  - 터치(미디어 버튼) 신호 기록, 직접 명령 보내기, 기록 공유
 */
@SuppressLint("MissingPermission", "SetTextI18n")
class DiagActivity : Activity() {
    companion object {
        const val VERSION = "1.5"
        // 색 구성: 어두운 바탕 + 청록 강조 (GlassX·Apple 건강 앱처럼 차분한 대비)
        val BG = Color.parseColor("#0F1115"); val CARD = Color.parseColor("#1A1D24")
        val TEXT = Color.parseColor("#F2F4F7"); val SUB = Color.parseColor("#9AA3B2")
        val ACCENT = Color.parseColor("#5B8CFF")   // v1.4 렌즈 파랑 (개발자 화면은 어두운 그대로); val WARN = Color.parseColor("#FF9F43")
    }

    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("earphone", MODE_PRIVATE) }
    private lateinit var log: LogBook
    private lateinit var logFile: File
    private lateinit var ble: Ble
    private lateinit var keys: MediaKeys
    private lateinit var classic: Classic

    private lateinit var status: TextView
    private lateinit var deviceView: TextView
    private lateinit var logView: TextView
    private lateinit var scroll: ScrollView
    private lateinit var photo: ImageView
    private lateinit var charSpin: Spinner
    private lateinit var touchBtn: TextView
    private var shownCount = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = BG
        val day = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.KOREA).format(System.currentTimeMillis())
        val dir = File(getExternalFilesDir(null), "logs").apply { mkdirs() }
        logFile = File(dir, "earphone_$day.txt")
        log = LogBook(logFile)
        ble = Ble(this, log, ::showPhoto) { s -> main.post { status.text = s; refreshChars() } }
        keys = MediaKeys(this, log)
        classic = Classic(this, log)
        buildUi()
        log.note("카메라이어폰 AI v$VERSION 시작 · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}")
        log.note("GlassX 앱이 켜져 있으면 '강제 중지'해 주세요. (두 앱이 동시에 연결하면 신호가 섞일 수 있어요)")
        // GlassX 기록 분석: 이어폰의 BLE는 등록 주소와 다른 'E12-xxxx' 기기. 고른 적 있으면 그 BLE로 바로 연결
        if (askPermission()) startup()
        tick()
    }

    // ---------------- 화면 ----------------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { setColor(CARD); cornerRadius = dp(18).toFloat() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    }
    private fun label(t: String, size: Float = 14f, color: Int = TEXT, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun button(t: String, filled: Boolean = true, onClick: () -> Unit) = TextView(this).apply {
        text = t; textSize = 15f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (filled) BG else ACCENT)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            if (filled) setColor(ACCENT) else { setColor(Color.TRANSPARENT); setStroke(dp(1), ACCENT) }
        }
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) }
    }
    private fun row(vararg v: android.view.View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        v.forEach { addView(it) }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); setPadding(dp(16), dp(20), dp(16), dp(8)) }

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            addView(label("카메라이어폰 AI 비서앱", 22f, TEXT, true))
            addView(label("진단 모드 · v$VERSION", 13f, SUB))
        })
        head.addView(TextView(this).apply {
            text = "📖 설명서"; textSize = 14f; setTextColor(ACCENT); setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { startActivity(Intent(this@DiagActivity, ManualActivity::class.java)) }
        })
        root.addView(head, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        // 자주 누르는 버튼은 스크롤 밖 맨 위에 고정 (v0.7)
        touchBtn = button("터치 듣기 켜기", false) { toggleTouch() }
        root.addView(row(
            button("표시 남기기") { markDialog() },
            touchBtn,
            button("기록 공유", false) { shareLog() },
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(10) })
        // 위쪽 카드는 따로 스크롤, 아래 기록 창은 화면 절반을 항상 차지 (스크롤 겹침 없음)
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(top) }, LinearLayout.LayoutParams(-1, 0, 1f))

        // 연결 카드
        val c1 = card()
        deviceView = label("이어폰: " + (prefs.getString("name", null) ?: "아직 안 고름"), 15f, TEXT, true)
        status = label("대기 중", 13f, SUB)
        c1.addView(deviceView); c1.addView(status)
        c1.addView(row(
            button("이어폰 고르기") { pickDevice() },
            button("주변 찾기") { scanNearby() },
        ))
        c1.addView(row(button("일반 블루투스(SPP) 연결") { checkClassic() }))
        c1.addView(row(
            button("BLE 연결", false) { autoConnect() },
            button("끊기", false) { ble.stopScan(); ble.disconnect(); classic.close(); status.text = "연결 해제함" },
        ))
        top.addView(c1)

        // 시험 카드
        val c2 = card()
        c2.addView(label("버튼·터치 시험", 15f, TEXT, true))
        c2.addView(label("오른쪽 버튼 1·2·3번, 터치 1·2·3탭과 앞뒤 밀기를 하나씩 해 보세요. 할 때마다 맨 위 '표시 남기기'를 누르면 기록에서 찾기 쉬워요.", 13f, SUB))
        top.addView(c2)

        // 보내기 카드
        val c3 = card()
        c3.addView(label("명령 직접 보내기 (분석용)", 15f, TEXT, true))
        charSpin = Spinner(this)
        c3.addView(charSpin)
        val hexEdit = EditText(this).apply {
            hint = "헥스 예: AB 55 00 02 17 00 17"; setTextColor(TEXT); setHintTextColor(SUB); textSize = 14f
            typeface = Typeface.MONOSPACE
        }
        c3.addView(hexEdit)
        c3.addView(row(button("자주 쓰는 명령", false) {
            val p = Frame.PRESETS
            AlertDialog.Builder(this).setTitle("GlassX가 쓰는 명령").setItems(p.map { it.first }.toTypedArray()) { _, i ->
                hexEdit.setText(Hex.of(p[i].second))
                // 명령 보낼 곳: 핸들 0x000C(첫 번째 쓰기 특성)가 기본
                ble.writable.indexOfFirst { it.instanceId == 0x000C }.takeIf { it >= 0 }?.let { charSpin.setSelection(it) }
            }.show()
        }))
        c3.addView(row(button("보내기") {
            val data = Hex.parse(hexEdit.text.toString())
            val c = ble.writable.getOrNull(charSpin.selectedItemPosition)
            when {
                data == null -> toast("잘못된 값이에요. 0~9, A~F 두 글자씩 입력해 주세요")
                classic.connected -> classic.send(data)
                c == null -> toast("먼저 이어폰에 연결해 주세요")
                else -> ble.send(c, data)
            }
        }))
        top.addView(c3)

        photo = ImageView(this).apply { adjustViewBounds = true; visibility = android.view.View.GONE }
        top.addView(photo, LinearLayout.LayoutParams(-1, dp(120)).apply { bottomMargin = dp(12) })

        root.addView(label("기록 (최근 500줄)", 13f, SUB))
        logView = TextView(this).apply { typeface = Typeface.MONOSPACE; textSize = 11f; setTextColor(TEXT); setTextIsSelectable(true) }
        scroll = ScrollView(this).apply {
            addView(logView)
            background = GradientDrawable().apply { setColor(CARD); cornerRadius = dp(14).toFloat() }
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // 위쪽 카드는 접어서 볼 수 있게 하고, 기록 창이 남은 높이를 모두 쓴다 (스크롤 겹침 방지)
        setContentView(root)
    }

    private var charKeys: List<String> = listOf("-")
    private fun refreshChars() {
        val keysNow = ble.writable.map { "${it.service.uuid}/${it.uuid}/${it.instanceId}" }
        if (keysNow == charKeys) return   // 목록이 그대로면 고른 것을 유지
        val picked = charKeys.getOrNull(charSpin.selectedItemPosition)
        charKeys = keysNow
        val items = ble.writable.map { "${it.uuid.toString().substring(4, 8).uppercase()} #${it.instanceId} (서비스 ${it.service.uuid.toString().substring(4, 8).uppercase()})" }
        charSpin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items.ifEmpty { listOf("연결하면 보낼 곳이 나와요") })
        val i = keysNow.indexOf(picked)
        if (i >= 0) charSpin.setSelection(i)
    }

    private fun tick() {
        if (log.count != shownCount) {
            shownCount = log.count
            val atBottom = scroll.getChildAt(0)?.let { it.bottom - (scroll.height + scroll.scrollY) < dp(40) } ?: true
            logView.text = log.recent().joinToString("\n")
            if (atBottom) scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
        }
        main.postDelayed(::tick, 400)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------------- 동작 ----------------
    private fun pickDevice() {
        if (!askPermission()) return
        val list = ble.bonded()
        val names = list.map { "${it.name ?: "이름 없음"}\n${it.address}" } + "✏️ 주소 직접 입력 (BLE 주소가 다를 때)"
        AlertDialog.Builder(this).setTitle(if (list.isEmpty()) "등록된 기기가 없어요" else "등록된 기기")
            .setItems(names.toTypedArray()) { _, i ->
                if (i == list.size) { addressDialog(); return@setItems }
                val d = list[i]
                prefs.edit().putString("addr", d.address).putString("name", d.name ?: d.address).apply()
                deviceView.text = "이어폰: ${d.name ?: d.address}"
                ble.connect(d.address)
            }.show()
    }

    /** 일반 블루투스: 등록된 이어폰의 통로 목록을 보고, 고른 통로(SPP·제조사 전용)에 연결 */
    private fun checkClassic() {
        if (!askPermission()) return
        val bonded = ble.bonded()
        val savedAddr = prefs.getString("addr", null); val savedName = prefs.getString("name", null)
        val dev = bonded.firstOrNull { it.address == savedAddr } ?: bonded.firstOrNull { it.name != null && it.name == savedName }
            ?: bonded.firstOrNull { (it.name ?: "").contains("glass", true) }
        if (dev == null) { toast("[이어폰 고르기]에서 등록된 이어폰을 먼저 골라 주세요"); return }
        ble.stopScan(); ble.disconnect()
        status.text = "일반 블루투스 통로 확인 중… (${dev.name})"
        classic.services(dev.address) { list ->
            if (list.isEmpty()) {
                status.text = "연결해 볼 데이터 통로가 없어요 (기록 공유해 주세요)"
                log.note("⚠️ SPP·제조사 전용 통로가 없어요. 그래도 SPP로 한 번 시도해 볼 수 있어요")
            }
            // 고르는 창 없이 제조사 전용 통로부터 차례로 자동 연결 (실패하면 다음 통로)
            // 마지막에는 통로 번호(채널 1~12)로 직접 붙어 본다 (null = 채널 직접)
            val options: List<java.util.UUID?> = list.ifEmpty { listOf(Classic.SPP) } + listOf(null)
            fun attempt(i: Int) {
                if (i >= options.size) { status.text = "모든 데이터 통로 연결 실패 (기록 공유해 주세요)"; log.note("⚠️ 모든 데이터 통로 연결 실패 — 위 ✗ 줄에 이유가 있어요"); return }
                classic.open(dev.address, options[i], { st -> main.post { status.text = st } }) { attempt(i + 1) }
            }
            attempt(0)
        }
    }

    /** 주변 BLE 기기를 15초 찾고, 고르면 그 주소로 연결 */
    private fun scanNearby() {
        if (!askPermission()) return
        if (ble.scanning) { toast("찾는 중이에요"); return }
        ble.disconnect()
        val myName = prefs.getString("name", "") ?: ""
        val tail = myName.takeLast(4)
        status.text = "주변 BLE 찾는 중… (15초) 이어폰을 귀 가까이 두세요"
        ble.scan(15, { list -> status.text = "찾는 중… ${list.size}개 발견" }) { list ->
            if (list.isEmpty()) { status.text = "광고하는 BLE 기기를 못 찾았어요"; return@scan }
            fun likely(f: Ble.Found) = (f.name ?: "").let { n -> n.startsWith("E12", true) || n.contains("glass", true) || n.contains("luma", true) || (tail.length == 4 && n.contains(tail)) }
            val sorted = list.sortedWith(compareByDescending<Ble.Found> { likely(it) }.thenByDescending { it.rssi })
            status.text = "찾기 끝: ${list.size}개 — 목록에서 이어폰을 골라 주세요"
            AlertDialog.Builder(this).setTitle("주변 BLE 기기 (⭐ 이어폰 같아 보임)")
                .setItems(sorted.map { f -> "${if (likely(f)) "⭐ " else ""}${f.name ?: "(이름 없음)"}  ${f.rssi}dBm${if (!f.connectable) " · 연결불가" else ""}\n${f.addr}" }.toTypedArray()) { _, i ->
                    val f = sorted[i]
                    log.note("주변 찾기에서 고름: ${f.name} ${f.addr}")
                    prefs.edit().putString("addr", f.addr).putString("name", f.name ?: f.addr).putString("mode", "ble").apply()
                    deviceView.text = "이어폰: ${f.name ?: f.addr} (${f.addr})"
                    ble.connect(f.addr)
                }.setNegativeButton("닫기", null).show()
        }
    }

    private fun startup() {
        if (prefs.getString("mode", "") == "ble") autoConnect()
        else { status.text = "[주변 찾기]에서 ⭐ E12-… 기기를 골라 주세요 (이어폰의 BLE 이름)"; log.note("처음 한 번: [주변 찾기] → ⭐ E12-… 를 고르세요") }
    }

    private fun addressDialog() {
        val e = EditText(this).apply { hint = "예: 12:34:56:78:9A:BC"; typeface = Typeface.MONOSPACE }
        AlertDialog.Builder(this).setTitle("BLE 주소 입력").setView(e).setPositiveButton("연결") { _, _ ->
            val a = e.text.toString().trim().uppercase()
            if (!Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}").matches(a)) { toast("주소 형식이 달라요 (예: 12:34:56:78:9A:BC)"); return@setPositiveButton }
            prefs.edit().putString("addr", a).putString("name", a).apply()
            deviceView.text = "이어폰: $a"
            ble.connect(a)
        }.show()
    }

    private fun autoConnect() {
        val a = prefs.getString("addr", null)
        if (a == null) { status.text = "'이어폰 고르기'로 등록된 이어폰을 골라 주세요"; return }
        ble.connect(a)
    }

    private fun markDialog() {
        val names = arrayOf("버튼 1번", "버튼 2번", "버튼 3번", "버튼 짧게(멈춤)", "터치 1탭", "터치 2탭", "터치 3탭", "앞으로 밀기", "뒤로 밀기", "Hi Luma 말함", "직접 쓰기…")
        AlertDialog.Builder(this).setTitle("방금 한 동작").setItems(names) { _, i ->
            if (i == names.size - 1) {
                val e = EditText(this)
                AlertDialog.Builder(this).setTitle("표시 내용").setView(e)
                    .setPositiveButton("남기기") { _, _ -> log.note("━━━ 표시: ${e.text} ━━━") }.show()
            } else log.note("━━━ 표시: ${names[i]} ━━━")
        }.show()
    }

    private fun toggleTouch() {
        if (keys.on) { keys.stop(); touchBtn.text = "터치 듣기 켜기" }
        else { keys.start(); touchBtn.text = "터치 듣기 끄기" }
    }

    private fun showPhoto(jpg: ByteArray) {
        val dir = File(getExternalFilesDir(null), "photos").apply { mkdirs() }
        val bmp = BitmapFactory.decodeByteArray(jpg, 0, jpg.size)
        val f = File(dir, (if (bmp == null) "photo_incomplete_" else "photo_") + "${System.currentTimeMillis()}.jpg").apply { writeBytes(jpg) }
        if (bmp == null) { log.note("⚠️ 사진을 열 수 없어요 (불완전, 분석용으로만 저장): ${f.name}"); return }
        log.note("📷 사진 저장 ${f.name} ${bmp.width}×${bmp.height}")
        photo.setImageBitmap(bmp); photo.visibility = android.view.View.VISIBLE
    }

    private fun shareLog() {
        val uri = FileProvider.getUriForFile(this, "$packageName.files", logFile)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "카메라이어폰 AI 기록 ${logFile.name}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "기록 공유"))
    }

    private fun askPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val need = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) return true
        requestPermissions(need.toTypedArray(), 1)
        return false
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        if (r.isNotEmpty() && r.all { it == PackageManager.PERMISSION_GRANTED }) checkClassic()
        else status.text = "블루투스 권한이 필요해요"
    }

    override fun onDestroy() { keys.stop(); ble.stopScan(); ble.disconnect(); classic.close(); super.onDestroy() }
}
