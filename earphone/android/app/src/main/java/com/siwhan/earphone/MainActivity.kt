package com.siwhan.earphone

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
 * 이어폰 진단기 v0.1
 *  - 이어폰 검색·연결, MTU 517, 서비스/특성 목록(핸들 포함) 표시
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
    private var frontPending = false               // 버튼 1번 사진 저장이 끝나면 AI 사진 요청
    private val shots = ShotTracker()                  // 앱이 22 31로 찍은 것과 사용자가 버튼으로 찍은 것 구분
    private val photoAsm = PhotoAssembler()
    private val sco by lazy { ScoRecorder(this) }
    private var modelName = ""                          // 64 응답 (예: T2 / Y302)
    private val tapCall = TapCall()                     // 3탭(이전 곡) = AI 부르기 (v0.7)
    private var tapSession: android.media.session.MediaSession? = null
    private val preview = PreviewLoop()                 // 미리보기 모드 (v0.7)
    private var previewBusy = false
    private var previewCount = 0
    private var previewReq = 0
    @Volatile private var aa15Count = 0
    private var previewTitle = "📷 미리보기"
    private var previewJpg: ByteArray? = null
    private var previewDlg: android.app.Dialog? = null
    private var previewImg: ImageView? = null
    private var previewInfo: TextView? = null
    private val previewTick = object : Runnable { override fun run() { previewStep() } }
    private var directTry = false                       // 저장 주소로 바로 연결 시도 중
    private var interp = false                       // 실시간 통역 모드
    /** 통역 방식 (v0.7.9, 사용자 결정): "Hi Luma"(이어폰 마이크) = 끌 때까지 계속 통역, 3탭(통화 마이크) = 한 문장만 */
    private fun interpCont() = interp
    private fun interpIdle() = "🌐 통역 모드 · \"Hi Luma\" 하면 끌 때까지 계속 통역해요"
    private var photoMode = 0                        // 0 장면 설명, 1 글자 번역
    private lateinit var interpBtn: LinearLayout
    private lateinit var boostBar: SeekBar
    private lateinit var rateBar: SeekBar
    private var boostPlayer: android.media.MediaPlayer? = null
    private var enhancer: android.media.audiofx.LoudnessEnhancer? = null
    private val interpQueue = java.util.concurrent.Executors.newFixedThreadPool(3)   // v0.8.4: 최대 3구간 동시 통역
    private val interpOrder = InOrder<Pair<Gemini.Interp, String>>()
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
    private val prefs by lazy { getSharedPreferences("earphone", MODE_PRIVATE) }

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
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildUi()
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
                else stage(if (interp) interpIdle() else "\"Hi Luma\" 하고 말해 보세요")
            }
            @Deprecated("old") override fun onError(id: String?) { stage("\"Hi Luma\" 하고 말해 보세요") }
        })
        log("카메라이어폰 AI 비서앱 v1.4 시작 · Android ${Build.VERSION.RELEASE}")
        // 홈 '현재 위치' 칸: 위치 권한이 이미 있으면 조용히 도시 이름을 찾아 둠 (권한을 새로 묻지는 않음)
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) Thread { currentPlace() }.start()
        // v1.1: 보관함 화면이 블루투스 명령을 보내고 응답을 받을 수 있게
        EarBridge.sender = { b, l -> if (gatt == null || writeChar == null) false else { send(b, l); true } }
        EarBridge.isLinked = { gatt != null && writeChar != null }
        EarBridge.logger = { log(it) }
        log("GlassX 앱이 켜져 있으면 '강제 중지'해 주세요.")
        // 앱을 켜면 자동으로 이어폰 연결
        if (hasPerms()) main.postDelayed({ startScan() }, 400) else requestPermissions(needed(), 1)
        startTapSession()
    }

    override fun onResume() { super.onResume(); if (tapSession != null) playSilence() }

    // ---------------- 화면 (v0.14: 홈 / 대화 기록 / 보관함 / 설정 + 개발자 화면) ----------------
    // v1.4 디자인: 제품 사진에서 뽑은 색 — 얼음빛 하늘 배경 · 무광 그래파이트 · 렌즈 파랑 · 은색 링 선
    private val C_PRIMARY = Color.parseColor("#2F6BFF")       // 렌즈 파랑 (강조·선택)
    private val C_PRIMARY_DARK = Color.parseColor("#12151C")  // 그래파이트 (주요 단추·제목)
    private val C_TINT = Color.parseColor("#E8EFFF")          // 연한 파랑 (아이콘 바탕·보조 단추)
    private val C_BG = Color.parseColor("#F3F7FB")            // 얼음빛 배경
    private val C_BG_TOP = Color.parseColor("#E6EFF8")        // 배경 위쪽 (사진 배경색)
    private val C_LINE = Color.parseColor("#DCE4EE")          // 은색 링 느낌의 테두리
    private val C_TEXT = Color.parseColor("#12151C")
    private val C_SUB = Color.parseColor("#5B6472")
    private val C_TILE = Color.parseColor("#F1F5FA")          // 숫자 칸 바탕
    private val C_OK = Color.parseColor("#1F9D6B")
    private val C_WARN = Color.parseColor("#D9483B")

    private lateinit var pages: List<View>
    private lateinit var navItems: List<Pair<ImageView, TextView>>
    private lateinit var homeTitle: TextView
    private lateinit var homeSub: TextView
    private lateinit var homeDot: View
    private lateinit var heroChip: TextView
    private lateinit var statBattery: TextView
    private lateinit var statVolume: TextView
    private lateinit var statPlace: TextView
    private var volumeLevel: Int? = null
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
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = rounded(Color.WHITE, 22, C_LINE); setPadding(dp(18), dp(16), dp(18), dp(16))
    }
    private fun lp(top: Int = 12) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
    private fun sectionTitle(t: String) = text(t, 13f, C_SUB, true).apply { setPadding(dp(4), dp(18), 0, dp(6)) }

    /** 큰 버튼 (v1.4): 왼쪽 위 아이콘 칸 + 왼쪽 아래 이름. 주요 = 그래파이트, 보조 = 흰 바탕 + 은색 테두리 */
    private fun bigAction(res: Int, label: String, primary: Boolean, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.START or Gravity.BOTTOM; minimumHeight = dp(96)
        setPadding(dp(16), dp(14), dp(14), dp(14)); contentDescription = label
        val fg = if (primary) Color.WHITE else C_TEXT
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.parseColor(if (primary) "#33FFFFFF" else "#1A2F6BFF")),
            rounded(if (primary) C_PRIMARY_DARK else Color.WHITE, 22, if (primary) null else C_LINE), null)
        elevation = if (primary) dp(2).toFloat() else 0f
        addView(FrameLayout(this@MainActivity).apply {
            background = rounded(if (primary) C_PRIMARY else C_TINT, 11)
            addView(icon(res, if (primary) Color.WHITE else C_PRIMARY, 20).apply { layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER) })
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        addView(View(this@MainActivity), LinearLayout.LayoutParams(1, 0, 1f))
        addView(text(label, 15.5f, fg, true).apply { setPadding(0, dp(10), 0, 0); maxLines = 2 })
        isClickable = true; setOnClickListener { onClick() }
    }

    /** 홈 숫자 칸 (배터리·음량·위치) */
    private fun statTile(label: String): Pair<LinearLayout, TextView> {
        val v = text("—", 18f, C_TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(C_TILE, 14); setPadding(dp(12), dp(10), dp(10), dp(10))
            addView(v); addView(text(label, 12f, C_SUB))
        }
        return box to v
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
        window.statusBarColor = C_BG_TOP
        window.navigationBarColor = Color.WHITE
        if (Build.VERSION.SDK_INT >= 26) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(C_BG_TOP, C_BG, C_BG))
        }

        // 상단 바
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(14), dp(12), dp(6)) }
        top.addView(text("카메라이어폰 AI", 23f, C_PRIMARY_DARK, true).apply { letterSpacing = -0.02f }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(FrameLayout(this).apply {
            addView(icon(R.drawable.ic_help, C_TEXT, 22).apply { layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER) })
            isClickable = true; contentDescription = "기능 설명서"
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(C_TINT), rounded(Color.WHITE, 14, C_LINE), null)
            setOnClickListener { startActivity(Intent(this@MainActivity, ManualActivity::class.java)) }
        }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(6) })
        root.addView(top)

        val frame = FrameLayout(this)
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ===== 홈 =====
        val (homeScroll, home) = page()
        // v1.4 홈 첫 카드: 연결 상태 + 제품 사진 + 배터리·음량·위치
        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16)); elevation = dp(3).toFloat()
            background = android.graphics.drawable.LayerDrawable(arrayOf(
                android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(Color.WHITE, Color.parseColor("#EDF3FA"))).apply { cornerRadius = dp(26).toFloat() },
                android.graphics.drawable.GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setStroke(dp(1), C_LINE); setColor(Color.TRANSPARENT) }))
            isClickable = true; contentDescription = "이어폰 연결 상태"; setOnClickListener { if (!connectedNow) startScan() else showPage(3) }
        }
        val heroTop = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        homeDot = View(this).apply { background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(C_SUB) } }
        heroTop.addView(homeDot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) })
        val sc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        homeTitle = text("이어폰 연결 중…", 16f, C_TEXT, true); homeSub = text("잠시만 기다려 주세요", 13f, C_SUB)
        sc.addView(homeTitle); sc.addView(homeSub)
        heroTop.addView(sc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heroChip = text("Hi Luma 대기", 12.5f, C_PRIMARY, true).apply { background = rounded(C_TINT, 20); setPadding(dp(11), dp(6), dp(11), dp(6)) }
        heroTop.addView(heroChip)
        statusCard.addView(heroTop)
        statusCard.addView(ImageView(this).apply {
            setImageResource(R.drawable.earphone_hero); adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "카메라 이어폰"
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)).apply { topMargin = dp(8); bottomMargin = dp(8) })
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val (b1, v1) = statTile("배터리"); val (b2, v2) = statTile("음량"); val (b3, v3) = statTile("현재 위치")
        statBattery = v1; statVolume = v2; statPlace = v3
        stats.addView(b1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        stats.addView(b2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
        stats.addView(b3, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginStart = dp(4) })
        statusCard.addView(stats)
        home.addView(statusCard, lp(4))

        // 대화 카드
        val talk = card()
        stageView = text("\"Hi Luma\" 하고 말해 보세요", 13.5f, C_PRIMARY, true)
        talk.addView(stageView)
        qView = text("", 17f, C_TEXT, true).apply { setPadding(0, dp(8), 0, 0); visibility = View.GONE }
        talk.addView(qView)
        photo = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE
            clipToOutline = true; background = rounded(C_TILE, 16) }
        talk.addView(photo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)).apply { topMargin = dp(10) })
        answerView = text("", 17f, C_TEXT).apply { setPadding(0, dp(10), 0, 0); setLineSpacing(0f, 1.3f) }
        talk.addView(answerView)
        val replay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.parseColor("#262F6BFF")), rounded(C_TINT, 20), null)
            setPadding(dp(14), dp(9), dp(16), dp(9)); isClickable = true; contentDescription = "다시 듣기"
            addView(icon(R.drawable.ic_volume, C_PRIMARY, 18))
            addView(text("다시 듣기", 14f, C_PRIMARY, true).apply { setPadding(dp(6), 0, 0, 0) })
            setOnClickListener { if (answerView.text.isNotBlank()) speak(answerView.text.toString()) }
        }
        talk.addView(replay, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        home.addView(talk, lp(14))

        fun twoUp(a: View, b: View) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(a, LinearLayout.LayoutParams(0, dp(104), 1f).apply { marginEnd = dp(5) })
            addView(b, LinearLayout.LayoutParams(0, dp(104), 1f).apply { marginStart = dp(5) })
        }
        interpBtn = bigAction(R.drawable.ic_chat, "통역 모드", false) { toggleInterp() }
        home.addView(twoUp(bigAction(R.drawable.ic_camera, "보이는 것 설명", true) { photoAndDescribe("앱 버튼", 0) },
            bigAction(R.drawable.ic_translate, "보이는 글 번역", true) { photoAndDescribe("앱 버튼", 1) }), lp(14))
        home.addView(twoUp(interpBtn, bigAction(R.drawable.ic_replay, "다시 질문", false) { askLast() }), lp(10))
        home.addView(twoUp(bigAction(R.drawable.ic_camera, "카메라 켜기", false) { openPreview(false) },
            bigAction(R.drawable.ic_target, "카메라 위치 조정", false) { openPreview(true) }), lp(10))
        val tips = card()
        tips.addView(text("이렇게 써요", 14f, C_SUB, true))
        tips.addView(text("• \"Hi Luma\" → 말하기 → 잠깐 멈추면 AI가 대답\n• \"내 앞에 뭐가 있어?\"처럼 물으면 알아서 사진을 찍어요\n• 버튼 1번(사진) → 설정한 동작 (장면 설명 / 글자 번역)\n• 터치 영역 3번 톡톡(이전 곡) → 통화 마이크로 질문\n• [카메라 위치 조정]으로 촬영 방향 확인\n• [카메라 켜기]로 방향을 맞춘 뒤 번역·설명\n• 전화: 오른쪽 버튼 짧게 = 받기·끊기, 2초 = 거절", 15f, C_TEXT).apply { setPadding(0, dp(6), 0, 0); setLineSpacing(0f, 1.35f) })
        home.addView(tips, lp(14))

        // ===== 대화 기록 =====
        val (histScroll, hist) = page()
        hist.addView(text("대화 기록", 20f, C_PRIMARY_DARK, true).apply { setPadding(dp(4), dp(4), 0, 0) })
        hist.addView(text("항목을 누르면 답변을 다시 들려줘요", 14f, C_SUB).apply { setPadding(dp(4), dp(2), 0, 0) })
        historyList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hist.addView(historyList, lp(8))

        // ===== 보관함 =====
        val (vaultScroll, vault) = page()
        vault.addView(text("보관함", 20f, C_PRIMARY_DARK, true).apply { setPadding(dp(4), dp(4), 0, 0) })
        val ec = card()
        ec.addView(text("이어폰 보관함", 17f, C_TEXT, true))
        ec.addView(text("이어폰으로 찍은 사진·동영상을 이어폰 와이파이로 받아 이 앱에 보관해요. 크게 보기·재생, 지우기, 서버 올리기. 검색용 사진은 들어오지 않아요.", 15f, C_SUB).apply { setPadding(0, dp(6), 0, dp(14)); setLineSpacing(0f, 1.3f) })
        ec.addView(bigAction(R.drawable.ic_camera, "이어폰 보관함 열기", true) { startActivity(Intent(this, VaultActivity::class.java)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)))
        vault.addView(ec, lp(12))
        val vc = card()
        vc.addView(text("서버 올리기 (고른 것만)", 17f, C_TEXT, true))
        vc.addView(text("이 앱이 받은 사진·녹음, 폰 갤러리의 사진·동영상을 골라 메인서버(woowatato-main › earphone)에 올려요. 자동으로 올라가는 건 없어요.", 15f, C_SUB).apply { setPadding(0, dp(6), 0, dp(14)); setLineSpacing(0f, 1.3f) })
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
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.parseColor("#262F6BFF")), rounded(C_TINT, 14), null)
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
        volCard.addView(text("그래도 작으면 이어폰 터치 영역을 앞으로 밀기 (볼륨+), 폰 블루투스 설정의 '미디어 볼륨 동기화' 켜기", 13f, C_SUB).apply { setPadding(0, dp(8), 0, 0) })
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
                thumbTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(C_PRIMARY, Color.parseColor("#C3CBD6")))
                trackTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Color.parseColor("#A9C1FF"), Color.parseColor("#E3E8EF")))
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
        fun choice(card: LinearLayout, title: String, sub: String?, opts: List<String>, key: String, def: Int, perRow: Int = 3, onPick: ((Int) -> Unit)? = null) {
            card.addView(text(title, 16f).apply { setPadding(0, dp(12), 0, 0) })
            if (sub != null) card.addView(text(sub, 13f, C_SUB))
            val pills = ArrayList<TextView>()
            fun paint() { val sel = prefs.getInt(key, def); pills.forEachIndexed { i, t ->
                t.setTextColor(if (i == sel) Color.WHITE else C_TEXT); t.background = rounded(if (i == sel) C_PRIMARY_DARK else C_TILE, 12, if (i == sel) null else C_LINE) } }
            opts.chunked(perRow).forEachIndexed { r, chunk ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
                chunk.forEachIndexed { c, o ->
                    val idx = r * perRow + c
                    val t = TextView(this).apply { text = o; textSize = 15f; gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD); maxLines = 1
                        isClickable = true; setOnClickListener { prefs.edit().putInt(key, idx).apply(); paint(); onPick?.invoke(idx) } }
                    pills += t
                    row.addView(t, LinearLayout.LayoutParams(0, dp(44), 1f).apply { if (c < perRow - 1) marginEnd = dp(6) })
                }
                repeat(perRow - chunk.size) { row.addView(View(this), LinearLayout.LayoutParams(0, dp(44), 1f)) }
                card.addView(row)
            }
            paint()
        }
        choice(optCard, "버튼 1번(사진) 동작", "버튼 1번으로 사진을 찍은 뒤", listOf("장면 설명", "글자 번역", "사진 저장만"), "front_mode", if (prefs.getBoolean("front", true)) 0 else 2)
        choice(optCard, "말 끝 기다림", "짧을수록 빨리 대답해요", listOf("0.6초", "0.9초", "1.2초"), "end_ms", 1)
        sw("3탭으로 AI 부르기", "터치 영역을 3번 톡톡(이전 곡) → 통화 마이크로 듣고 대답. 다른 앱에서 음악이 나오면 그 앱으로 가요", "tap3_ai", true).also { it.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean("tap3_ai", on).apply()
            if (on) { startTapSession(); if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2) }
            else stopTapSession()
        } }
        optCard.addView(View(this), LinearLayout.LayoutParams(1, dp(10)))
        set.addView(optCard)

        set.addView(sectionTitle("사진·동영상 찍기"))
        val camCard = card()
        camCard.addView(text("\"Hi Luma, 사진 찍어\" · \"동영상 찍어\" · \"그만 찍어\"", 14f, C_SUB).apply { setPadding(0, dp(4), 0, 0) })
        choice(camCard, "동영상 촬영 시간", "\"1분 동영상 찍어\"처럼 말하면 그 시간으로 찍어요", CameraCmd.NAMES, "video_len", 1, perRow = 4)
        camCard.addView(text("이어폰 와이파이 비밀번호", 16f).apply { setPadding(0, dp(14), 0, 0) })
        val passState = text("", 13f, C_SUB)
        fun showPass() { passState.text = if ((prefs.getString(VaultActivity.PREF_PASS, "") ?: "").isEmpty()) "아직 없음 · 보관함 › 가져오기에 필요해요" else "저장됨 (이 휴대폰 안에만)" }
        showPass(); camCard.addView(passState)
        camCard.addView(pill("비밀번호 넣기·바꾸기", false, 15f) { askEarPass { showPass() } }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
        camCard.addView(View(this), LinearLayout.LayoutParams(1, dp(8)))
        set.addView(camCard)

        set.addView(sectionTitle("통역 언어"))
        val langCard = card()
        choice(langCard, "상대방 언어", "한국어 ↔ 이 언어로 통역해요", LANGS, "lang", 1)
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
        // v0.9.2: 통역·검색에 쓸 모델을 따로 고름 (통역 기본 Flash, 검색 기본 Lite)
        choice(aiCard, "통역 모델", "Flash: 중국어를 정확히 알아들음 · Lite: 빠르고 싸지만 받아쓰기가 자주 틀림", listOf("Flash", "Lite"), "interp_model", 0, perRow = 2)
        choice(aiCard, "실시간 검색 모델", "Lite: 1.5~3초로 빠름 · Flash: 7~8초지만 답이 일정함", listOf("Lite", "Flash"), "search_model", 0, perRow = 2)
        aiCard.addView(View(this), LinearLayout.LayoutParams(1, dp(8)))
        set.addView(aiCard)

        set.addView(sectionTitle("더 보기"))
        val more = card().apply { setPadding(dp(8), dp(4), dp(8), dp(4)) }
        val gRow = listRow(R.drawable.ic_earphone, "이어폰 연결", "확인 중…") {
            if (connectingNow) return@listRow
            connectingNow = true; updateHome()
            if (connectedNow) { disconnect(); connectingNow = true; updateHome(); main.postDelayed({ startScan() }, 600) } else startScan()
        }
        glassRowIcon = gRow.getChildAt(0) as LinearLayout
        glassRowImg = glassRowIcon.getChildAt(0) as ImageView
        val gCol = gRow.getChildAt(1) as LinearLayout
        glassRowTitle = gCol.getChildAt(0) as TextView; glassRowSub = gCol.getChildAt(1) as TextView
        more.addView(gRow)
        more.addView(listRow(R.drawable.ic_help, "기능 설명서", "이어폰 그림과 사용법") { startActivity(Intent(this, ManualActivity::class.java)) })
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
        frontView = text("버튼 1번(사진) —", 14f, C_PRIMARY_DARK, true).apply { gravity = Gravity.CENTER; background = rounded(C_TINT, 10); setPadding(0, dp(10), 0, dp(10)) }
        button = text("Hi Luma —", 14f, C_PRIMARY_DARK, true).apply { gravity = Gravity.CENTER; background = rounded(C_TINT, 10); setPadding(0, dp(10), 0, dp(10)) }
        ind.addView(frontView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        ind.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
        dev.addView(ind)
        fun tools(vararg items: Pair<String, () -> Unit>) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0)
            items.forEach { (t, a) -> addView(pill(t, false, 13f) { a() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(4) }) }
        }
        dev.addView(tools("연결" to { startScan() }, "해제" to { disconnect() }, "배터리" to { sendBattery() }, "초기화" to { sendInit() }))
        dev.addView(tools("▶ 녹음" to { playLast() }, "녹음 공유" to { shareWav() }, "로그 복사" to { copyLog() }, "로그 공유" to { shareLog() }))
        dev.addView(tools("🔎 검색앱 비교 (답 내용·처리 속도)" to { openSearchCompare() }))
        dev.addView(tools("1단계 진단 화면 (신호 원본·주변 찾기)" to { disconnect(); startActivity(Intent(this, DiagActivity::class.java)) }))
        logView = TextView(this).apply { textSize = 11.5f; typeface = Typeface.MONOSPACE; setTextColor(C_TEXT); setTextIsSelectable(true) }
        scroll = ScrollView(this).apply { background = rounded(Color.WHITE, 12, C_LINE); setPadding(dp(8), dp(8), dp(8), dp(8)); addView(logView) }
        dev.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(8) })

        pages = listOf(homeScroll, histScroll, vaultScroll, setScroll, dev)
        pages.forEach { frame.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }

        // 아래 탭
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(8)); elevation = dp(10).toFloat()
            background = android.graphics.drawable.LayerDrawable(arrayOf(android.graphics.drawable.ColorDrawable(C_LINE), android.graphics.drawable.ColorDrawable(Color.WHITE))).apply { setLayerInset(1, 0, dp(1), 0, 0) }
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
            rounded(if (primary) C_PRIMARY_DARK else C_TINT, 14), null)
        isClickable = true; setOnClickListener { onClick() }
    }

    /** 홈 위치 칸용 짧은 이름: "Yun Nan Sheng Xi Shuang Ban Na …" → 성(省) 다음 지역 이름만 */
    private fun placeShort(p: String): String =
        p.split(" Sheng ", " Shi ", " Province ").map { it.trim() }.lastOrNull { it.isNotEmpty() } ?: p

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun showPage(i: Int) {
        pages.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
        val navSel = if (i == 4) 3 else i
        navItems.forEachIndexed { k, (iv, tv) ->
            val c = if (k == navSel) C_PRIMARY_DARK else Color.parseColor("#8A93A3")
            iv.imageTintList = android.content.res.ColorStateList.valueOf(c); tv.setTextColor(c)
            tv.setTypeface(null, if (k == navSel) Typeface.BOLD else Typeface.NORMAL)
        }
        if (i == 1) renderHistory()
    }

    /** 홈 연결 카드 갱신 */
    private fun updateHome() = main.post {
        if (!::homeTitle.isInitialized) return@post
        homeTitle.text = if (connectedNow) "이어폰 연결됨" + (if (modelName.isNotEmpty()) " ($modelName)" else "") else "이어폰 연결 안 됨"
        homeSub.text = if (connectedNow) "배터리 " + (batteryPct?.let { "$it%" } ?: "확인 중") + " · 자동 연결" else "눌러서 다시 연결"
        if (connectingNow && !connectedNow) { homeTitle.text = "이어폰 연결 중…"; homeSub.text = "잠시만 기다려 주세요" }
        (homeDot.background as android.graphics.drawable.GradientDrawable).setColor(if (connectedNow) C_OK else if (connectingNow) C_SUB else C_WARN)
        statBattery.text = if (connectedNow) (batteryPct?.let { "$it%" } ?: "…") else "—"
        statVolume.text = if (connectedNow) (volumeLevel?.toString() ?: "—") else "—"
        statPlace.text = lastPlace?.let { placeShort(it) } ?: "—"
        heroChip.text = when { !connectedNow -> "연결 안 됨"; interp -> "통역 중"; asking -> "답하는 중"; else -> "Hi Luma 대기" }
        heroChip.setTextColor(if (connectedNow) C_PRIMARY else C_SUB); heroChip.background = rounded(if (connectedNow) C_TINT else C_TILE, 20)
        if (::glassRowIcon.isInitialized) {
            val (bg, fg, title, sub) = when {
                connectedNow -> listOf(Color.parseColor("#E1F5EE"), C_OK, "이어폰 연결됨", "배터리 " + (batteryPct?.let { "$it%" } ?: "확인 중") + " · 누르면 다시 연결")
                connectingNow -> listOf(C_TINT, C_SUB, "이어폰 연결 중…", "잠시만 기다려 주세요")
                else -> listOf(Color.parseColor("#FAECE7"), C_WARN, "이어폰 연결 안 됨", "눌러서 연결")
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

    /** 버튼 모양 (v1.4): primary = 그래파이트 바탕 흰 글씨, 아니면 연한 파랑 바탕 진한 글씨 */
    private fun styled(b: Button, label: String, primary: Boolean): Button = b.apply {
        val dp = resources.displayMetrics.density
        text = label; isAllCaps = false; textSize = 14f; stateListAnimator = null
        setTextColor(if (primary) Color.WHITE else C_TEXT)
        setPadding((10 * dp).toInt(), 0, (10 * dp).toInt(), 0)
        background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(Color.parseColor("#33FFFFFF")),
            android.graphics.drawable.GradientDrawable().apply {
                setColor(if (primary) C_PRIMARY_DARK else C_TINT); cornerRadius = 14 * dp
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
            .setPrimaryClip(ClipData.newPlainText("earphone-log", fullLog.toString()))
        Toast.makeText(this, "로그 전체를 복사했어요", Toast.LENGTH_SHORT).show()
    }

    private fun shareLog() {
        try {
            val f = File(cacheDir, "earphone-log.txt"); f.writeText(fullLog.toString())
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, fullLog.toString())
                putExtra(Intent.EXTRA_SUBJECT, "이어폰 진단기 로그")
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
        if (requestCode == 3) {   // 위치 권한 (실시간 질문의 지역)
            log(if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) "📍 위치 권한 허용됨 → 다음 실시간 질문부터 지금 도시로 찾아요" else "📍 위치 권한이 없어 지역을 말해야 해요")
            return
        }
        if (requestCode == 2) {   // 마이크 권한 (3탭 질문)
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { log("🎤 마이크 권한 허용됨 → 다시 3탭 해 주세요"); stage("마이크 허용됨 · 다시 3탭 해 주세요") }
            else log("🎤 마이크 권한이 없어 3탭 질문을 할 수 없어요")
            return
        }
        if (hasPerms()) { log("권한 허용됨"); startScan() } else log("권한이 거부됐어요. '근처 기기' 권한을 허용해 주세요.")
    }

    // ---------------- 검색·연결 ----------------
    private fun startScan() {
        if (!hasPerms()) { requestPermissions(needed(), 1); return }
        val a = adapter ?: run { log("이 폰에서 블루투스를 찾을 수 없어요"); return }
        if (!a.isEnabled) { log("블루투스가 꺼져 있어요. 켠 뒤 다시 눌러 주세요."); return }
        if (gatt != null) { log("이미 연결(시도) 중이에요"); return }
        triedAuto = false
        // 한 번 찾은 이어폰 BLE 주소(E12-…)가 있으면 검색 없이 바로 연결
        userDisconnect = false
        // 이 키는 E12 검색으로 찾은 BLE 주소만 저장 (진단 화면의 'addr'와 분리 — 리뷰 2)
        val saved = prefs.getString("ble_addr", null)
        if (saved != null && EarphoneId.isEarphone(prefs.getString("ble_name", null))) {
            log("저장된 이어폰 주소로 바로 연결: …${saved.takeLast(5)} (안 붙으면 바로 다시 찾아요)")
            // E12 주소는 '랜덤 고정 주소'라 Android 13+는 주소 종류를 알려 준다 (리뷰 3)
            val dev = if (Build.VERSION.SDK_INT >= 33) a.getRemoteLeDevice(saved, BluetoothDevice.ADDRESS_TYPE_RANDOM) else a.getRemoteDevice(saved)
            directTry = true
            connect(dev, prefs.getString("ble_name", "이어폰") ?: "이어폰")
            main.removeCallbacks(rescan); main.postDelayed(rescan, 4_000)
            return
        }
        val scanner = a.bluetoothLeScanner ?: run { log("BLE 검색기를 열 수 없어요"); return }
        if (scanning) return
        scanning = true
        setStatus("이어폰 찾는 중… (최대 15초)")
        log("BLE 검색 시작: 이름이 'E12-'로 시작하는 기기 (이어폰의 BLE 이름)")
        val seen = HashSet<String>(); val others = HashSet<String>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, r: ScanResult) {
                val name = r.scanRecord?.deviceName ?: r.device.name ?: return
                if (!EarphoneId.isEarphone(name)) {
                    if (others.size < 15 && others.add(name)) log("  (주변 기기: $name)")
                    return
                }
                if (seen.add(r.device.address)) log("발견: $name  신호세기 ${r.rssi}dBm")
                if (scanning) {
                    scanning = false
                    try { scanner.stopScan(this) } catch (_: Exception) {}
                    prefs.edit().putString("ble_addr", r.device.address).putString("ble_name", name).apply()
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
                log("15초 동안 이어폰을 못 찾았어요. 이어폰 전원과 GlassX 강제 중지를 확인해 주세요.")
                connectedNow = false; connectingNow = false; updateHome()
                setStatus("이어폰을 찾지 못함")
            }
        }, 15000)
    }

    private fun typeName(t: Int) = when (t) {
        BluetoothDevice.DEVICE_TYPE_CLASSIC -> "일반"; BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
        BluetoothDevice.DEVICE_TYPE_DUAL -> "일반+BLE"; else -> "모름"
    }

    private var scanCb: ScanCallback? = null
    /** 저장된 주소로 15초 안에 못 붙으면 주소를 잊고 E12 기기를 다시 찾는다 */
    private val rescan = Runnable {
        directTry = false
        if (!connectedNow && !userDisconnect) {
            log("저장된 주소로 연결이 안 돼서 이어폰을 다시 찾습니다")
            gatt?.let { it.disconnect(); it.close() }; gatt = null
            prefs.edit().remove("ble_addr").apply()
            startScan()
        }
    }
    private var triedAuto = false

    private fun connect(dev: BluetoothDevice, name: String) {
        connectingNow = true; updateHome()
        setStatus("$name 연결 중…")
        log("연결 시도: $name")
        gatt = dev.connectGatt(this, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    private var userDisconnect = false
    private fun disconnect() {
        userDisconnect = true
        if (scanning) { scanning = false; try { scanCb?.let { adapter?.bluetoothLeScanner?.stopScan(it) } } catch (_: Exception) {} ; log("검색 중지") }
        gatt?.let { it.disconnect(); it.close() }
        gatt = null; writeChar = null; queue.clear(); busy = false
        setStatus("연결 해제함"); log("연결 해제"); connectedNow = false; connectingNow = false; updateHome()
    }

    override fun onDestroy() { EarBridge.sender = null; EarBridge.logger = null; EarBridge.isLinked = { false }; closePreview("앱 종료"); tapSession?.release(); sco.cancel(); disconnect(); tts?.shutdown(); super.onDestroy() }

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
                triedAuto = false; directTry = false; main.removeCallbacks(rescan)
                log("✅ BLE 연결됨 (status=$st)")
                setStatus("연결됨 · MTU 요청 중")
                main.postDelayed({ g.requestMtu(517) }, 300)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log("❌ 연결 끊김 (status=$st)")
                connectedNow = false; connectingNow = (writeChar == null && !triedAuto); updateHome()
                setStatus("연결 끊김")
                val dev = g.device
                g.close(); if (gatt == g) gatt = null
                // 저장 주소로 바로 연결이 실패(147 등)하면 기다리지 않고 바로 다시 찾는다 (v0.7)
                if (directTry && !userDisconnect) {
                    directTry = false; writeChar = null; main.post { queue.clear(); busy = false }
                    main.removeCallbacks(rescan); main.post(rescan); return
                }
                // 사용자가 끊은 게 아니면 항상 '자동 연결'로 다시 기다린다 (이어폰 껐다 켜도 다시 붙게 — 리뷰 1)
                if (!userDisconnect && !triedAuto) {
                    triedAuto = true
                    log("'자동 연결' 방식으로 다시 기다립니다 (이어폰이 켜지면 붙어요)")
                    setStatus("자동 연결 대기 중…")
                    connectingNow = true; updateHome()
                    main.postDelayed({ if (!userDisconnect) gatt = dev.connectGatt(this@MainActivity, true, this, BluetoothDevice.TRANSPORT_LE) }, 500)
                }
                writeChar = null; main.post { queue.clear(); busy = false }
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
            // 기록에서 GlassX가 명령을 쓴 곳: 핸들 0x000C
            val all = g.services.flatMap { it.characteristics }
            writeChar = all.firstOrNull { it.instanceId == 0x000C && it.isWritable() }
                ?: all.firstOrNull { !isStandard(it.service.uuid) && it.isWritable() }
            log("명령 보낼 곳: " + (writeChar?.let { "핸들 0x%04X %s".format(it.instanceId, it.uuid) } ?: "못 찾음"))
            for (c in notifyTargets) enqueue { subscribe(g, c) }
            enqueue {
                log("✅ 준비 완료. 이제 \"Hi Luma\" 하고 말해 보세요.")
                connectedNow = true; connectingNow = false; updateHome()
                main.postDelayed({ sendInit() }, 300)   // GlassX가 연결 직후 보내는 순서 (배터리·기기 정보·시간 맞추기)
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

    /** GlassX 연결 직후와 같은 명령을 같은 순서로 보낸다. 음성이 깨지는 원인이 '초기화 안 함'인지 확인용. */
    private fun sendInit() {
        if (gatt == null || writeChar == null) { log("연결 후에 눌러 주세요"); return }
        log("GlassX 초기화 순서 그대로 보내기 시작")
        Protocol.genimiroInit().forEach { (label, b) -> send(b, label) }
        enqueue { log("초기화 보내기 끝. 이제 \"Hi Luma\" 하고 말해 보세요."); done() }
    }

    // ---------------- 받은 데이터 ----------------
    private fun onData(c: BluetoothGattCharacteristic, v: ByteArray) {
        val h = c.instanceId
        if (c.uuid.toString().startsWith("0000aa15")) aa15Count++   // 사진 통로로 들어온 조각 수 (진단용)
        // 사진 (52 58 … 58 52)
        if (v.size >= 6 && v[0] == 0x52.toByte() && v[1] == 0x58.toByte()) { onPhoto(v); return }

        val f = Protocol.parseAc55(v)
        if (f == null) { log("← 0x%04X (%d바이트) %s".format(h, v.size, Protocol.hex(v))); return }

        if (f.cmd == 0x46) {          // 음성: 마이크 켜짐(97)~꺼짐(51) 또는 말 끝 감지까지 한 덩어리
            main.post {
                if (suppressAudio) { ignored++; return@post }
                if (audioCount == 0) {
                    audioStart = System.currentTimeMillis(); gate = VoiceGate(endSilenceMs = endMs(), firstSpeechMs = if (interpCont()) 600000 else 5000, maxMs = if (interpCont()) 10000 else if (interp) 15000 else 30000); log("🎤 음성 데이터 시작 (Opus)")
                    if (interp) stage("🌐 통역 · 듣고 있어요") else { stage("🎤 듣고 있어요… 말을 멈추면 자동으로 끝나요"); setQuestion(""); answerView.text = ""; photo.visibility = View.GONE; askPhoto = null }
                }
                audioCount++
                audioPackets.add(f.data)
                if (audioCount <= 3) log("   조각#$audioCount (${f.data.size}바이트) ${Protocol.hex(f.data, 16)}")
                main.removeCallbacks(audioEnd); main.postDelayed(audioEnd, 3000)
                // 무음 취소·최대 길이는 스위치와 상관없이 항상 (이어폰은 56을 받을 때까지 음성을 계속 보냄 — 리뷰 7)
                when (gate?.push(f.data)) {
                    VoiceGate.Result.END_SPOKE -> if (autoEnd.isChecked) { log("🗣 말이 끝남 (${endMs()}ms 조용함)"); finishAudio(); if (!interpCont()) stopGlassesMic() }
                    VoiceGate.Result.END_MAX -> { log("⏱ 최대 길이라 끊습니다"); finishAudio(); if (!interpCont()) stopGlassesMic() }
                    VoiceGate.Result.END_NO_SPEECH -> { log("🤐 5초 동안 말소리가 없어 취소"); discardAudio(); stopGlassesMic(); stage(if (interp) "🌐 말소리가 없어요 · \"Hi Luma\" 또는 3탭 하고 다시" else "말소리가 없어 취소했어요 · \"Hi Luma\" 하고 다시 말해 보세요") }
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

        EarBridge.onFrame(f)
        val ck = if (f.checksumOk) "" else " ⚠합계 불일치"
        var extra = ""
        when (f.cmd) {
            0x17 -> {
                // 두 바이트가 각 자리 숫자('0'=0x30). 100%는 앞자리가 ':'(0x3A = 10)로 온다 → 10*10+0
                val b = if (f.data.size >= 2) ((f.data[0].toInt() and 0xFF) - 0x30) * 10 + ((f.data[1].toInt() and 0xFF) - 0x30) else null
                extra = " → 배터리 ${b ?: "?"}%"; if (b != null && b in 0..100) batteryPct = b; updateHome()
            }
            0x64 -> { modelName = EarphoneId.model(f.data); extra = " → $modelName"; updateHome() }
            0x22 -> if (f.data.firstOrNull()?.toInt() == 1) {
                val user = shots.onShot22()
                extra = if (user) " → 버튼 1번 사진" else " → 앱이 요청한 AI 사진"
                if (user) main.post {
                    frontCount++; frontView.text = "🟠 버튼 1번 사진! (${frontCount}회)"
                    if (frontMode() != 2 && key().isNotEmpty() && !interp) { frontPending = true; stage("📷 이어폰이 사진 저장 중… 이어서 " + (if (frontMode() == 1) "번역할" else "설명할") + " 사진을 찍어요") }
                }
            }
            0x97 -> main.post { rearCount++; button.text = "🔵 Hi Luma! (${rearCount}회)" }
            0x69 -> { val v = f.data.firstOrNull()?.toInt()?.and(0xFF); extra = " → 음량 $v"; if (v != null && v != volumeLevel) { volumeLevel = v; updateHome() } }
            0x45 -> if (f.data.size > 7) extra = if (f.data[7].toInt() != 0) " → 재생 중" else " → 멈춤"
            0xF8 -> {
                val front = f.data.isNotEmpty() && f.data[0].toInt() == 0
                extra = if (front) " → 앞쪽 버튼" else " → 뒤쪽 버튼"
                if (front) main.post { if (frontMode() != 2 && key().isNotEmpty() && !interp) { frontPending = true; stage("📷 이어폰이 사진 저장 중… 이어서 " + (if (frontMode() == 1) "번역할" else "설명할") + " 사진을 찍어요") } }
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
                main.post {
                    if (savePending) { savePending = false; log("📸 사진을 이어폰에 저장함"); stage("📸 사진을 이어폰에 저장했어요"); speak("사진을 찍었어요")
                        addHistory("📸 사진 찍기", "이어폰에 저장했어요 · 보관함 › 이어폰 보관함 › [이어폰에서 가져오기]로 받아 볼 수 있어요", null) }
                    if (frontPending) { frontPending = false; main.postDelayed({ photoAndDescribe("버튼 1번", frontMode()) }, 300) }
                }
            }
            0x53 -> { val b = f.data.lastOrNull()?.toInt()?.and(0xFF); extra = " → 값 $b"; if (b != null && b in 1..100) { batteryPct = b; updateHome() } }
        }
        log("← %02X %s  데이터[%s]%s%s".format(f.cmd, Protocol.name(f.cmd), Protocol.hex(f.data, 24), extra, ck))
    }

    private fun discardAudio() { main.removeCallbacks(audioEnd); audioCount = 0; audioPackets.clear(); gate = null }

    /** 말이 끝나면 이어폰 AI 대화(마이크)를 끈다: GlassX가 답변 뒤 보낸 56 00 [추정] */
    private fun stopGlassesMic() {
        suppressAudio = true; ignored = 0
        send(Protocol.cmd(0x56, 0x00), "AI 대화 종료 56 00")
        main.postDelayed({ if (suppressAudio) { log("   56 보낸 뒤 3초간 들어온 음성 조각 ${ignored}개 (0이면 마이크가 꺼진 것)"); suppressAudio = false; ignored = 0 } }, 3000)
    }

    private fun finishAudio() {
        main.removeCallbacks(audioEnd); gate = null
        if (audioCount == 0) return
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
                main.post { if (interp) { if (Interp2.isSilent(r.peak, r.rms)) log("   🔇 조용한 구간이라 통역하지 않음 (최대 ${r.peak}, 평균 ${r.rms})") else if (r.seconds >= 0.6) translateVoice(r.file) } else if (autoAsk.isChecked && r.seconds >= 0.8) askLast() }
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
    /** 질문에는 '저장된' 키만 쓴다 — 입력칸을 고치다 만 글자가 섞여 401이 나는 일을 막음 (v0.7.6) */
    private fun key() = (prefs.getString("api_key", "") ?: "").trim()
    private fun model() = modelEdit.text.toString().trim().ifEmpty { Gemini.DEFAULT_MODEL }

    /** 연결 테스트 결과는 설정 화면의 AI 카드 바로 아래에 크게 보여 준다 */
    private fun aiResult(state: Int, msg: String) = main.post {
        // state: 0 확인 중, 1 성공, 2 실패
        val (bg, fg) = when (state) { 1 -> Color.parseColor("#E1F5EE") to Color.parseColor("#085041"); 2 -> Color.parseColor("#FAECE7") to Color.parseColor("#712B13"); else -> C_TINT to C_PRIMARY_DARK }
        aiResultView.text = msg; aiResultView.setTextColor(fg); aiResultView.background = rounded(bg, 12); aiResultView.visibility = View.VISIBLE
    }

    private fun testGemini() {
        if (keyEdit.text.toString().trim().isEmpty()) { aiResult(2, "❌ API 키를 먼저 붙여넣어 주세요"); return }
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
        if (!online()) {
            // v0.9.7: 인터넷이 잠깐 끊긴 순간이면 버리지 않고 최대 8초 기다렸다가 다시 보냄
            log("📶 인터넷이 잠깐 끊겼어요 → 최대 8초 기다렸다가 보냅니다"); stage("📶 인터넷 연결을 기다리는 중…")
            Thread {
                var waited = 0
                while (!online() && waited < 8000) { Thread.sleep(500); waited += 500 }
                main.post {
                    if (online()) { log("📶 인터넷이 다시 연결됨 (${waited}ms) → 질문 보냄"); askLast() }
                    else { log("📵 인터넷 연결이 없어요 (비행기 모드나 기내라면 Wi-Fi 확인)"); stage("📵 인터넷 연결이 없어요"); speak("인터넷 연결이 없어요") }
                }
            }.start()
            return
        }
        asking = true
        main.postDelayed({ asking = false }, 25000)   // 혹시 멈춰도 25초 뒤 풀림
        val w = lastWav ?: run { log("먼저 \"Hi Luma\"로 질문해 주세요"); return }
        if (key().isEmpty()) { log("API 키를 먼저 넣어 주세요"); return }
        if (withPhoto.isChecked && gatt != null && writeChar != null) {
            log("📷 질문용 사진 요청")
            waitingPhotoFor = w
            requestAiPhoto()
            main.postDelayed({ waitingPhotoFor?.let { ww -> waitingPhotoFor = null; log("사진이 6초 안에 안 와서 음성만 보냅니다 · ${photoMissing()}"); runAsk(ww, null) } }, 6000)
        } else decideThenAsk(w)
    }

    /** STEP 14: 음성만 먼저 보내 사진이 필요한지 AI가 판단 → 필요하면 이어폰으로 찍어서 다시 질문 */
    private fun decideThenAsk(w: File) {
        stage("🤖 질문을 알아듣는 중…")
        log("🤖 1단계: 사진이 필요한 질문인지 판단 요청")
        Thread {
            try {
                val d = NetRetry.run(::online, { Thread.sleep(it) }, ::netWait) { Gemini.decide(key(), model(), w) }
                log("🤖 들은 질문: \"${d.question}\" · 사진 필요: ${if (d.needPhoto) "예" else "아니오"} (${d.ms}ms)")
                if (d.question.isNotBlank() && !d.question.contains("JSON")) setQuestion(d.question)
                if (d.question.isBlank() || d.question.contains("JSON") || d.question.contains("need_photo")) {
                    log("🤷 말소리를 알아듣지 못했어요 → 질문하지 않음"); main.post { stage("잘 못 들었어요. 다시 말해 주세요"); speak("잘 못 들었어요") }
                    asking = false; return@Thread
                }
                if (d.action.isNotBlank()) { log("🎬 촬영 명령: ${d.action}" + (if (d.videoSec > 0) " ${d.videoSec}초" else "")); cameraCommand(d); return@Thread }
                if (d.realtime) { askRealtime(d.question); return@Thread }
                // v0.9.6: "여기가 어디야?"처럼 위치를 묻는 질문은 폰 위치(도시 이름만)를 함께 보냄
                if (d.needPlace) {
                    askPlace = currentPlace()
                    log(if (askPlace != null) "📍 위치 질문 → 지금 도시: $askPlace" else "📍 위치 질문인데 위치를 몰라요 (권한이 없거나 찾지 못함)")
                    if (!d.needPhoto) { runAsk(w, null); return@Thread }
                }
                if (!d.needPhoto && d.answer.isNotBlank()) { showAnswer(d.answer, d.ms); return@Thread }
                main.post {
                    if (gatt != null && writeChar != null) {
                        stage("📷 보고 있는 걸 찍는 중…")
                        waitingPhotoFor = w
                        requestAiPhoto()
                        main.postDelayed({ waitingPhotoFor?.let { ww -> waitingPhotoFor = null; log("사진이 6초 안에 안 와서 음성만 보냅니다 · ${photoMissing()}"); runAsk(ww, null) } }, 6000)
                    } else { log("이어폰이 연결되지 않아 사진 없이 답합니다"); runAsk(w, null) }
                }
            } catch (e: java.io.IOException) {
                asking = false; log("❌ 판단 단계 인터넷 오류: ${e.message}"); fail(e.message)
            } catch (e: org.json.JSONException) {
                // 음성을 못 알아들어 엉뚱한 글을 돌려준 경우 → 다시 말해 달라고 (v0.7.1)
                asking = false; log("🤷 판단 결과를 읽을 수 없어요(${e.message?.take(60)}) → 다시 말해 달라고 함")
                main.post { stage("잘 못 들었어요. 다시 말해 주세요"); speak("잘 못 들었어요") }
            } catch (e: Exception) {
                // 키·한도 오류(HTTP 4xx)는 다시 보내도 똑같이 실패하므로 바로 이유를 알린다 (v0.7.5)
                if (e.message?.startsWith("HTTP 4") == true) { asking = false; log("❌ 판단 단계 오류: ${e.message}"); fail(e.message); return@Thread }
                log("❌ 판단 단계 오류: ${e.message} → 사진 없이 바로 질문")
                runAsk(w, null)
            }
        }.start()
    }

    /** 사진을 찍어서 AI가 설명하게 한다 (앱 버튼 / 이어폰 버튼 1번) */
    private fun photoAndDescribe(from: String, mode: Int) {
        if (gatt == null || writeChar == null) { log("이어폰을 먼저 연결해 주세요"); return }
        if (key().isEmpty()) { log("API 키를 먼저 넣어 주세요"); return }
        log("📷 [$from] AI용 사진 요청 → 받으면 설명")
        describeNextPhoto = true
        val id = ++photoReq
        askPhoto = null
        photoMode = mode
        setQuestion(if (mode == 1) "보이는 글 번역해 줘" else "지금 보이는 것 설명해 줘"); main.post { answerView.text = "" }
        stage("📷 찍는 중…")
        requestAiPhoto()
        main.postDelayed({ if (describeNextPhoto && id == photoReq) { describeNextPhoto = false; log("사진이 6초 안에 오지 않았어요 · ${photoMissing()}") ; stage(if (aa15Count == 0) "사진이 오지 않아요 · GlassX 강제 중지 후 이어폰을 껐다 켜 주세요" else "사진을 받지 못했어요. 다시 눌러 주세요") } }, 6000)
    }

    @Volatile private var askPlace: String? = null   // 위치 질문일 때 함께 보낼 도시 이름 (v0.9.6)

    private fun runAsk(wav: File?, jpg: File?) {
        stage("🤖 생각하는 중…")
        askPhoto = jpg?.absolutePath
        log("🤖 Gemini에 질문 보냄 (${wav?.let { "음성 ${it.name}" } ?: "음성 없음"}${if (jpg != null) " + 사진" else ""}, 모델 ${model()})")
        Thread {
            try {
                val place = askPlace; askPlace = null
                val q = if (wav == null) (if (photoMode == 1) Gemini.READ_TEXT else "지금 이어폰으로 보고 있는 장면이야. 무엇이 보이는지 핵심만 말해 줘. 글자가 있으면 읽어 줘.")
                    else if (place != null) "음성 질문에 답해 줘. 사용자는 지금 휴대폰 위치 기준으로 $place 에 있어. 사진이 있으면 함께 보고 어디인지 설명해 줘."
                    else null
                val a = NetRetry.run(::online, { Thread.sleep(it) }, ::netWait) { Gemini.ask(key(), model(), q, wav, jpg) }
                showAnswer(a.text, a.ms)
            } catch (e: Exception) {
                asking = false
                log("❌ Gemini 오류: ${e.message}"); fail(e.message)
            }
        }.start()
    }

    // ---------------- "Hi Luma" 사진·동영상 찍기 (v1.0) ----------------
    private var savePending = false            // 22 30(이어폰에 저장) 뒤 42가 오면 "저장했어요"
    private var videoRunning = false
    private var videoStartedAt = 0L
    /** 이어폰 와이파이 비밀번호 (v1.1, 휴대폰 안에만 저장, 기록에 남기지 않음) */
    private fun askEarPass(then: () -> Unit) {
        val e = EditText(this).apply {
            hint = "이어폰 와이파이 비밀번호"; setTextColor(C_TEXT); setHintTextColor(C_SUB); isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            addView(text("비밀번호를 알 때만 넣어 주세요 (모르면 보관함의 [갤러리에서 가져오기]를 써요). 이 휴대폰 안에만 저장돼요.", 13f, C_SUB)); addView(e) }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("이어폰 와이파이 비밀번호").setView(box)
            .setPositiveButton("저장") { _, _ ->
                val p = e.text.toString()
                if (p.length < 8) toast("비밀번호는 8글자 이상이에요") else { prefs.edit().putString(VaultActivity.PREF_PASS, p).apply(); toast("저장했어요"); then() }
            }.setNegativeButton("취소", null).show()
    }
    private val videoStop = Runnable { stopVideo("시간이 다 돼서") }

    private fun cameraCommand(d: Gemini.Decision) {
        asking = false
        main.post {
            if (gatt == null || writeChar == null) { stage("이어폰을 먼저 연결해 주세요"); speak("이어폰이 연결되지 않았어요"); return@post }
            when (d.action) {
                "photo" -> {
                    savePending = true
                    shots.appRequested()                       // 이어 오는 22 01을 '버튼 1번'으로 착각하지 않게
                    send(Protocol.cmd(0x22, 0x30), "사진 저장 22 30")
                    stage("📸 사진 찍는 중…")
                    main.postDelayed({ if (savePending) { savePending = false; log("📸 저장 확인(42)이 6초 안에 오지 않았어요"); stage("⚠ 사진 저장을 확인하지 못했어요") } }, 6000)
                }
                "video" -> {
                    if (videoRunning) { speak("이미 동영상을 찍고 있어요"); return@post }
                    val sec = CameraCmd.videoSeconds(d.videoSec, prefs.getInt("video_len", 1))
                    videoRunning = true; videoStartedAt = System.currentTimeMillis()
                    send(Protocol.cmd(0x34, 0x01), "동영상 시작 34 01")
                    log("🎬 동영상 촬영 시작 · ${sec}초 뒤 자동으로 멈춤")
                    stage("🎬 동영상 찍는 중 · ${CameraCmd.label(sec)}"); speak("동영상 촬영을 시작해요. ${CameraCmd.label(sec)}")
                    main.removeCallbacks(videoStop); main.postDelayed(videoStop, sec * 1000L)
                }
                "video_stop" -> if (videoRunning) stopVideo("말로 멈춤") else speak("지금 찍고 있는 동영상이 없어요")
            }
        }
    }

    private fun stopVideo(why: String) {
        if (!videoRunning) return
        videoRunning = false; main.removeCallbacks(videoStop)
        send(Protocol.cmd(0x34, 0x00), "동영상 끝 34 00")
        log("🎬 동영상 촬영 끝 ($why)")
        stage("🎬 동영상을 이어폰에 저장했어요"); speak("동영상 촬영을 마쳤어요")
        val secs = ((System.currentTimeMillis() - videoStartedAt) / 1000).coerceAtLeast(1)
        addHistory("🎬 동영상 찍기 (약 ${secs}초)", "이어폰에 저장했어요 · 보관함 › 이어폰 보관함 › [이어폰에서 가져오기]로 받아 볼 수 있어요", null)
    }

    // ---------------- 통역: Gemini Flash 고정 (v0.9) ----------------
    private fun interpretWith(wav: File, target: String): Gemini.Interp = Gemini.interpret(key(), interpModel(), wav, target)
    /** 통역 모델: 설정 › AI 연결 › 통역 모델 (0 Flash 기본, 1 Lite) */
    private fun interpModel() = if (prefs.getInt("interp_model", 0) == 1) Gemini.DEFAULT_MODEL else Gemini.FLASH_MODEL
    /** 실시간 검색 모델: 설정 › AI 연결 › 실시간 검색 모델 (0 Lite 기본, 1 Flash) */
    private fun searchModel() = if (prefs.getInt("search_model", 0) == 1) Gemini.FLASH_MODEL else Gemini.DEFAULT_MODEL

    // ---------------- 검색앱 비교 (v0.9) ----------------
    /** 비교 행 하나 (제미나이 모델별 답·걸린 시간) */
    private class CmpRow(val name: String) {
        var ms = -1L
        lateinit var time: TextView; lateinit var answer: EditText
    }

    private fun openSearchCompare() {
        if (key().isEmpty()) { toast("설정 › AI 연결에서 키를 먼저 저장해 주세요"); return }
        val d = android.app.Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)); setBackgroundColor(C_BG) }
        col.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text("‹ 닫기", 16f, C_PRIMARY, true).apply { setPadding(dp(4), dp(8), dp(12), dp(8)); isClickable = true; setOnClickListener { d.dismiss() } })
            addView(text("검색앱 비교", 20f, C_PRIMARY_DARK, true))
        })
        col.addView(text("같은 질문을 제미나이 Lite·Flash(구글 검색)에 동시에 보내 답 내용과 걸린 시간을 비교해요. 비교가 끝날 때까지 버튼은 잠겨요.", 13f, C_SUB).apply { setPadding(dp(4), dp(4), 0, dp(10)); setLineSpacing(0f, 1.3f) })
        val q = EditText(this).apply { setText(lastQuestion.ifBlank { "오늘 날씨 어때?" }); textSize = 16f; setTextColor(C_TEXT); background = rounded(Color.WHITE, 12, C_LINE); setPadding(dp(12), dp(10), dp(12), dp(10)) }
        col.addView(q)
        val rows = listOf(CmpRow("제미나이 Lite (검색)"), CmpRow("제미나이 Flash (검색)"))
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun summary() {
            val done = rows.filter { it.ms >= 0 }.sortedBy { it.ms }
            if (done.isEmpty()) return
            log("🔎 검색앱 비교 \"${q.text}\": " + done.joinToString(" · ") { "${it.name} ${"%.1f".format(it.ms / 1000.0)}초" })
        }
        rows.forEach { r ->
            val c = card().apply { background = rounded(Color.WHITE, 14, C_LINE) }
            val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(text(r.name, 16f, C_TEXT, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.time = text("—", 15f, C_PRIMARY, true); head.addView(r.time)
            c.addView(head)
            r.answer = EditText(this).apply { hint = "자동으로 채워져요"; textSize = 14f; setTextColor(C_TEXT); minLines = 2; isEnabled = false }
            c.addView(r.answer)
            list.addView(c, lp(10))
        }
        var running = false
        col.addView(pill("비교 시작", true, 16f) {
            if (running) { toast("비교 중이에요. 끝날 때까지 기다려 주세요"); return@pill }
            val question = q.text.toString().trim().ifEmpty { return@pill }
            running = true
            rows.take(2).forEach { it.ms = -1; it.time.text = "⏱ 재는 중…"; it.answer.setText("") }
            log("🔎 검색앱 비교 시작: \"$question\"")
            Thread {
                val place = currentPlace()
                listOf(Gemini.DEFAULT_MODEL to rows[0], Gemini.FLASH_MODEL to rows[1]).map { (m, r) ->
                    Thread {
                        val t0 = System.currentTimeMillis()
                        try {
                            val a = Gemini.askLive(key(), m, question, place, force = true)
                            r.ms = System.currentTimeMillis() - t0
                            main.post { r.time.text = "%.1f초".format(r.ms / 1000.0); r.answer.setText(a.text) }
                            log("🔎 ${r.name} (${m}) ${r.ms}ms: ${a.text.take(150)}")
                        } catch (e: Exception) { main.post { r.time.text = "오류"; r.answer.setText(AiError.reason(e.message)) }; log("🔎 ${r.name} 오류: ${e.message}") }
                    }.apply { start() }
                }.forEach { it.join() }
                main.post { summary(); running = false }
            }.start()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(10) })
        col.addView(list)
        d.setContentView(ScrollView(this).apply { addView(col) })
        d.show()
    }

    private fun toggleInterp() {
        interp = !interp
        val on = interp
        // v1.4 큰 버튼 구조: [0] 아이콘 칸 · [1] 빈칸 · [2] 이름
        val label = interpBtn.getChildAt(2) as TextView
        val box = interpBtn.getChildAt(0) as FrameLayout
        label.text = if (on) "통역 중 · 끄기" else "통역 모드"
        label.setTextColor(if (on) Color.WHITE else C_TEXT)
        box.background = rounded(if (on) Color.parseColor("#33FFFFFF") else C_TINT, 11)
        (box.getChildAt(0) as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(if (on) Color.WHITE else C_PRIMARY)
        interpBtn.background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.parseColor("#33FFFFFF")),
            rounded(if (on) C_PRIMARY else Color.WHITE, 22, if (on) null else C_LINE), null)
        updateHome()
        if (on) {
            setQuestion(""); answerView.text = ""; photo.visibility = View.GONE
            stage("🌐 통역 모드 (한국어 ↔ ${targetLang()}) · " + "\n👉 \"Hi Luma\" 하면 끌 때까지 계속 통역해요")
            speak("통역 모드입니다. 하이 루마 하고 말하세요")
            main.postDelayed({ if (interp && audioCount == 0) { stage("👉 \"Hi Luma\" 하고 말해 주세요 (아직 듣고 있지 않아요)"); speak("\"Hi Luma\" 하고 말해 주세요") } }, 12000)
        } else {
            if (audioCount > 0) finishAudio()
            if (gatt != null && writeChar != null) stopGlassesMic()
            stage("\"Hi Luma\" 하고 말해 보세요")
        }
        log(if (on) "🌐 통역 모드 켬 (${targetLang()})" else "🌐 통역 모드 끔")
    }

    /** 통역: 한마디씩 순서대로 번역해서 화면에 크게 보여 주고 읽어 준다 */
    private fun translateVoice(wav: File) {
        if (!online()) { stage("📵 인터넷 연결이 없어요"); return }
        val target = targetLang()
        stage("🌐 번역 중…")
        val seq = interpOrder.take()
        val t0 = System.currentTimeMillis()
        interpQueue.execute {
            var res: Pair<Gemini.Interp, String>? = null
            try {
                val r = interpretWith(wav, target)
                log("🌐 통역 #$seq (AI ${r.ms}ms · 말 끝난 뒤 ${System.currentTimeMillis() - t0}ms) [${if (r.toKorean) "→한국어" else "한국어→$target"}] ${r.heard} ⇒ ${r.translation}")
                when {
                    r.translation.isBlank() -> { log("   (빈 통역 · AI 원문: ${r.raw.replace('\n', ' ')})"); stage("🌐 통역 중 · 잘 못 들었어요") }
                    Interp2.isEcho(r.heard) -> log("   (음성이 비어 AI가 지시문을 되돌려줌 → 통역 안 함)")
                    Interp2.onlyWakeWord(r.heard) -> log("   (부르는 말만 있어 통역 안 함)")
                    else -> res = r to target
                }
            } catch (e: Exception) { log("❌ 통역 #$seq 오류: ${e.message}"); stage("⚠ 번역을 받지 못했어요") }
            // 말한 순서대로 보여 주고 읽는다 (앞 구간이 아직이면 기다렸다가 함께)
            for ((r, tg) in interpOrder.complete(seq, res)) {
                addHistory("🌐 " + r.heard, r.translation, null)
                main.post {
                    qView.text = r.heard; qView.visibility = View.VISIBLE
                    answerView.text = r.translation
                    answerView.textSize = 24f
                    speak(r.translation, if (r.toKorean) Locale.KOREAN else localeOf(tg), queue = true)
                }
            }
        }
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
    /** queue=true(통역): 앞 문장을 끊지 않고 이어서 읽음 */
    private fun speak(text: String, locale: Locale = Locale.KOREAN, queue: Boolean = false) {
        if (!ttsReady) { log("TTS 준비 안 됨"); return }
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
            t.speak(Gemini.forSpeech(text), if (queue) android.speech.tts.TextToSpeech.QUEUE_ADD else android.speech.tts.TextToSpeech.QUEUE_FLUSH, params, "answer")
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
            mp.setOnCompletionListener { stage(if (interp) interpIdle() else "\"Hi Luma\" 하고 말해 보세요"); it.release(); f.delete() }
            stage("🔊 말하는 중")
            mp.start(); boostPlayer = mp
        } catch (e: Exception) { log("소리 키우기 재생 실패: ${e.message}") }
    }

    private fun playLast() {
        val f = lastWav ?: run { log("아직 저장된 음성이 없어요. \"Hi Luma\" 하고 말해 주세요."); return }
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
        val jpg = photoAsm.feed(v) ?: return
        if (preview.running && previewBusy && waitingPhotoFor == null && !describeNextPhoto) {
            // 미리보기 사진은 저장하지 않고 화면에만 (버튼을 누를 때 저장)
            previewBusy = false; previewJpg = jpg; previewCount++
            log("📷 미리보기 사진 #$previewCount (${jpg.size}바이트)")
            val b = BitmapFactory.decodeByteArray(jpg, 0, jpg.size)
            main.post { if (b != null) previewImg?.setImageBitmap(b) }
            return
        }
        log("📷 사진 전송 끝: 조각 ${photoAsm.chunks}개, ${jpg.size}바이트")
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

    /** AI용 사진(22 31) 요청 — 이어서 오는 22 01을 '사용자 버튼'으로 착각하지 않게 표시 */
    private fun requestAiPhoto() { shots.appRequested(); aa15Count = 0; send(Protocol.AI_PHOTO, "AI 사진 22 31") }
    private fun photoMissing() = "사진 통로(AA15)로 받은 조각 ${aa15Count}개" + (if (aa15Count == 0) " → 이어폰이 사진을 이 앱으로 보내지 않았어요. GlassX 강제 중지 후 이어폰을 껐다 켜 주세요" else "")

    // ---------------- 3탭(이전 곡)으로 AI 부르기 (v0.7) ----------------
    private fun startTapSession() {
        if (tapSession != null || !prefs.getBoolean("tap3_ai", true)) return
        val s = android.media.session.MediaSession(this, "earphone-ai")
        s.setCallback(object : android.media.session.MediaSession.Callback() {
            override fun onMediaButtonEvent(i: Intent): Boolean {
                @Suppress("DEPRECATION")
                val e = i.getParcelableExtra<android.view.KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
                if (e.action == android.view.KeyEvent.ACTION_DOWN) log("🎵 이어폰 터치: ${android.view.KeyEvent.keyCodeToString(e.keyCode)}")
                if (tapCall.isAiCall(e.keyCode, e.action == android.view.KeyEvent.ACTION_DOWN, e.repeatCount, System.currentTimeMillis())) main.post { startTapAsk() }
                return true
            }
        })
        s.setPlaybackState(android.media.session.PlaybackState.Builder()
            .setActions(android.media.session.PlaybackState.ACTION_PLAY_PAUSE or android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT or android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(android.media.session.PlaybackState.STATE_PLAYING, 0, 1f).build())
        s.isActive = true
        tapSession = s
        playSilence()
        log("🎵 3탭 호출 켬 (다른 앱에서 음악이 나오면 터치는 그 앱으로 가요)")
    }

    private fun stopTapSession() {
        tapSession?.let { it.isActive = false; it.release() }; tapSession = null
        log("🎵 3탭 호출 끔")
    }

    /** 0.3초 무음: 이 앱을 '마지막으로 소리 낸 앱'으로 만들어 터치 신호를 받는다 */
    private fun playSilence() {
        try {
            val rate = 16000; val n = rate * 3 / 10
            val t = android.media.AudioTrack.Builder()
                .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(rate).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(android.media.AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build()
            t.write(ShortArray(n), 0, n); t.play()
            Thread { Thread.sleep(600); try { t.release() } catch (_: Exception) {} }.start()
        } catch (e: Exception) { log("무음 재생 실패: ${e.message}") }
    }

    // ---------------- 실시간 검색 (v0.7) ----------------
    private fun netWait() { log("📶 인터넷이 끊겼어요 → 연결되면 1번 다시 보냅니다"); stage("📶 인터넷 연결을 기다리는 중…") }

    private fun fail(msg: String?) = main.post {
        if (msg?.contains("HTTP 401") == true || msg?.contains("HTTP 403") == true) {
            val k = key(); val typed = keyEdit.text.toString().trim()
            log("🔑 보낸 키: 길이 ${k.length}, 끝 …${k.takeLast(4)}" + (if (typed != k) " · 입력칸 글자가 저장된 키와 달라요([저장]을 눌러야 바뀜)" else ""))
        }
        val r = AiError.reason(msg); stage("⚠ $r"); speak(r.substringBefore(".")) }

    /** 실시간 질문: 제미나이 구글 검색으로만 답한다 (v0.9.1: 피클·Claude Duet 삭제) */
    private fun askRealtime(q: String) = liveGemini(q)

    private fun liveGemini(q: String) {
        stage("🔎 구글 검색으로 찾는 중…")
        log("🔎 실시간 질문 → 제미나이(${searchModel()}) 구글 검색: \"$q\"")
        try {
            Gemini.lastSearch = ""
            val place = currentPlace()
            log(if (place != null) "📍 지금 위치(도시): $place" else "📍 위치를 몰라요 (권한이 없거나 찾지 못함)")
            val a = NetRetry.run(::online, { Thread.sleep(it) }, ::netWait) { Gemini.askLive(key(), searchModel(), q, place) }
            var ans = a
            if (Gemini.lastSearch.isEmpty()) {
                // 검색 없이 답하면 지어낸 정보일 수 있어 '반드시 검색'으로 1번 다시 (v0.7.7)
                log("🔎 검색 없이 답해서 '반드시 검색'으로 다시 물어요")
                ans = NetRetry.run(::online, { Thread.sleep(it) }, ::netWait) { Gemini.askLive(key(), searchModel(), q, place, force = true) }
            }
            log(if (Gemini.lastSearch.isNotEmpty()) "🔎 구글 검색어: ${Gemini.lastSearch}" else "🔎 다시 물어도 구글 검색을 쓰지 않았어요")
            showAnswer(ans.text, ans.ms)
        } catch (e: Exception) {
            asking = false; log("❌ 검색 답변 오류: ${e.message}")
            if (e.message?.contains("HTTP 4") == true && e.message?.contains("429") != true) {
                main.post { val r = "지금 정보를 확인하지 못했어요. 검색 연결은 결제 키에서만 돼요"; stage("⚠ $r"); speak("지금 정보를 확인하지 못했어요") }
            } else fail(e.message)
        }
    }

    /**
     * 폰의 대략 위치 → 도시 이름 (v0.7.4). 정확한 좌표는 밖으로 보내지 않고 도시 이름만 쓴다.
     * 권한이 없으면 이번엔 위치 없이 답하고 권한을 요청한다. 작업 스레드에서 호출.
     */
    @SuppressLint("MissingPermission")
    @Volatile private var lastPlace: String? = null
    @Volatile private var lastPlaceAt = 0L

    private fun currentPlace(): String? {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            main.post { requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 3) }; return null
        }
        // v0.9.7: 10분 안에 찾은 도시는 다시 찾지 않음 (첫 위치 찾기에 4초 넘게 걸리던 문제)
        if (lastPlace != null && System.currentTimeMillis() - lastPlaceAt < 10 * 60_000) return lastPlace
        val found = findPlace()
        if (found != null) { lastPlace = found; lastPlaceAt = System.currentTimeMillis(); updateHome() }
        return found
    }

    @SuppressLint("MissingPermission")
    private fun findPlace(): String? {
        return try {
            val lm = getSystemService(LOCATION_SERVICE) as android.location.LocationManager
            var loc: android.location.Location? = null
            val providers = listOf(android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.GPS_PROVIDER)
                .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            if (providers.isEmpty()) { log("📍 폰 위치 기능이 꺼져 있어요"); return null }
            // 10분 안의 마지막 위치가 있으면 바로 씀
            loc = providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }?.takeIf { System.currentTimeMillis() - it.time < 10 * 60_000 }
            if (loc == null && Build.VERSION.SDK_INT >= 30) {
                val latch = java.util.concurrent.CountDownLatch(1)
                val cancel = android.os.CancellationSignal()
                lm.getCurrentLocation(providers[0], cancel, mainExecutor) { l -> loc = l; latch.countDown() }
                if (!latch.await(4, java.util.concurrent.TimeUnit.SECONDS)) cancel.cancel()
            }
            if (loc == null) loc = providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
            val l = loc ?: return null
            @Suppress("DEPRECATION")
            val a = android.location.Geocoder(this, Locale.ENGLISH).getFromLocation(l.latitude, l.longitude, 1)?.firstOrNull() ?: return null
            listOfNotNull(a.adminArea, a.locality ?: a.subAdminArea).distinct().joinToString(" ").ifBlank { a.countryName }
        } catch (e: Exception) { log("📍 위치 찾기 실패: ${e.message}"); null }
    }

    // ---------------- 미리보기 모드 (v0.7) ----------------
    /** adjust=true: 카메라 위치 조정 (가운데 십자·격자, AI 버튼 없음) */
    private fun openPreview(adjust: Boolean) {
        if (gatt == null || writeChar == null) { toast("이어폰을 먼저 연결해 주세요"); return }
        if (preview.running) return
        val d = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK); setPadding(dp(16), dp(24), dp(16), dp(24)); gravity = Gravity.CENTER_HORIZONTAL }
        previewTitle = if (adjust) "🎯 위치 조정" else "📷 미리보기"
        previewInfo = text("📷 카메라 켜는 중…", 16f, Color.WHITE, true).apply { gravity = Gravity.CENTER }
        col.addView(previewInfo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(text(if (adjust) "보고 싶은 곳이 가운데 십자에 오도록 이어폰 각도를 맞춰 보세요. 약 3초마다 바뀌어요" else "이어폰 카메라가 보는 화면이에요. 약 3초마다 바뀌어요", 13f, Color.parseColor("#BBBBBB")).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(12)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        previewImg = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(Color.parseColor("#111111")) }
        val imgBox = FrameLayout(this)
        imgBox.addView(previewImg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (adjust) imgBox.addView(AimOverlay(this), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        col.addView(imgBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (!adjust) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(16), 0, 0) }
            row.addView(pill("글자 번역", true, 17f) { sendPreview(1) }, LinearLayout.LayoutParams(0, dp(60), 1f).apply { marginEnd = dp(6) })
            row.addView(pill("장면 설명", true, 17f) { sendPreview(0) }, LinearLayout.LayoutParams(0, dp(60), 1f).apply { marginStart = dp(6) })
            col.addView(row)
        }
        col.addView(pill(if (adjust) "다 맞췄어요" else "끄기", !adjust, 16f) { closePreview(if (adjust) "위치 조정 끝" else "끔") }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(10) })
        d.setContentView(col)
        d.setOnCancelListener { closePreview("뒤로") }
        d.show(); previewDlg = d
        previewJpg = null; previewBusy = false; previewCount = 0
        preview.start(System.currentTimeMillis())
        log("$previewTitle 켬 (1분 뒤 자동으로 꺼짐)")
        main.post(previewTick)
    }

    private fun previewStep() {
        if (!preview.running) return
        val now = System.currentTimeMillis()
        if (preview.expired(now) || gatt == null || writeChar == null) { closePreview(if (preview.expired(now)) "1분 지나 자동으로" else "연결 끊김"); return }
        val idle = !asking && waitingPhotoFor == null && !describeNextPhoto
        if (preview.shouldShoot(now, previewBusy || !idle)) {
            preview.shot(now); previewBusy = true
            val my = ++previewReq
            requestAiPhoto()
            main.postDelayed({ if (my == previewReq && previewBusy) { previewBusy = false; log("📷 미리보기 사진이 6초 안에 안 와서 다시 찍어요 · ${photoMissing()}") } }, 6000)   // 이 요청이 아직 안 왔을 때만
        }
        previewInfo?.text = "$previewTitle 중 · ${preview.leftSec(now)}초 뒤 자동으로 꺼짐"
        main.postDelayed(previewTick, 500)
    }

    private fun closePreview(why: String) {
        if (!preview.running && previewDlg == null) return
        preview.stop(); main.removeCallbacks(previewTick); previewBusy = false
        previewDlg?.let { d -> previewDlg = null; try { d.dismiss() } catch (_: Exception) {} }
        previewImg = null; previewInfo = null
        log("$previewTitle 끝 ($why)")
    }

    /** 미리보기에 보이는 사진을 그대로 AI에 보낸다 (mode 1 글자 번역, 0 장면 설명) */
    private fun sendPreview(mode: Int) {
        val jpg = previewJpg ?: run { toast("아직 사진이 없어요. 잠깐만요"); return }
        if (key().isEmpty()) { toast("설정 › AI 연결에서 키를 먼저 넣어 주세요"); return }
        closePreview(if (mode == 1) "글자 번역" else "장면 설명")
        val f = File(getExternalFilesDir(null), "photo_${System.currentTimeMillis()}.jpg"); f.writeBytes(jpg)
        lastPhoto = f; lastPhotoAt = System.currentTimeMillis()
        photoMode = mode; askPhoto = null
        setQuestion(if (mode == 1) "보이는 글 번역해 줘" else "지금 보이는 것 설명해 줘"); answerView.text = ""
        BitmapFactory.decodeByteArray(jpg, 0, jpg.size)?.let { photo.setImageBitmap(it); photo.visibility = View.VISIBLE }
        runAsk(null, f)
    }

    private fun startTapAsk() {
        if (sco.running || asking || audioCount > 0) return
        if (interp) { log("👆 통역 모드에서는 3탭을 쓰지 않아요 (\"Hi Luma\"로 통역)"); return }   // v0.9.5: 통역에서 3탭 제외
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2); return }
        if (key().isEmpty()) { stage("⚠ 설정 › AI 연결에서 Gemini 키를 먼저 넣어 주세요"); return }
        setQuestion(""); answerView.text = ""; photo.visibility = View.GONE; askPhoto = null
        log("👆 3탭 → 통화 마이크로 듣기"); closePreview("3탭 질문")
        val dir = File(getExternalFilesDir(null), "voice").apply { mkdirs() }
        val out = File(dir, "tap_" + SimpleDateFormat("HHmmss", Locale.KOREA).format(Date()) + ".wav")
        sco.record(out, endMs(), { st -> stage(st) }) { f, err ->
            main.post {
                if (f == null) { stage("⚠ " + (err ?: "녹음 실패")); log("통화 마이크: $err · ${sco.lastInfo}"); return@post }
                log("💾 3탭 질문 녹음: ${f.name} · ${sco.lastInfo}")
                lastWav = f
                if (autoAsk.isChecked) askLast()
            }
        }
    }
}
