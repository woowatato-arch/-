package com.siwhan.glasses

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * 안경 진단기 v0.1
 *  - 안경 검색·연결, MTU 517, 서비스/특성 목록(핸들 포함) 표시
 *  - 알림(NOTIFY) 구독 후 받은 신호를 시각과 HEX로 기록
 *  - 확인된 명령은 '배터리 확인(17)' 하나만 보낸다
 *  - 음성·사진 데이터는 개수만 요약하고, 사진이 오면 이어 붙여 보여 준다
 */
@SuppressLint("MissingPermission")
class MainActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())
    private val tf = SimpleDateFormat("HH:mm:ss.SSS", Locale.KOREA)

    private lateinit var status: TextView
    private lateinit var button: TextView
    private lateinit var logView: TextView
    private lateinit var scroll: ScrollView
    private lateinit var photo: ImageView

    private val fullLog = StringBuilder()
    private val shown = kotlin.collections.ArrayDeque<String>()

    private var adapter: BluetoothAdapter? = null
    private var gatt: BluetoothGatt? = null
    private var scanning = false
    private var writeChar: BluetoothGattCharacteristic? = null
    // ---- Gemini ----
    private lateinit var keyEdit: EditText
    private lateinit var modelEdit: EditText
    private lateinit var autoAsk: CompoundButton
    private lateinit var withPhoto: CompoundButton
    private lateinit var answerView: TextView
    private var tts: android.speech.tts.TextToSpeech? = null
    private var ttsReady = false
    private var lastPhoto: File? = null
    private var lastPhotoAt = 0L
    private var waitingPhotoFor: File? = null
    private var describeNextPhoto = false
    private var photoReq = 0          // 다음에 오는 사진을 AI가 설명
    private var frontPending = false               // 앞쪽 버튼 사진 저장이 끝나면 AI 사진 요청
    private var interp = false                       // 실시간 통역 모드
    private var photoMode = 0                        // 0 장면 설명, 1 글자 번역
    private lateinit var interpBtn: LinearLayout
    private lateinit var boostBar: SeekBar
    private lateinit var rateBar: SeekBar
    private var boostPlayer: android.media.MediaPlayer? = null
    private var enhancer: android.media.audiofx.LoudnessEnhancer? = null
    private val interpPool = java.util.concurrent.Executors.newFixedThreadPool(3)   // v0.19: 통역 조각 3개까지 동시에
    private var interpSeq = 0
    private var interpNext = 0
    private val interpDone = HashMap<Int, Gemini.Interp?>()
    @Volatile private var interpModel: String? = null
    private val speakQueue = kotlin.collections.ArrayDeque<Pair<String, Locale>>()
    private var speakingNow = false
    private var phoneMic: PhoneMic? = null
    private var preview = false
    private var previewShot = false
    private var previewStart = 0L
    private lateinit var previewBtn: LinearLayout
    private val LANGS = listOf("영어", "중국어", "일본어", "베트남어", "태국어", "스페인어", "프랑스어", "독일어", "러시아어")
    private fun frontMode() = prefs.getInt("front_mode", 0)          // 0 장면 설명, 1 글자 번역, 2 사진 저장만
    private fun targetLang() = LANGS.getOrElse(prefs.getInt("lang", 1)) { "중국어" }
    private fun endMs() = listOf(600, 900, 1200)[prefs.getInt("end_ms", 1).coerceIn(0, 2)]
    private fun localeOf(lang: String): Locale = when (lang) {
        "영어" -> Locale.US; "중국어" -> Locale.CHINA; "일본어" -> Locale.JAPAN; "베트남어" -> Locale("vi", "VN")
        "태국어" -> Locale("th", "TH"); "스페인어" -> Locale("es", "ES"); "프랑스어" -> Locale.FRANCE; "독일어" -> Locale.GERMANY
        "러시아어" -> Locale("ru", "RU"); else -> Locale.KOREAN
    }
    private lateinit var volBar: SeekBar
    private val prefs by lazy { getSharedPreferences("glasses", MODE_PRIVATE) }

    private var rearCount = 0
    private var frontCount = 0
    private lateinit var frontView: TextView

    // GATT 작업은 한 번에 하나씩
    private val queue = kotlin.collections.ArrayDeque<() -> Unit>()
    private var busy = false

    // 음성 묶음 요약
    private var audioCount = 0
    private val audioPackets = ArrayList<ByteArray>()
    private var lastWav: File? = null
    private var player: android.media.MediaPlayer? = null
    private var audioStart = 0L
    private val audioEnd = Runnable { log("🎤 3초 동안 음성 조각이 없어 끝으로 봅니다"); finishAudio() }
    private var gate: VoiceGate? = null
    private var suppressAudio = false
    private var ignored = 0
    private var asking = false
    private var askPhoto: String? = null
    private lateinit var autoEnd: CompoundButton

    // 사진 조립
    private var photoSize = 0
    private var photoBuf = ByteArrayOutputStream()
    private var photoChunks = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v0.19: 화면 켜 둠 대신 '연결 유지' 알림 서비스로 화면을 꺼도 동작
        buildUi()
        registerCallWatch()
        adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        tts = android.speech.tts.TextToSpeech(this) { st ->
            if (st == android.speech.tts.TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale.KOREAN)
                ttsReady = r != null && r >= 0
                log(if (ttsReady) "음성 읽기(TTS) 준비됨" else "TTS 한국어를 쓸 수 없어요 (설정 → 일반 → 텍스트 음성 변환 확인)")
            } else log("TTS 시작 실패")
        }
        tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(id: String?) { if (id != "synth") stage("🔊 말하는 중") }
            override fun onDone(id: String?) {
                if (id == "synth") { val f = pendingTts; if (f != null) main.post { playBoosted(f) } }
                else { stage(if (interp) "🌐 통역 중 · 듣고 있어요" else "안경 뒤쪽 버튼을 누르고 말해 보세요"); main.post { onSpeechDone() } }
            }
            @Deprecated("old") override fun onError(id: String?) { stage("안경 뒤쪽 버튼을 누르고 말해 보세요"); main.post { onSpeechDone() } }
        })
        log("AI 안경 v0.20 시작 · Android ${Build.VERSION.RELEASE}")
        log("Genimiro 앱이 켜져 있으면 '강제 중지'해 주세요.")
        // 앱을 켜면 자동으로 안경 연결
        if (hasPerms()) main.postDelayed({ startScan() }, 400) else requestPermissions(needed(), 1)
    }

    // ---------------- 화면 (v0.14: 홈 / 대화 기록 / 보관함 / 설정 + 개발자 화면) ----------------
    // v0.20 색: 새 아이콘 사진(하늘색 배경 + 광택 검정 안경)에서 뽑은 색
    private val C_PRIMARY = Color.parseColor("#1F7AE0")       // 포인트 파랑: 아이콘·선택·강조 글자
    private val C_PRIMARY_DARK = Color.parseColor("#0B2A4A")  // 짙은 남색: 연한 하늘색 위 글자
    private val C_INK = Color.parseColor("#0E1116")           // 광택 검정: 주요 버튼
    private val C_SKY = Color.parseColor("#DDEEFB")           // 사진 배경 하늘색: 안경 카드
    private val C_TINT = Color.parseColor("#E8F2FD")
    private val C_BG = Color.parseColor("#F4F8FC")
    private val C_LINE = Color.parseColor("#E3ECF5")
    private val C_TEXT = Color.parseColor("#0E1116")
    private val C_SUB = Color.parseColor("#5B6B7C")
    private val C_OK = Color.parseColor("#12A26B")
    private val C_WARN = Color.parseColor("#D85A30")

    private lateinit var pages: List<View>
    private lateinit var navItems: List<Pair<ImageView, TextView>>
    private lateinit var homeTitle: TextView
    private lateinit var homeSub: TextView
    private lateinit var homeDot: View
    private lateinit var stageView: TextView
    private lateinit var qView: TextView
    private lateinit var historyList: LinearLayout
    private var connectedNow = false
    private var connectingNow = false
    private lateinit var glassRowIcon: LinearLayout
    private lateinit var glassRowImg: ImageView
    private lateinit var glassRowSub: TextView
    private lateinit var glassRowTitle: TextView
    private var batteryPct: Int? = null
    private var lastQuestion = ""
    private lateinit var aiResultView: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, r: Int = 16, stroke: Int? = null) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat(); if (stroke != null) setStroke(dp(1), stroke)
    }
    private fun icon(res: Int, tint: Int, size: Int = 24) = ImageView(this).apply {
        setImageResource(res); imageTintList = android.content.res.ColorStateList.valueOf(tint)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }
    private fun text(t: String, size: Float, color: Int = C_TEXT, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD); setLineSpacing(0f, 1.15f)
    }
    private fun card(): LinearLayout = LinearLayout(this).apply {  // v0.20: 흰 카드 + 얇은 테두리
        orientation = LinearLayout.VERTICAL; background = rounded(Color.WHITE, 16, C_LINE); setPadding(dp(16), dp(14), dp(16), dp(14))
    }
    private fun lp(top: Int = 12) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
    private fun sectionTitle(t: String) = text(t, 13f, C_SUB, true).apply { setPadding(dp(4), dp(18), 0, dp(6)) }

    /** 큰 버튼: 아이콘 + 이름 (세로) */
    private fun bigAction(res: Int, label: String, primary: Boolean, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; minimumHeight = dp(96)
        val fg = if (primary) Color.WHITE else C_TEXT
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.parseColor(if (primary) "#40FFFFFF" else "#1A1F7AE0")),
            if (primary) rounded(C_INK, 20) else rounded(Color.WHITE, 20, C_LINE), null)
        addView(icon(res, if (primary) Color.WHITE else C_PRIMARY, 28))
        addView(text(label, 16f, fg, true).apply { setPadding(0, dp(8), 0, 0); gravity = Gravity.CENTER })
        isClickable = true; setOnClickListener { onClick() }
    }

    /** 설정 화면의 한 줄 (아이콘 + 글 + 오른쪽 화살표) */
    private fun listRow(res: Int, title: String, sub: String?, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56)
        setPadding(dp(4), dp(8), dp(4), dp(8))
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(C_TINT), null, rounded(Color.WHITE, 12))
        addView(LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER; background = rounded(C_TINT, 10); addView(icon(res, C_PRIMARY, 20))
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        col.addView(text(title, 16f)); if (sub != null) col.addView(text(sub, 13f, C_SUB))
        addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(icon(R.drawable.ic_chevron, C_SUB, 20))
        isClickable = true; setOnClickListener { onClick() }
    }

    private fun page(): Pair<ScrollView, LinearLayout> {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(24)) }
        return ScrollView(this).apply { isFillViewport = true; addView(col) } to col
    }

    private fun buildUi() {
        window.statusBarColor = C_BG
        if (Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C_BG) }

        // 상단 바
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(14), dp(12), dp(6)) }
        top.addView(ImageView(this).apply { setImageResource(R.mipmap.ic_app_small); clipToOutline = true; background = rounded(C_SKY, 11) }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })
        top.addView(text("AI 안경", 22f, C_TEXT, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(FrameLayout(this).apply {
            addView(icon(R.drawable.ic_help, C_SUB, 26).apply { layoutParams = FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER) })
            isClickable = true; contentDescription = "기능 설명서"
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(C_TINT), null, null)
            setOnClickListener { startActivity(Intent(this@MainActivity, ManualActivity::class.java)) }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(top)

        val frame = FrameLayout(this)
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ===== 홈 =====
        val (homeScroll, home) = page()
        // v0.20 안경 카드: 새 아이콘 사진을 크게 보여 주고 아래에 연결 상태
        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(C_SKY, 24); clipToOutline = true
            isClickable = true; setOnClickListener { if (!connectedNow) startScan() else showPage(3) }
        }
        statusCard.addView(ImageView(this).apply { setImageResource(R.drawable.hero_glasses); scaleType = ImageView.ScaleType.CENTER_CROP; adjustViewBounds = true },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)))
        val stRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), 0, dp(16), dp(16)) }
        homeDot = View(this).apply { background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(C_SUB) } }
        stRow.addView(homeDot, LinearLayout.LayoutParams(dp(10), dp(10)))
        val sc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
        homeTitle = text("안경 연결 중…", 18f, C_PRIMARY_DARK, true); homeSub = text("잠시만 기다려 주세요", 14f, Color.parseColor("#3D5A78"))
        sc.addView(homeTitle); sc.addView(homeSub)
        stRow.addView(sc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        stRow.addView(icon(R.drawable.ic_chevron, C_PRIMARY_DARK, 20))
        statusCard.addView(stRow)
        home.addView(statusCard, lp(4))

        // 대화 카드
        val talk = card()
        stageView = text("안경 뒤쪽 버튼을 누르고 말해 보세요", 14f, C_PRIMARY, true)
        talk.addView(stageView)
        qView = text("", 17f, C_TEXT, true).apply { setPadding(0, dp(8), 0, 0); visibility = View.GONE }
        talk.addView(qView)
        photo = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE
            clipToOutline = true; background = rounded(C_BG, 12) }
        talk.addView(photo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)).apply { topMargin = dp(10) })
        answerView = text("", 17f, C_TEXT).apply { setPadding(0, dp(10), 0, 0); setLineSpacing(0f, 1.3f) }
        talk.addView(answerView)
        val replay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = rounded(C_TINT, 20)
            setPadding(dp(14), dp(8), dp(16), dp(8)); isClickable = true
            addView(icon(R.drawable.ic_volume, C_PRIMARY, 18))
            addView(text("다시 듣기", 14f, C_PRIMARY, true).apply { setPadding(dp(6), 0, 0, 0) })
            setOnClickListener { if (answerView.text.isNotBlank()) speak(answerView.text.toString()) }
        }
        talk.addView(replay, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        home.addView(talk, lp(14))

        fun twoUp(a: View, b: View) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(a, LinearLayout.LayoutParams(0, dp(100), 1f).apply { marginEnd = dp(6) })
            addView(b, LinearLayout.LayoutParams(0, dp(100), 1f).apply { marginStart = dp(6) })
        }
        interpBtn = bigAction(R.drawable.ic_chat, "통역 모드", false) { toggleInterp() }
        home.addView(twoUp(bigAction(R.drawable.ic_camera, "보이는 것 설명", true) { photoAndDescribe("앱 버튼", 0) },
            bigAction(R.drawable.ic_translate, "보이는 글 번역", true) { photoAndDescribe("앱 버튼", 1) }), lp(14))
        home.addView(twoUp(interpBtn, bigAction(R.drawable.ic_replay, "다시 질문", false) { askLast() }), lp(12))
        previewBtn = bigAction(R.drawable.ic_camera, "카메라 보기", false) { togglePreview() }
        home.addView(twoUp(previewBtn, bigAction(R.drawable.ic_cloud, "안경 보관함", false) { startActivity(Intent(this, VaultActivity::class.java)) }), lp(12))
        val tips = card().apply { background = rounded(Color.WHITE, 16, C_LINE) }
        tips.addView(text("이렇게 써요", 14f, C_SUB, true))
        tips.addView(text("• 뒤쪽 버튼 → 말하기 → 잠깐 멈추면 AI가 대답\n• \"내 앞에 뭐가 있어?\"처럼 물으면 알아서 사진을 찍어요\n• \"사진 찍어\" · \"오늘 날씨 어때?\" · \"여기가 어디야?\"도 돼요\n• 앞쪽 버튼 → 설정한 동작 (장면 설명 / 글자 번역)\n• 전화가 오면 안경 터치 영역 1번 = 받기, 2번 = 거절", 15f, C_TEXT).apply { setPadding(0, dp(6), 0, 0); setLineSpacing(0f, 1.35f) })
        home.addView(tips, lp(14))

        // ===== 대화 기록 =====
        val (histScroll, hist) = page()
        hist.addView(text("대화 기록", 20f, C_PRIMARY_DARK, true).apply { setPadding(dp(4), dp(4), 0, 0) })
        hist.addView(text("항목을 누르면 답변을 다시 들려줘요", 14f, C_SUB).apply { setPadding(dp(4), dp(2), 0, 0) })
        historyList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hist.addView(historyList, lp(8))

        // ===== 보관함 =====
        val (vaultScroll, vault) = page()
        vault.addView(text("서버 보관함", 20f, C_PRIMARY_DARK, true).apply { setPadding(dp(4), dp(4), 0, 0) })
        val vb = card()
        vb.addView(text("안경 보관함", 17f, C_TEXT, true))
        vb.addView(text("제조사 앱으로 휴대폰에 받은 안경 사진·동영상을 날짜별로 모아 보고, 골라서 서버에 올려요.", 15f, C_SUB).apply { setPadding(0, dp(6), 0, dp(14)); setLineSpacing(0f, 1.3f) })
        vb.addView(bigAction(R.drawable.ic_camera, "안경 보관함 열기", true) { startActivity(Intent(this, VaultActivity::class.java)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)))
        vault.addView(vb, lp(12))
        val vc = card()
        vc.addView(text("고른 것만 올라가요", 17f, C_TEXT, true))
        vc.addView(text("이 앱이 받은 사진·녹음, 폰 갤러리의 사진·동영상을 골라 메인서버(woowatato-main › glasses)에 올려요. 자동으로 올라가는 건 없어요.", 15f, C_SUB).apply { setPadding(0, dp(6), 0, dp(14)); setLineSpacing(0f, 1.3f) })
        vc.addView(bigAction(R.drawable.ic_cloud, "사진·동영상 올리기", true) { startActivity(Intent(this, UploadActivity::class.java)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)))
        vault.addView(vc, lp(12))

        // ===== 설정 =====
        val (setScroll, set) = page()
        set.addView(text("설정", 20f, C_PRIMARY_DARK, true).apply { setPadding(dp(4), dp(4), 0, 0) })
        set.addView(sectionTitle("소리"))
        val volCard = card()
        val volLabel = text("", 16f, C_TEXT, true)
        fun showVol() { volLabel.text = "답변 음량  ${volBar.progress}%" }
        volCard.addView(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; addView(icon(R.drawable.ic_volume, C_PRIMARY, 22)); addView(volLabel.apply { setPadding(dp(10), 0, 0, 0) }) })
        val volRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, 0) }
        volBar = SeekBar(this).apply { max = 100; progress = prefs.getInt("vol", 100)
            progressTintList = android.content.res.ColorStateList.valueOf(C_PRIMARY); thumbTintList = android.content.res.ColorStateList.valueOf(C_PRIMARY)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, v: Int, fromUser: Boolean) { prefs.edit().putInt("vol", v).apply(); showVol() }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) { applyVolume(); speak("음량 ${volBar.progress}") }
            }) }
        fun stepBtn(t: String, d: Int) = TextView(this).apply {
            text = t; textSize = 22f; gravity = Gravity.CENTER; setTextColor(C_PRIMARY_DARK); setTypeface(null, Typeface.BOLD)
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.parseColor("#33534AB7")), rounded(C_TINT, 14), null)
            isClickable = true; contentDescription = if (d > 0) "음량 올리기" else "음량 내리기"
            setOnClickListener { volBar.progress = (volBar.progress + d).coerceIn(0, 100); applyVolume(); speak("음량 ${volBar.progress}") }
        }
        volRow.addView(stepBtn("−", -10), LinearLayout.LayoutParams(dp(56), dp(48)))
        volRow.addView(volBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        volRow.addView(stepBtn("+", 10), LinearLayout.LayoutParams(dp(56), dp(48)))
        volCard.addView(volRow)
        fun slider(title: String, max: Int, key: String, def: Int, fmt: (Int) -> String, onStop: () -> Unit): SeekBar {
            val lab = text("", 16f, C_TEXT, true).apply { setPadding(0, dp(14), 0, 0) }
            val sb = SeekBar(this).apply { this.max = max; progress = prefs.getInt(key, def)
                progressTintList = android.content.res.ColorStateList.valueOf(C_PRIMARY); thumbTintList = android.content.res.ColorStateList.valueOf(C_PRIMARY)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: SeekBar, v: Int, u: Boolean) { prefs.edit().putInt(key, v).apply(); lab.text = "$title  ${fmt(v)}" }
                    override fun onStartTrackingTouch(b: SeekBar) {}
                    override fun onStopTrackingTouch(b: SeekBar) { onStop() }
                }) }
            lab.text = "$title  ${fmt(sb.progress)}"
            volCard.addView(lab); volCard.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
            return sb
        }
        boostBar = slider("소리 키우기", 15, "boost", 10, { if (it == 0) "끔" else "+${it}dB" }) { speak("소리 크기 확인입니다") }
        rateBar = slider("말하기 속도", 7, "rate", 3, { "%.1f배".format(0.8 + it * 0.1) }) { speak("말하기 속도 확인입니다") }
        volCard.addView(text("그래도 작으면 안경 앞쪽 버튼을 빠르게 2번 (볼륨+), 폰 블루투스 설정의 '미디어 볼륨 동기화' 켜기", 13f, C_SUB).apply { setPadding(0, dp(8), 0, 0) })
        showVol()
        set.addView(volCard)

        set.addView(sectionTitle("질문하는 방식"))
        val optCard = card()
        fun sw(title: String, sub: String, key: String, def: Boolean): CompoundButton {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(60) }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(title, 16f)); col.addView(text(sub, 13f, C_SUB))
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val s = Switch(this).apply {
                isChecked = prefs.getBoolean(key, def)
                thumbTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(C_PRIMARY, Color.parseColor("#BDBACB")))
                trackTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Color.parseColor("#AFA9EC"), Color.parseColor("#E1DFEA")))
                setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply() }
            }
            row.addView(s)
            row.setOnClickListener { s.toggle() }
            optCard.addView(row)
            return s
        }
        autoEnd = sw("말 멈추면 자동으로 끝내기", "1.2초 조용하면 질문 완료", "autoend", true)
        autoAsk = sw("말 끝나면 바로 질문", "끄면 '다시 질문'을 눌러야 보내요", "auto", true)

        withPhoto = sw("모든 질문에 사진 붙이기", "끄면 AI가 필요할 때만 찍어요 (추천)", "photo", false)
        sw("위치 쓰기 (도시 이름만)", "\"여기가 어디야\"·날씨 질문에 지역을 알려 줘요", "place", true).setOnCheckedChangeListener { _, v ->
            prefs.edit().putBoolean("place", v).apply()
            if (v && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 2)
        }
        sw("전화 건 사람 이름 읽어 주기", "전화가 오면 \"○○ 님 전화예요\"라고 말해요", "caller", false).setOnCheckedChangeListener { _, v ->
            prefs.edit().putBoolean("caller", v).apply()
            if (v) {
                val need = arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS)
                    .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 2)
            }
        }
        fun choice(card: LinearLayout, title: String, sub: String?, opts: List<String>, key: String, def: Int, perRow: Int = 3) {
            card.addView(text(title, 16f).apply { setPadding(0, dp(12), 0, 0) })
            if (sub != null) card.addView(text(sub, 13f, C_SUB))
            val pills = ArrayList<TextView>()
            fun paint() { val sel = prefs.getInt(key, def); pills.forEachIndexed { i, t ->
                t.setTextColor(if (i == sel) Color.WHITE else C_PRIMARY_DARK); t.background = rounded(if (i == sel) C_PRIMARY else C_TINT, 12) } }
            opts.chunked(perRow).forEachIndexed { r, chunk ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
                chunk.forEachIndexed { c, o ->
                    val idx = r * perRow + c
                    val t = TextView(this).apply { text = o; textSize = 15f; gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD); maxLines = 1
                        isClickable = true; setOnClickListener { prefs.edit().putInt(key, idx).apply(); paint() } }
                    pills += t
                    row.addView(t, LinearLayout.LayoutParams(0, dp(44), 1f).apply { if (c < perRow - 1) marginEnd = dp(6) })
                }
                repeat(perRow - chunk.size) { row.addView(View(this), LinearLayout.LayoutParams(0, dp(44), 1f)) }
                card.addView(row)
            }
            paint()
        }
        choice(optCard, "앞쪽 버튼 동작", "앞쪽 버튼을 누르면 사진을 찍은 뒤", listOf("장면 설명", "글자 번역", "사진 저장만"), "front_mode", if (prefs.getBoolean("front", true)) 0 else 2)
        choice(optCard, "말 끝 기다림", "짧을수록 빨리 대답해요", listOf("0.6초", "0.9초", "1.2초"), "end_ms", 1)
        optCard.addView(View(this), LinearLayout.LayoutParams(1, dp(10)))
        set.addView(optCard)

        set.addView(sectionTitle("통역 언어"))
        val langCard = card()
        choice(langCard, "상대방 언어", "한국어 ↔ 이 언어로 통역해요", LANGS, "lang", 1)
        choice(langCard, "통역할 소리를 듣는 곳", "텔레비전·영화는 휴대폰 마이크가 더 잘 들려요", listOf("안경 마이크", "휴대폰 마이크"), "interp_mic", 0, 2)
        langCard.addView(View(this), LinearLayout.LayoutParams(1, dp(8)))
        set.addView(langCard)

        set.addView(sectionTitle("AI 연결 (Gemini)"))
        val aiCard = card()
        keyEdit = EditText(this).apply {
            hint = "API 키 붙여넣기"; textSize = 16f; isSingleLine = true; setTextColor(C_TEXT); setHintTextColor(C_SUB)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("api_key", "") ?: "")
        }
        modelEdit = EditText(this).apply { textSize = 15f; isSingleLine = true; setTextColor(C_TEXT); setText(prefs.getString("model", Gemini.DEFAULT_MODEL)) }
        aiCard.addView(text("API 키", 13f, C_SUB)); aiCard.addView(keyEdit)
        aiCard.addView(text("모델", 13f, C_SUB).apply { setPadding(0, dp(8), 0, 0) }); aiCard.addView(modelEdit)
        val aiBtns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        aiBtns.addView(pill("저장", false) { saveKey(); aiResult(1, "💾 저장했어요 · 키 끝자리 …" + key().takeLast(4)) }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(6) })
        aiBtns.addView(pill("연결 테스트", true) { testGemini() }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(6) })
        aiCard.addView(aiBtns)
        aiResultView = text("", 15f, C_TEXT, true).apply { setPadding(dp(14), dp(12), dp(14), dp(12)); visibility = View.GONE }
        aiCard.addView(aiResultView, lp(10))
        set.addView(aiCard)

        set.addView(sectionTitle("더 보기"))
        val more = card().apply { setPadding(dp(8), dp(4), dp(8), dp(4)) }
        val gRow = listRow(R.drawable.ic_glasses, "안경 연결", "확인 중…") {
            if (connectingNow) return@listRow
            connectingNow = true; updateHome()
            if (connectedNow) { disconnect(); connectingNow = true; updateHome(); main.postDelayed({ startScan() }, 600) } else startScan()
        }
        glassRowIcon = gRow.getChildAt(0) as LinearLayout
        glassRowImg = glassRowIcon.getChildAt(0) as ImageView
        val gCol = gRow.getChildAt(1) as LinearLayout
        glassRowTitle = gCol.getChildAt(0) as TextView; glassRowSub = gCol.getChildAt(1) as TextView
        more.addView(gRow)
        more.addView(listRow(R.drawable.ic_help, "기능 설명서", "안경 그림과 사용법") { startActivity(Intent(this, ManualActivity::class.java)) })
        more.addView(listRow(R.drawable.ic_code, "개발자 화면", "로그 · 신호 확인 · 점검 도구") { showPage(4) })
        set.addView(more)

        // ===== 개발자 화면 =====
        val dev = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(8)) }
        dev.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text("‹ 설정", 16f, C_PRIMARY, true).apply { setPadding(dp(4), dp(8), dp(12), dp(8)); isClickable = true; setOnClickListener { showPage(3) } })
            addView(text("개발자 화면", 18f, C_PRIMARY_DARK, true))
        })
        status = text("상태: 연결 안 됨", 14f, C_SUB)
        dev.addView(status)
        val ind = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        frontView = text("앞쪽 버튼 —", 14f, C_PRIMARY_DARK, true).apply { gravity = Gravity.CENTER; background = rounded(C_TINT, 10); setPadding(0, dp(10), 0, dp(10)) }
        button = text("뒤쪽 버튼 —", 14f, C_PRIMARY_DARK, true).apply { gravity = Gravity.CENTER; background = rounded(C_TINT, 10); setPadding(0, dp(10), 0, dp(10)) }
        ind.addView(frontView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        ind.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
        dev.addView(ind)
        fun tools(vararg items: Pair<String, () -> Unit>) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0)
            items.forEach { (t, a) -> addView(pill(t, false, 13f) { a() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(4) }) }
        }
        dev.addView(tools("연결" to { startScan() }, "해제" to { disconnect() }, "배터리" to { sendBattery() }, "초기화" to { sendInit() }))
        dev.addView(tools("▶ 녹음" to { playLast() }, "녹음 공유" to { shareWav() }, "로그 복사" to { copyLog() }, "로그 공유" to { shareLog() }))
        logView = TextView(this).apply { textSize = 11.5f; typeface = Typeface.MONOSPACE; setTextColor(C_TEXT); setTextIsSelectable(true) }
        scroll = ScrollView(this).apply { background = rounded(Color.WHITE, 12, C_LINE); setPadding(dp(8), dp(8), dp(8), dp(8)); addView(logView) }
        dev.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(8) })

        pages = listOf(homeScroll, histScroll, vaultScroll, setScroll, dev)
        pages.forEach { frame.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }

        // 아래 탭
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.WHITE); setPadding(0, dp(6), 0, dp(8)); elevation = dp(6).toFloat()
        }
        val items = mutableListOf<Pair<ImageView, TextView>>()
        listOf(R.drawable.ic_home to "홈", R.drawable.ic_chat to "대화 기록", R.drawable.ic_cloud to "보관함", R.drawable.ic_settings to "설정").forEachIndexed { i, (res, label) ->
            val iv = icon(res, C_SUB, 24); val tv = text(label, 12f, C_SUB).apply { gravity = Gravity.CENTER }
            nav.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; minimumHeight = dp(56)
                addView(iv); addView(tv); isClickable = true; contentDescription = label
                background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(C_TINT), null, null)
                setOnClickListener { showPage(i) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            items += iv to tv
        }
        navItems = items
        root.addView(nav)
        setContentView(root)
        showPage(0)
        loadHistory()
    }

    private fun pill(label: String, primary: Boolean, size: Float = 16f, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = size; gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD)
        setTextColor(if (primary) Color.WHITE else C_PRIMARY_DARK); maxLines = 1
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.parseColor("#33000000")),
            rounded(if (primary) C_INK else C_TINT, 14), null)
        isClickable = true; setOnClickListener { onClick() }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun showPage(i: Int) {
        pages.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
        val navSel = if (i == 4) 3 else i
        navItems.forEachIndexed { k, (iv, tv) ->
            val c = if (k == navSel) C_PRIMARY else C_SUB
            iv.imageTintList = android.content.res.ColorStateList.valueOf(c); tv.setTextColor(c)
            tv.setTypeface(null, if (k == navSel) Typeface.BOLD else Typeface.NORMAL)
        }
        if (i == 1) renderHistory()
    }

    /** 홈 연결 카드 갱신 */
    private fun updateHome() = main.post {
        if (!::homeTitle.isInitialized) return@post
        homeTitle.text = if (connectedNow) "M89S 연결됨" else "안경 연결 안 됨"
        homeSub.text = if (connectedNow) "배터리 " + (batteryPct?.let { "$it%" } ?: "확인 중") + " · 자동 연결" else "눌러서 다시 연결"
        if (connectingNow && !connectedNow) { homeTitle.text = "안경 연결 중…"; homeSub.text = "잠시만 기다려 주세요" }
        (homeDot.background as android.graphics.drawable.GradientDrawable).setColor(if (connectedNow) C_OK else if (connectingNow) C_SUB else C_WARN)
        if (::glassRowIcon.isInitialized) {
            val (bg, fg, title, sub) = when {
                connectedNow -> listOf(Color.parseColor("#E1F5EE"), C_OK, "안경 연결됨", "배터리 " + (batteryPct?.let { "$it%" } ?: "확인 중") + " · 누르면 다시 연결")
                connectingNow -> listOf(C_TINT, C_SUB, "안경 연결 중…", "잠시만 기다려 주세요")
                else -> listOf(Color.parseColor("#FAECE7"), C_WARN, "안경 연결 안 됨", "눌러서 연결")
            }
            glassRowIcon.background = rounded(bg as Int, 10)
            glassRowImg.imageTintList = android.content.res.ColorStateList.valueOf(fg as Int)
            glassRowTitle.text = title as String; glassRowTitle.setTextColor(if (connectedNow) Color.parseColor("#085041") else if (connectingNow) C_TEXT else Color.parseColor("#712B13"))
            glassRowSub.text = sub as String
        }
    }

    /** 홈 대화 카드의 단계 표시: 듣는 중 → 생각하는 중 → 말하는 중 */
    private fun stage(s: String) = main.post { if (::stageView.isInitialized) stageView.text = s }
    private fun setQuestion(q: String) = main.post {
        lastQuestion = q
        qView.text = "\"$q\""; qView.visibility = if (q.isBlank()) View.GONE else View.VISIBLE
    }

    // ---- 대화 기록 (폰에 최근 100개) ----
    private val history = ArrayList<org.json.JSONObject>()
    private fun loadHistory() {
        try { val a = org.json.JSONArray(prefs.getString("history", "[]")); for (i in 0 until a.length()) history += a.getJSONObject(i) } catch (_: Exception) {}
    }
    private fun addHistory(q: String, a: String, img: String?) = main.post {
        history.add(0, org.json.JSONObject().put("t", System.currentTimeMillis()).put("q", q).put("a", a).put("img", img ?: ""))
        while (history.size > 100) history.removeAt(history.size - 1)
        prefs.edit().putString("history", org.json.JSONArray(history).toString()).apply()
    }
    private fun renderHistory() {
        historyList.removeAllViews()
        if (history.isEmpty()) { historyList.addView(text("아직 대화가 없어요", 15f, C_SUB).apply { setPadding(dp(4), dp(16), 0, 0) }); return }
        val tf2 = SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA)
        for (h in history) {
            val c = card()
            c.addView(text(tf2.format(Date(h.optLong("t"))), 12f, C_SUB))
            if (h.optString("q").isNotBlank()) c.addView(text("\"${h.optString("q")}\"", 16f, C_PRIMARY_DARK, true).apply { setPadding(0, dp(4), 0, 0) })
            val img = h.optString("img")
            if (img.isNotBlank() && File(img).exists()) c.addView(ImageView(this).apply {
                setImageBitmap(BitmapFactory.decodeFile(img)); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = rounded(C_BG, 10)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)).apply { topMargin = dp(8) })
            c.addView(text(h.optString("a"), 15f, C_TEXT).apply { setPadding(0, dp(6), 0, 0); setLineSpacing(0f, 1.3f) })
            c.isClickable = true; c.setOnClickListener { speak(h.optString("a")) }
            historyList.addView(c, lp(10))
        }
    }

    /** 버튼 모양: primary = 보라 바탕 흰 글씨, 아니면 연보라 바탕 진한 글씨 */
    private fun styled(b: Button, label: String, primary: Boolean): Button = b.apply {
        val dp = resources.displayMetrics.density
        text = label; isAllCaps = false; textSize = 14f; stateListAnimator = null
        setTextColor(if (primary) Color.WHITE else Color.parseColor("#2A1F7A"))
        setPadding((10 * dp).toInt(), 0, (10 * dp).toInt(), 0)
        background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(Color.parseColor("#33FFFFFF")),
            android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor(if (primary) "#5B4BD6" else "#E3E0F5")); cornerRadius = 12 * dp
            }, null)
    }

    private fun log(msg: String) {
        val line = "${tf.format(Date())} $msg"
        main.post {
            fullLog.append(line).append('\n')
            shown.addLast(line); while (shown.size > 400) shown.removeFirst()
            logView.text = shown.joinToString("\n")
            scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    private fun setStatus(s: String) = main.post { status.text = "상태: $s" }

    private fun clearShown() { shown.clear(); logView.text = "" }

    private fun copyLog() {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("glasses-log", fullLog.toString()))
        Toast.makeText(this, "로그 전체를 복사했어요", Toast.LENGTH_SHORT).show()
    }

    private fun shareLog() {
        try {
            val f = File(cacheDir, "glasses-log.txt"); f.writeText(fullLog.toString())
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, fullLog.toString())
                putExtra(Intent.EXTRA_SUBJECT, "안경 진단기 로그")
            }, "로그 공유"))
        } catch (e: Exception) { log("공유 실패: ${e.message}") }
    }

    // ---------------- 권한 ----------------
    private fun needed(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun hasPerms() = needed().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 3) { if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) startPhoneMic() else { toast("마이크 권한이 있어야 휴대폰 마이크로 들을 수 있어요"); if (interp) toggleInterp() }; return }
        if (requestCode != 1) return
        if (hasPerms()) {
            log("권한 허용됨"); startScan()
            // 알림(연결 유지)·대략 위치는 처음 한 번만 물어본다
            val extra = buildList {
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                if (prefs.getBoolean("place", true)) add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (extra.isNotEmpty() && !prefs.getBoolean("asked_extra", false)) { prefs.edit().putBoolean("asked_extra", true).apply(); requestPermissions(extra.toTypedArray(), 2) }
        } else log("권한이 거부됐어요. '근처 기기' 권한을 허용해 주세요.")
    }

    // ---------------- 검색·연결 ----------------
    private fun startScan() {
        if (!hasPerms()) { requestPermissions(needed(), 1); return }
        val a = adapter ?: run { log("이 폰에서 블루투스를 찾을 수 없어요"); return }
        if (!a.isEnabled) { log("블루투스가 꺼져 있어요. 켠 뒤 다시 눌러 주세요."); return }
        if (gatt != null) { log("이미 연결(시도) 중이에요"); return }
        triedAuto = false; userOff = false
        // 안경은 이미 폰에 '등록된 기기'라서 검색 없이 바로 연결해 본다
        val bonded = a.bondedDevices.filter { (it.name ?: "").contains("M89", true) }
        log("등록된 기기 중 안경: " + (bonded.joinToString { "${it.name} (…${it.address.takeLast(5)}, 종류 ${typeName(it.type)})" }.ifEmpty { "없음" }))
        if (bonded.isNotEmpty()) {
            val d = bonded.first()
            log("검색 없이 등록된 안경으로 바로 연결합니다")
            connect(d, d.name ?: "안경")
            return
        }
        val scanner = a.bluetoothLeScanner ?: run { log("BLE 검색기를 열 수 없어요"); return }
        if (scanning) return
        scanning = true
        setStatus("안경 찾는 중… (최대 15초)")
        log("BLE 검색 시작: 이름에 'M89'가 들어간 기기")
        val seen = HashSet<String>(); val others = HashSet<String>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, r: ScanResult) {
                val name = r.scanRecord?.deviceName ?: r.device.name ?: return
                if (!name.contains("M89", true)) {
                    if (others.size < 15 && others.add(name)) log("  (주변 기기: $name)")
                    return
                }
                if (seen.add(r.device.address)) log("발견: $name  신호세기 ${r.rssi}dBm")
                if (scanning) {
                    scanning = false
                    try { scanner.stopScan(this) } catch (_: Exception) {}
                    connect(r.device, name)
                }
            }
            override fun onScanFailed(errorCode: Int) { scanning = false; log("검색 실패 코드 $errorCode"); setStatus("검색 실패") }
        }
        scanCb = cb
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        main.postDelayed({
            if (scanning) {
                scanning = false
                try { scanner.stopScan(cb) } catch (_: Exception) {}
                log("15초 동안 안경을 못 찾았어요. 안경 전원과 Genimiro 강제 중지를 확인해 주세요.")
                connectedNow = false; connectingNow = false; updateHome()
                setStatus("안경을 찾지 못함")
            }
        }, 15000)
    }

    private fun typeName(t: Int) = when (t) {
        BluetoothDevice.DEVICE_TYPE_CLASSIC -> "일반"; BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
        BluetoothDevice.DEVICE_TYPE_DUAL -> "일반+BLE"; else -> "모름"
    }

    private var scanCb: ScanCallback? = null
    private var triedAuto = false

    private fun connect(dev: BluetoothDevice, name: String) {
        connectingNow = true; updateHome()
        setStatus("$name 연결 중…")
        log("연결 시도: $name")
        gatt = dev.connectGatt(this, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    private var wasReady = false
    private var userOff = false

    private fun disconnect() {
        userOff = true; wasReady = false; KeepAliveService.stop(this)
        if (scanning) { scanning = false; try { scanCb?.let { adapter?.bluetoothLeScanner?.stopScan(it) } } catch (_: Exception) {} ; log("검색 중지") }
        gatt?.let { it.disconnect(); it.close() }
        gatt = null; writeChar = null; queue.clear(); busy = false
        setStatus("연결 해제함"); log("연결 해제"); connectedNow = false; connectingNow = false; updateHome()
    }

    override fun onDestroy() { phoneMic?.stop(); runCatching { callRx?.let { unregisterReceiver(it) } }; disconnect(); tts?.shutdown(); super.onDestroy() }

    // ---------------- 작업 줄 세우기 ----------------
    private fun enqueue(op: () -> Unit) { main.post { queue.addLast(op); if (!busy) next() } }
    private fun next() {
        val op = queue.removeFirstOrNull()
        if (op == null) { busy = false; return }
        busy = true; op()
    }
    private fun done() = main.post { next() }

    // ---------------- GATT ----------------
    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, st: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log("✅ BLE 연결됨 (status=$st)")
                setStatus("연결됨 · MTU 요청 중")
                main.postDelayed({ g.requestMtu(517) }, 300)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log("❌ 연결 끊김 (status=$st)")
                connectedNow = false; connectingNow = (writeChar == null && !triedAuto); updateHome()
                setStatus("연결 끊김")
                val dev = g.device
                g.close(); if (gatt == g) gatt = null
                if (writeChar == null && !triedAuto) {
                    triedAuto = true
                    log("연결이 바로 안 됐어요. '자동 연결' 방식으로 다시 기다립니다 (안경 전원을 껐다 켜면 빨리 붙어요)")
                    setStatus("자동 연결 대기 중…")
                    main.postDelayed({ gatt = dev.connectGatt(this@MainActivity, true, this, BluetoothDevice.TRANSPORT_LE) }, 500)
                }
                writeChar = null; main.post { queue.clear(); busy = false }
                // v0.19 자동 재연결: 쓰다가 끊기면(안경 꺼짐·멀어짐) 안경이 다시 보이는 대로 붙는다
                if (wasReady && !userOff) {
                    wasReady = false
                    log("🔄 연결이 끊겨 자동으로 다시 연결을 기다려요 (안경을 켜거나 가까이 가면 붙어요)")
                    connectingNow = true; updateHome(); KeepAliveService.start(this@MainActivity, "안경 연결이 끊겨 다시 연결을 기다리는 중")
                    main.postDelayed({ if (gatt == null && !userOff) { triedAuto = true; gatt = dev.connectGatt(this@MainActivity, true, this, BluetoothDevice.TRANSPORT_LE) } }, 1500)
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, st: Int) {
            log("MTU 결과: $mtu (status=$st)")
            setStatus("연결됨 · 서비스 검색 중")
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, st: Int) {
            log("서비스 검색 완료 (status=$st)")
            val notifyTargets = mutableListOf<BluetoothGattCharacteristic>()
            for (s in g.services) {
                log("■ 서비스 ${s.uuid}")
                for (c in s.characteristics) {
                    val p = c.properties
                    val props = buildList {
                        if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("READ")
                        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("WRITE")
                        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("WRITE_NR")
                        if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("NOTIFY")
                        if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("INDICATE")
                    }.joinToString("/")
                    log("   └ 핸들 0x%04X  %s  [%s]".format(c.instanceId, c.uuid, props))
                    val custom = !isStandard(s.uuid)
                    if (custom && (p and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0)
                        notifyTargets += c
                }
            }
            // 기록에서 Genimiro가 명령을 쓴 곳: 핸들 0x000C
            val all = g.services.flatMap { it.characteristics }
            writeChar = all.firstOrNull { it.instanceId == 0x000C && it.isWritable() }
                ?: all.firstOrNull { !isStandard(it.service.uuid) && it.isWritable() }
            log("명령 보낼 곳: " + (writeChar?.let { "핸들 0x%04X %s".format(it.instanceId, it.uuid) } ?: "못 찾음"))
            for (c in notifyTargets) enqueue { subscribe(g, c) }
            enqueue {
                log("✅ 준비 완료. 이제 안경 뒤쪽 버튼을 눌러 보세요.")
                connectedNow = true; connectingNow = false; wasReady = true; updateHome()
                KeepAliveService.start(this@MainActivity)
                main.postDelayed({ sendBattery() }, 300)
                setStatus("준비 완료 · 버튼을 눌러 보세요")
                done()
            }
        }

        @Deprecated("Android 12 이하")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            // Android 13 이상은 아래 새 함수도 함께 불리므로 한 번만 처리한다
            if (Build.VERSION.SDK_INT < 33) { @Suppress("DEPRECATION") onData(c, c.value ?: ByteArray(0)) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            onData(c, value)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, st: Int) {
            log("알림 구독 핸들 0x%04X → status=%d".format(d.characteristic.instanceId, st)); done()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, st: Int) {
            log("보냄 완료 (status=$st)"); done()
        }
    }

    private fun BluetoothGattCharacteristic.isWritable() =
        properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0

    private fun isStandard(u: UUID): Boolean {
        val s = u.toString().lowercase()
        return s.endsWith("-0000-1000-8000-00805f9b34fb") && (s.startsWith("00001800") || s.startsWith("00001801") || s.startsWith("0000180a") || s.startsWith("0000180f"))
    }

    @Suppress("DEPRECATION")
    private fun subscribe(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(c, true)
        val d = c.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
        if (d == null) { log("CCCD 없음: 0x%04X".format(c.instanceId)); done(); return }
        val v = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        if (Build.VERSION.SDK_INT >= 33) {
            if (g.writeDescriptor(d, v) != BluetoothStatusCodes.SUCCESS) { log("구독 요청 실패 0x%04X".format(c.instanceId)); done() }
        } else {
            d.value = v
            if (!g.writeDescriptor(d)) { log("구독 요청 실패 0x%04X".format(c.instanceId)); done() }
        }
    }

    @Suppress("DEPRECATION")
    private fun send(bytes: ByteArray, label: String) {
        val g = gatt; val c = writeChar
        if (g == null || c == null) { log("연결 후에 눌러 주세요"); return }
        enqueue {
            log("→ 보냄 [$label] ${Protocol.hex(bytes)}")
            val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            val ok = if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, bytes, type) == BluetoothStatusCodes.SUCCESS
            else { c.writeType = type; c.value = bytes; g.writeCharacteristic(c) }
            if (!ok) { log("보내기 실패"); done() }
            else if (type == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) done()
        }
    }

    private fun sendBattery() = send(Protocol.BATTERY, "배터리 확인 17")

    /** Genimiro 연결 직후와 같은 명령을 같은 순서로 보낸다. 음성이 깨지는 원인이 '초기화 안 함'인지 확인용. */
    private fun sendInit() {
        if (gatt == null || writeChar == null) { log("연결 후에 눌러 주세요"); return }
        log("② Genimiro 초기화 순서 그대로 보내기 시작")
        Protocol.genimiroInit().forEach { (label, b) -> send(b, label) }
        enqueue { log("② 초기화 보내기 끝. 이제 뒤쪽 버튼으로 음성을 다시 녹음해 보세요."); done() }
    }

    // ---------------- 받은 데이터 ----------------
    private fun onData(c: BluetoothGattCharacteristic, v: ByteArray) {
        val h = c.instanceId
        // 사진 (52 58 … 58 52)
        if (v.size >= 6 && v[0] == 0x52.toByte() && v[1] == 0x58.toByte()) { onPhoto(v); return }

        val f = Protocol.parseAc55(v)
        if (f == null) { log("← 0x%04X (%d바이트) %s".format(h, v.size, Protocol.hex(v))); return }

        if (f.cmd == 0x46) {          // 음성: 마이크 켜짐(97)~꺼짐(51) 또는 말 끝 감지까지 한 덩어리
            main.post {
                if (suppressAudio) { ignored++; return@post }
                if (interp && interpMic() == 1) return@post        // 휴대폰 마이크로 통역 중이면 안경 소리는 쓰지 않음
                if (audioCount == 0) {
                    audioStart = System.currentTimeMillis(); gate = VoiceGate(endSilenceMs = endMs(), firstSpeechMs = if (interp) 600000 else 5000, maxMs = if (interp) 10000 else 30000); log("🎤 음성 데이터 시작 (Opus)")
                    if (interp) stage("🌐 통역 중 · 듣고 있어요") else { stage("🎤 듣고 있어요… 말을 멈추면 자동으로 끝나요"); setQuestion(""); answerView.text = ""; photo.visibility = View.GONE; askPhoto = null }
                }
                audioCount++
                audioPackets.add(f.data)
                if (audioCount <= 3) log("   조각#$audioCount (${f.data.size}바이트) ${Protocol.hex(f.data, 16)}")
                main.removeCallbacks(audioEnd); main.postDelayed(audioEnd, 3000)
                if (autoEnd.isChecked) when (gate?.push(f.data)) {
                    VoiceGate.Result.END_SPOKE -> { log("🗣 말이 끝남 (${endMs()}ms 조용함)"); finishAudio(); if (!interp) stopGlassesMic() }
                    VoiceGate.Result.END_MAX -> { log("⏱ 최대 길이라 끊습니다"); finishAudio(); if (!interp) stopGlassesMic() }
                    VoiceGate.Result.END_NO_SPEECH -> { log("🤐 5초 동안 말소리가 없어 취소"); discardAudio(); stopGlassesMic() }
                    else -> {}
                }
            }
            return
        }
        // 마이크 켜짐/꺼짐으로 한 덩어리를 구분 (사진 찍을 때 잠깐 끊기는 건 무시)
        if (f.cmd == 0x97 || f.cmd == 0x51 || (f.cmd == 0xF8 && f.data.firstOrNull()?.toInt() == 1)) main.post {
            if (suppressAudio) { log("   (56 보낸 뒤 무시한 음성 조각 ${ignored}개)"); suppressAudio = false; ignored = 0 }
            else if (f.cmd == 0x51 && audioCount > 0) finishAudio()
        }

        val ck = if (f.checksumOk) "" else " ⚠합계 불일치"
        var extra = ""
        when (f.cmd) {
            0x17 -> {
                // 두 바이트가 각 자리 숫자('0'=0x30). 100%는 앞자리가 ':'(0x3A = 10)로 온다 → 10*10+0
                val b = if (f.data.size >= 2) ((f.data[0].toInt() and 0xFF) - 0x30) * 10 + ((f.data[1].toInt() and 0xFF) - 0x30) else null
                extra = " → 배터리 ${b ?: "?"}%"; if (b != null && b in 0..100) batteryPct = b; updateHome()
            }
            0x64 -> extra = " → \"${Protocol.ascii(f.data)}\""
            0xF8 -> {
                val front = f.data.isNotEmpty() && f.data[0].toInt() == 0
                extra = if (front) " → 앞쪽 버튼" else " → 뒤쪽 버튼"
                if (front) main.post { if (frontMode() != 2 && key().isNotEmpty() && !interp) { frontPending = true; stage("📷 안경이 사진 저장 중… 이어서 " + (if (frontMode() == 1) "번역할" else "설명할") + " 사진을 찍어요") } }
                main.post {
                    val v = if (front) frontView else button
                    if (front) { frontCount++; v.text = "🟠 앞쪽 버튼 눌림! (${frontCount}회)" }
                    else { rearCount++; v.text = "🔵 뒤쪽 버튼 눌림! (${rearCount}회)" }
                    v.background = rounded(Color.parseColor("#C9F2D9"), 10)
                    main.postDelayed({ v.background = rounded(C_TINT, 10) }, 1500)
                }
            }
            0x42 -> {
                extra = " → 사진 번호 ${f.data.lastOrNull()?.toInt()?.and(0xFF)}"
                main.post { if (frontPending) { frontPending = false; main.postDelayed({ photoAndDescribe("앞쪽 버튼", frontMode()) }, 300) } }
            }
            0x53 -> { val b = f.data.lastOrNull()?.toInt()?.and(0xFF); extra = " → 값 $b"; if (b != null && b in 1..100) { batteryPct = b; updateHome() } }
        }
        log("← %02X %s  데이터[%s]%s%s".format(f.cmd, Protocol.name(f.cmd), Protocol.hex(f.data, 24), extra, ck))
    }

    private fun discardAudio() { main.removeCallbacks(audioEnd); audioCount = 0; audioPackets.clear(); gate = null }

    /** 말이 끝나면 안경 AI 대화(마이크)를 끈다: Genimiro가 답변 뒤 보낸 56 00 [추정] */
    private fun stopGlassesMic() {
        suppressAudio = true; ignored = 0
        send(Protocol.cmd(0x56, 0x00), "AI 대화 종료 56 00")
        main.postDelayed({ if (suppressAudio) { log("   56 보낸 뒤 3초간 들어온 음성 조각 ${ignored}개 (0이면 마이크가 꺼진 것)"); suppressAudio = false; ignored = 0 } }, 3000)
    }

    private fun finishAudio() {
        main.removeCallbacks(audioEnd)
        val spoken = gate?.speechFrames ?: -1
        gate = null
        if (audioCount == 0) return
        // v0.19 계속 통역: 말소리 없는 10초 조각(배경음·조용함)은 보내지 않는다
        if (interp && spoken in 0..7) { log("🌐 말소리 없는 조각이라 건너뜀 (${audioCount}개)"); audioCount = 0; audioPackets.clear(); return }
        val ms = System.currentTimeMillis() - audioStart
        log("🎤 음성 데이터 끝: ${audioCount}개 조각 (소리 길이 약 ${"%.1f".format(audioCount * 0.02)}초, 받은 시간 ${"%.1f".format(ms / 1000.0)}초)")
        val toc = audioPackets.groupingBy { "%02X".format(it.firstOrNull()?.toInt()?.and(0xFF) ?: 0) }.eachCount()
            .entries.sortedByDescending { it.value }.take(5).joinToString { "${it.key}×${it.value}" }
        val lens = audioPackets.groupingBy { it.size }.eachCount().entries.sortedByDescending { it.value }.take(3).joinToString { "${it.key}B×${it.value}" }
        log("   첫 바이트 분포: $toc · 길이: $lens")
        val pk = ArrayList(audioPackets)
        audioCount = 0; audioPackets.clear()
        if (pk.size < 25) return   // 0.5초 미만은 저장하지 않음
        val name = "voice_" + SimpleDateFormat("HHmmss", Locale.KOREA).format(Date(audioStart)) + ".wav"
        Thread {
            try {
                val dir = File(getExternalFilesDir(null), "voice").apply { mkdirs() }
                val r = OpusWav.decodeToWav(pk, File(dir, name))
                lastWav = r.file
                main.post { if (interp) { if (r.seconds >= 0.6) translateVoice(r.file) } else if (autoAsk.isChecked && r.seconds >= 0.8) askLast() }
                log("💾 음성 저장: ${r.file.name} (${"%.1f".format(r.seconds)}초, ${r.sampleRate}Hz, 최대 ${r.peak}, 평균 ${r.rms}, 오류 ${r.errors}) → '▶ 마지막 음성'으로 들어 보세요")
            } catch (e: Exception) { log("음성 변환 실패: ${e.javaClass.simpleName} ${e.message}") }
        }.start()
    }

    // ---------------- Gemini ----------------
    private fun saveKey() {
        prefs.edit().putString("api_key", keyEdit.text.toString().trim()).putString("model", modelEdit.text.toString().trim()).apply()
        val k = keyEdit.text.toString().trim()
        log("키 저장됨 (" + (if (k.length > 4) "…" + k.takeLast(4) else "비어 있음") + "), 모델 ${modelEdit.text}")
    }
    private fun key() = keyEdit.text.toString().trim()
    private fun model() = modelEdit.text.toString().trim().ifEmpty { Gemini.DEFAULT_MODEL }

    /** 연결 테스트 결과는 설정 화면의 AI 카드 바로 아래에 크게 보여 준다 */
    private fun aiResult(state: Int, msg: String) = main.post {
        // state: 0 확인 중, 1 성공, 2 실패
        val (bg, fg) = when (state) { 1 -> Color.parseColor("#E1F5EE") to Color.parseColor("#085041"); 2 -> Color.parseColor("#FAECE7") to Color.parseColor("#712B13"); else -> C_TINT to C_PRIMARY_DARK }
        aiResultView.text = msg; aiResultView.setTextColor(fg); aiResultView.background = rounded(bg, 12); aiResultView.visibility = View.VISIBLE
    }

    private fun testGemini() {
        if (key().isEmpty()) { aiResult(2, "❌ API 키를 먼저 붙여넣어 주세요"); return }
        if (!online()) { aiResult(2, "❌ 인터넷 연결이 없어요. Wi-Fi나 데이터를 확인해 주세요"); return }
        saveKey(); log("Gemini 연결 테스트 중… (모델 ${model()})")
        aiResult(0, "⏳ 확인 중… (모델 ${model()})")
        Thread {
            try {
                val a = Gemini.ask(key(), model(), "연결 테스트야. '연결 성공'이라고 짧게 답해 줘.", null, null)
                log("✅ Gemini 연결 성공 (${a.ms}ms): ${a.text}")
                aiResult(1, "✅ 연결 성공 · 응답 ${"%.1f".format(a.ms / 1000.0)}초\n모델 ${model()} 사용 가능")
                main.post { speak("연결 성공") }
            } catch (e: Exception) {
                log("❌ Gemini 오류: ${e.message}")
                val m = e.message ?: ""
                val why = when {
                    m.contains("Unable to resolve host") -> "인터넷 연결 문제예요"
                    m.contains("HTTP 400") && m.contains("API key", true) -> "API 키가 올바르지 않아요"
                    m.contains("HTTP 403") -> "이 키로는 사용 권한이 없어요"
                    m.contains("HTTP 404") -> "모델 이름을 찾을 수 없어요"
                    m.contains("HTTP 429") -> "사용 한도를 넘었어요. 잠시 뒤 다시 해 보세요"
                    else -> m.take(120)
                }
                aiResult(2, "❌ 연결 실패 · $why")
                try { val ms = Gemini.listModels(key()); log("이 키로 쓸 수 있는 Flash 모델: " + ms.joinToString()); if (m.contains("HTTP 404") && ms.isNotEmpty()) aiResult(2, "❌ 모델 이름을 찾을 수 없어요\n쓸 수 있는 예: " + ms.take(3).joinToString()) } catch (_: Exception) {}
            }
        }.start()
    }

    private fun online(): Boolean = try {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) { true }

    private fun askLast() {
        if (asking) { log("⏳ 앞 질문을 처리 중이라 이번 음성은 질문하지 않았어요 (▶로 들어 볼 수 있어요)"); return }
        if (!online()) { waitOnline { askLast() }; return }
        asking = true
        main.postDelayed({ asking = false }, 25000)   // 혹시 멈춰도 25초 뒤 풀림
        val w = lastWav ?: run { log("먼저 뒤쪽 버튼으로 질문을 녹음해 주세요"); return }
        if (key().isEmpty()) { log("API 키를 먼저 넣어 주세요"); return }
        if (withPhoto.isChecked && gatt != null && writeChar != null) {
            log("📷 질문용 사진 요청")
            waitingPhotoFor = w
            send(Protocol.AI_PHOTO, "AI 사진 22 31")
            main.postDelayed({ waitingPhotoFor?.let { ww -> waitingPhotoFor = null; log("사진이 6초 안에 안 와서 음성만 보냅니다"); runAsk(ww, null) } }, 6000)
        } else decideThenAsk(w)
    }

    /** STEP 14: 음성만 먼저 보내 사진이 필요한지 AI가 판단 → 필요하면 안경으로 찍어서 다시 질문 */
    private fun decideThenAsk(w: File) {
        stage("🤖 질문을 알아듣는 중…")
        log("🤖 1단계: 사진이 필요한 질문인지 판단 요청")
        Thread {
            try {
                val d = Gemini.decide(key(), model(), w)
                log("🤖 들은 질문: \"${d.question}\" · 사진 ${yn(d.needPhoto)} · 검색 ${yn(d.realtime)} · 위치 ${yn(d.needPlace)} · 명령 '${d.action}' (${d.ms}ms)")
                if (d.question.isNotBlank() && !d.question.contains("JSON")) setQuestion(d.question)
                if (d.question.isBlank() || d.question.contains("JSON") || d.question.contains("need_photo")) {
                    log("🤷 말소리를 알아듣지 못했어요 → 질문하지 않음"); main.post { stage("잘 못 들었어요. 다시 말해 주세요"); speak("잘 못 들었어요") }
                    asking = false; return@Thread
                }
                if (d.action.isNotBlank()) { main.post { doAction(d.action) }; return@Thread }
                if (!d.needPhoto && (d.realtime || d.needPlace)) { askLiveNow(d); return@Thread }
                if (!d.needPhoto && d.answer.isNotBlank()) { showAnswer(d.answer, d.ms); return@Thread }
                main.post {
                    if (gatt != null && writeChar != null) {
                        stage("📷 보고 있는 걸 찍는 중…")
                        waitingPhotoFor = w
                        send(Protocol.AI_PHOTO, "AI 사진 22 31")
                        main.postDelayed({ waitingPhotoFor?.let { ww -> waitingPhotoFor = null; log("사진이 6초 안에 안 와서 음성만 보냅니다"); runAsk(ww, null) } }, 6000)
                    } else { log("안경이 연결되지 않아 사진 없이 답합니다"); runAsk(w, null) }
                }
            } catch (e: Exception) {
                val m = e.message ?: ""
                if (Regex("HTTP (401|403|429)").containsMatchIn(m) || m.contains("API key", true)) {   // 키·한도 오류는 다시 보내지 않음
                    asking = false; log("❌ 판단 단계 오류: $m"); val why = Gemini.why(m); main.post { stage("⚠ $why"); speak(why) }; return@Thread
                }
                log("❌ 판단 단계 오류: $m → 사진 없이 바로 질문")
                runAsk(w, null)
            }
        }.start()
    }

    /** 사진을 찍어서 AI가 설명하게 한다 (앱 버튼 / 안경 앞쪽 버튼) */
    private fun photoAndDescribe(from: String, mode: Int) {
        if (gatt == null || writeChar == null) { log("안경을 먼저 연결해 주세요"); return }
        if (key().isEmpty()) { log("API 키를 먼저 넣어 주세요"); return }
        log("📷 [$from] AI용 사진 요청 → 받으면 설명")
        describeNextPhoto = true
        val id = ++photoReq
        askPhoto = null
        photoMode = mode
        setQuestion(if (mode == 1) "보이는 글 번역해 줘" else "지금 보이는 것 설명해 줘"); main.post { answerView.text = "" }
        stage("📷 찍는 중…")
        send(Protocol.AI_PHOTO, "AI 사진 22 31")
        main.postDelayed({ if (describeNextPhoto && id == photoReq) { describeNextPhoto = false; log("사진이 6초 안에 오지 않았어요") ; stage("사진을 받지 못했어요. 다시 눌러 주세요") } }, 6000)
    }

    private fun runAsk(wav: File?, jpg: File?) {
        stage("🤖 생각하는 중…")
        askPhoto = jpg?.absolutePath
        log("🤖 Gemini에 질문 보냄 (${wav?.let { "음성 ${it.name}" } ?: "음성 없음"}${if (jpg != null) " + 사진" else ""}, 모델 ${model()})")
        Thread {
            try {
                val q = if (wav == null) (if (photoMode == 1) Gemini.READ_TEXT else "지금 안경으로 보고 있는 장면이야. 무엇이 보이는지 핵심만 말해 줘. 글자가 있으면 읽어 줘.") else null
                val a = Gemini.ask(key(), model(), q, wav, jpg)
                showAnswer(a.text, a.ms)
            } catch (e: Exception) {
                asking = false
                val why = Gemini.why(e.message ?: "")
                log("❌ Gemini 오류: ${e.message}"); stage("⚠ 대답을 받지 못했어요 · $why"); main.post { speak(why) }
            }
        }.start()
    }

    private fun toggleInterp() {
        interp = !interp
        val on = interp
        (interpBtn.getChildAt(1) as TextView).text = if (on) "통역 중 · 끄기" else "통역 모드"
        val fg = if (on) Color.WHITE else C_PRIMARY_DARK
        (interpBtn.getChildAt(1) as TextView).setTextColor(fg)
        (interpBtn.getChildAt(0) as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(fg)
        interpBtn.background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.parseColor("#33000000")),
            rounded(if (on) Color.parseColor("#1D9E75") else C_TINT, 18), null)
        if (on) {
            setQuestion(""); answerView.text = ""; photo.visibility = View.GONE
            interpDone.clear(); interpNext = interpSeq; speakQueue.clear()
            if (interpMic() == 1) { startPhoneMic(); speak("통역 모드입니다. 휴대폰 마이크로 들어요") }
            else {
            stage("🌐 통역 모드 (한국어 ↔ ${targetLang()})\n👉 안경 뒤쪽 버튼을 한 번 눌러야 듣기 시작해요")
            speak("통역 모드입니다. 안경 뒤쪽 버튼을 한 번 누르고 말하세요")
            }
            main.postDelayed({ if (interp && interpMic() == 0 && audioCount == 0) { stage("👉 안경 뒤쪽 버튼을 한 번 눌러 주세요 (아직 듣고 있지 않아요)"); speak("안경 뒤쪽 버튼을 한 번 눌러 주세요") } }, 12000)
        } else {
            phoneMic?.stop(); phoneMic = null; speakQueue.clear()
            if (audioCount > 0) finishAudio()
            if (gatt != null && writeChar != null) stopGlassesMic()
            stage("안경 뒤쪽 버튼을 누르고 말해 보세요")
        }
        log(if (on) "🌐 통역 모드 켬 (${targetLang()})" else "🌐 통역 모드 끔")
    }

    /** 통역 (v0.19): 조각을 최대 3개까지 동시에 보내고, 말한 순서대로 보여 주고 읽는다 */
    private fun translateVoice(wav: File) {
        if (!interp) return
        if (!online()) { stage("📵 인터넷 연결이 없어요"); return }
        val target = targetLang()
        val id = interpSeq++
        stage("🌐 번역 중… (${interpSeq - interpNext}개 처리 중)")
        interpPool.execute {
            val r = try {
                val m = interpModel ?: Gemini.FLASH_MODEL
                try { Gemini.interpret(key(), m, wav, target) }
                catch (e: RuntimeException) {
                    if (m != model() && e.message?.contains("HTTP 404") == true) { interpModel = model(); log("🌐 통역 모델 ${m}을 쓸 수 없어 ${model()}로 바꿔요"); Gemini.interpret(key(), model(), wav, target) } else throw e
                }
            } catch (e: Exception) { log("❌ 통역 오류: ${e.message}"); stage("⚠ 번역을 받지 못했어요 · " + Gemini.why(e.message ?: "")); null }
            main.post { interpDone[id] = r; flushInterp(target) }
        }
    }

    private fun flushInterp(target: String) {
        while (interpDone.containsKey(interpNext)) {
            val r = interpDone.remove(interpNext); interpNext++
            if (r == null) continue
            log("🌐 통역 (${r.ms}ms) [${if (r.toKorean) "→한국어" else "한국어→$target"}] ${r.heard} ⇒ ${r.translation}")
            // 빈 음성에 지시문이 그대로 돌아오는 경우 막기
            if (r.translation.isBlank() || r.heard.isBlank() || r.heard.contains("JSON") || r.heard.contains("통역해")) { if (interp) stage("🌐 통역 중 · 듣고 있어요"); continue }
            addHistory("🌐 " + r.heard, r.translation, null)
            qView.text = r.heard; qView.visibility = View.VISIBLE
            answerView.text = r.translation; answerView.textSize = 24f
            speakQueue.addLast(r.translation to (if (r.toKorean) Locale.KOREAN else localeOf(target)))
        }
        if (!speakingNow) onSpeechDone()
    }

    /** 말하기가 끝나면 통역 대기열의 다음 문장을 읽는다 */
    private fun onSpeechDone() {
        speakingNow = false
        val n = speakQueue.removeFirstOrNull() ?: return
        speak(n.first, n.second)
    }

    private fun interpMic() = prefs.getInt("interp_mic", 0)

    private fun startPhoneMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3); return }
        val dir = File(getExternalFilesDir(null), "voice").apply { mkdirs() }
        phoneMic?.stop()
        phoneMic = PhoneMic(dir, endMs(), { f, sec -> lastWav = f; log("📱 조각 ${"%.1f".format(sec)}초"); main.post { translateVoice(f) } }, { log(it) }).also { it.start() }
        stage("🌐 통역 중 · 휴대폰 마이크로 듣고 있어요 (한국어 ↔ ${targetLang()})")
    }

    // ---------------- v0.19: 음성 명령·실시간 질문·카메라 보기·전화 ----------------
    private fun yn(b: Boolean) = if (b) "예" else "아니오"

    /** 인터넷이 잠깐 끊겼을 때 최대 8초 기다렸다가 다시 보낸다 */
    private fun waitOnline(then: () -> Unit) {
        stage("📶 인터넷을 기다리는 중… (최대 8초)"); log("📵 인터넷 연결이 없어 최대 8초 기다려요")
        Thread {
            val t0 = System.currentTimeMillis()
            while (!online() && System.currentTimeMillis() - t0 < 8000) Thread.sleep(500)
            main.post {
                if (online()) { log("📶 인터넷이 돌아와서 이어서 보내요"); then() }
                else { stage("📵 인터넷 연결이 없어요"); speak("인터넷 연결이 없어요") }
            }
        }.start()
    }

    /** "사진 찍어 / 동영상 찍어 / 그만 찍어" */
    private fun doAction(a: String) {
        if (gatt == null || writeChar == null) { showAnswer("안경이 연결돼 있지 않아요", 0); return }
        when (a) {
            "photo" -> { send(Protocol.cmd(0x22, 0x01), "사진 찍기 22 01"); showAnswer("사진을 찍었어요. 안경에 저장돼요", 0) }
            // 동영상 명령은 카메라이어폰에서 확인한 34 01 / 34 00을 안경에 시험 [미확인]
            "video" -> { send(Protocol.cmd(0x34, 0x01), "동영상 시작 34 01 [미확인]"); showAnswer("동영상 촬영을 시작해요. 멈추려면 그만 찍어라고 말하세요", 0) }
            "video_stop" -> { send(Protocol.cmd(0x34, 0x00), "동영상 멈춤 34 00 [미확인]"); showAnswer("동영상 촬영을 멈췄어요", 0) }
            else -> { asking = false; log("모르는 명령: $a") }
        }
    }

    /** 날씨·뉴스 같은 실시간 질문, "여기가 어디야" 같은 위치 질문: 구글 검색으로 답 */
    private fun askLiveNow(d: Gemini.Decision) {
        stage("🔎 찾아보는 중…")
        val place = if (prefs.getBoolean("place", true)) Place.name(this) else null
        log("🔎 구글 검색으로 답하기 · 위치 ${place ?: "모름"}")
        if (d.needPlace && place == null) {
            showAnswer("지금 위치를 알 수 없어요. 설정에서 위치 쓰기를 켜고 위치 권한을 허용해 주세요", d.ms); return
        }
        try {
            val a = try { Gemini.askLive(key(), model(), d.question, place) }
                    catch (e: Exception) { if (d.needPlace && !d.realtime && place != null) Gemini.Answer("지금 $place 근처에 있어요.", 0) else throw e }
            if (Gemini.lastSearch.isNotBlank()) log("🔎 검색한 말: ${Gemini.lastSearch}")
            showAnswer(a.text, d.ms + a.ms)
        } catch (e: Exception) {
            asking = false
            val why = Gemini.why(e.message ?: ""); log("❌ 검색 답변 오류: ${e.message}")
            main.post { stage("⚠ 대답을 받지 못했어요 · $why"); speak(why) }
        }
    }

    /** 카메라 보기: 3초마다 안경으로 작은 사진을 받아 보여 준다 (방향 맞추기용, 1분 뒤 자동으로 꺼짐) */
    private fun togglePreview() {
        if (!preview && (gatt == null || writeChar == null)) { toast("안경을 먼저 연결해 주세요"); return }
        preview = !preview
        (previewBtn.getChildAt(1) as TextView).text = if (preview) "카메라 끄기" else "카메라 보기"
        if (preview) { log("📷 카메라 보기 켬 (3초마다)"); previewStart = System.currentTimeMillis(); main.post(previewTick) }
        else { log("📷 카메라 보기 끔"); main.removeCallbacks(previewTick) }
    }
    private val previewTick: Runnable = object : Runnable {
        override fun run() {
            if (!preview) return
            if (System.currentTimeMillis() - previewStart > 60000 || gatt == null) { togglePreview(); return }
            if (!asking && waitingPhotoFor == null && !describeNextPhoto) { previewShot = true; send(Protocol.AI_PHOTO, "미리보기 22 31") }
            main.postDelayed(this, 3000)
        }
    }

    /** 전화가 오면 건 사람 이름 읽어 주기 */
    private var callRx: android.content.BroadcastReceiver? = null
    private var lastRing = 0L
    private fun registerCallWatch() {
        callRx = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: Intent) {
                if (!prefs.getBoolean("caller", false)) return
                if (i.getStringExtra(android.telephony.TelephonyManager.EXTRA_STATE) != android.telephony.TelephonyManager.EXTRA_STATE_RINGING) return
                @Suppress("DEPRECATION") val num = i.getStringExtra(android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER) ?: return
                if (System.currentTimeMillis() - lastRing < 5000) return
                lastRing = System.currentTimeMillis()
                val name = try {
                    if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) null
                    else contentResolver.query(android.net.Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, android.net.Uri.encode(num)),
                        arrayOf(android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                } catch (_: Exception) { null }
                log("📞 전화 옴 (${if (name != null) "연락처에 있음" else "저장 안 된 번호"})")
                main.postDelayed({ speak(if (name != null) "$name 님 전화예요" else "저장 안 된 번호로 전화가 왔어요") }, 700)
            }
        }
        val f = android.content.IntentFilter(android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(callRx, f, android.content.Context.RECEIVER_EXPORTED) else registerReceiver(callRx, f)
    }

    private fun showAnswer(text: String, ms: Long) {
        main.post { answerView.textSize = 17f }
        asking = false
        log("🤖 답변 (${ms}ms): $text")
        addHistory(lastQuestion, text, askPhoto)
        main.post { answerView.text = text; speak(text) }
    }

    /** 답변 음량: 미디어 음량을 설정값(기본 최대)으로 올린다 */
    private fun applyVolume() {
        try {
            val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
            val mx = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            val v = (mx * volBar.progress / 100.0).toInt().coerceIn(1, mx)
            if (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) != v) {
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, v, 0)
                log("🔊 미디어 음량 $v/$mx")
            }
        } catch (e: Exception) { log("음량 설정 실패: ${e.message}") }
    }

    /** 답변 읽기. '소리 키우기'가 켜져 있으면 음성을 파일로 만든 뒤 LoudnessEnhancer로 키워서 재생한다 */
    private fun speak(text: String, locale: Locale = Locale.KOREAN) {
        if (!ttsReady) { log("TTS 준비 안 됨"); return }
        speakingNow = true
        applyVolume()
        val t = tts ?: return
        val lr = t.setLanguage(locale)
        if (lr != null && lr < 0) { log("이 언어 목소리가 폰에 없어요 ($locale) → 한국어 목소리로 읽어요"); t.setLanguage(Locale.KOREAN) }
        t.setSpeechRate((0.8f + (if (::rateBar.isInitialized) rateBar.progress else 3) * 0.1f))
        val gain = if (::boostBar.isInitialized) boostBar.progress else 0
        try { boostPlayer?.release() } catch (_: Exception) {}; boostPlayer = null
        if (gain <= 0) {
            val params = Bundle().apply {
                putFloat(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                putInt(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_MUSIC)
            }
            t.speak(Gemini.forSpeech(text), android.speech.tts.TextToSpeech.QUEUE_FLUSH, params, "answer")
            return
        }
        t.stop()
        val f = File(cacheDir, "tts_${System.currentTimeMillis()}.wav")
        pendingTts = f
        t.synthesizeToFile(Gemini.forSpeech(text), Bundle(), f, "synth")
    }

    private var pendingTts: File? = null
    private fun playBoosted(f: File) {
        if (f != pendingTts) return
        try {
            val gain = boostBar.progress
            val mp = android.media.MediaPlayer()
            mp.setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
            mp.setDataSource(f.absolutePath); mp.prepare()
            try { enhancer?.release() } catch (_: Exception) {}
            enhancer = android.media.audiofx.LoudnessEnhancer(mp.audioSessionId).apply { setTargetGain(gain * 100); enabled = true }
            mp.setOnCompletionListener { stage(if (interp) "🌐 통역 중 · 듣고 있어요" else "안경 뒤쪽 버튼을 누르고 말해 보세요"); it.release(); f.delete(); onSpeechDone() }
            stage("🔊 말하는 중")
            mp.start(); boostPlayer = mp
        } catch (e: Exception) { log("소리 키우기 재생 실패: ${e.message}"); onSpeechDone() }
    }

    private fun playLast() {
        val f = lastWav ?: run { log("아직 저장된 음성이 없어요. 뒤쪽 버튼을 누르고 말한 뒤 다시 뒤쪽 버튼을 눌러 주세요."); return }
        try {
            applyVolume()
            player?.release()
            player = android.media.MediaPlayer().apply {
                setDataSource(f.absolutePath); prepare(); start()
                setOnCompletionListener { log("▶ 재생 끝") }
            }
            log("▶ 재생: ${f.name}")
        } catch (e: Exception) { log("재생 실패: ${e.message}") }
    }

    private fun shareWav() {
        val f = lastWav ?: run { log("아직 저장된 음성이 없어요"); return }
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "audio/wav"; putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "음성 공유"))
        } catch (e: Exception) { log("공유 실패: ${e.message}") }
    }

    private fun onPhoto(v: ByteArray) {
        val len = ((v[2].toInt() and 0xFF) shl 8) or (v[3].toInt() and 0xFF)
        if (4 + len > v.size || len < 2) { log("← 사진 조각 형식 이상 ${Protocol.hex(v, 16)}"); return }
        val body = v.copyOfRange(4, 4 + len)
        when (body[0].toInt() and 0xFF) {
            0x97 -> {
                photoSize = ((body[1].toInt() and 0xFF) shl 24) or ((body[2].toInt() and 0xFF) shl 16) or
                        ((body[3].toInt() and 0xFF) shl 8) or (body[4].toInt() and 0xFF)
                photoBuf = ByteArrayOutputStream(); photoChunks = 0
                log("📷 사진 전송 시작: ${photoSize}바이트")
            }
            0x98 -> { photoBuf.write(body, 5, body.size - 6); photoChunks++ }
            0x99 -> {
                val all = photoBuf.toByteArray()
                val jpg = if (photoSize in 1..all.size) all.copyOf(photoSize) else all
                log("📷 사진 전송 끝: 조각 ${photoChunks}개, ${jpg.size}바이트, 시작표시 ${Protocol.hex(jpg.copyOf(minOf(3, jpg.size)))}")
                val isPreview = previewShot && waitingPhotoFor == null && !describeNextPhoto
                previewShot = false
                if (isPreview) {   // 카메라 보기: 저장하지 않고 화면에만
                    BitmapFactory.decodeByteArray(jpg, 0, jpg.size)?.let { b -> main.post { photo.setImageBitmap(b); photo.visibility = View.VISIBLE } }
                    return
                }
                try {
                    val f = File(getExternalFilesDir(null), "photo_${System.currentTimeMillis()}.jpg"); f.writeBytes(jpg)
                    log("📷 저장: ${f.name}")
                    lastPhoto = f; lastPhotoAt = System.currentTimeMillis()
                    main.post {
                        val w = waitingPhotoFor
                        if (w != null) { waitingPhotoFor = null; runAsk(w, f) }
                        else if (describeNextPhoto) { describeNextPhoto = false; runAsk(null, f) }
                    }
                } catch (_: Exception) {}
                val bmp = BitmapFactory.decodeByteArray(jpg, 0, jpg.size)
                main.post {
                    if (bmp != null) { photo.setImageBitmap(bmp); photo.visibility = android.view.View.VISIBLE; log("📷 사진 표시 (${bmp.width}×${bmp.height})") }
                    else log("📷 사진을 열 수 없어요")
                }
            }
            else -> log("← 사진 채널 새 명령 ${Protocol.hex(body, 16)}")
        }
    }
}
