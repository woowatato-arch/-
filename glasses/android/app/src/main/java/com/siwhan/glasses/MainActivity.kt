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
    private lateinit var autoAsk: CheckBox
    private lateinit var withPhoto: CheckBox
    private lateinit var answerView: TextView
    private var tts: android.speech.tts.TextToSpeech? = null
    private var ttsReady = false
    private var lastPhoto: File? = null
    private var lastPhotoAt = 0L
    private var waitingPhotoFor: File? = null
    private var describeNextPhoto = false
    private var photoReq = 0          // 다음에 오는 사진을 AI가 설명
    private var frontPending = false               // 앞쪽 버튼 사진 저장이 끝나면 AI 사진 요청
    private lateinit var frontDescribe: CheckBox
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
    private lateinit var autoEnd: CheckBox

    // 사진 조립
    private var photoSize = 0
    private var photoBuf = ByteArrayOutputStream()
    private var photoChunks = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.parseColor("#3B2A8C")
        buildUi()
        adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        tts = android.speech.tts.TextToSpeech(this) { st ->
            if (st == android.speech.tts.TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale.KOREAN)
                ttsReady = r != null && r >= 0
                log(if (ttsReady) "음성 읽기(TTS) 준비됨" else "TTS 한국어를 쓸 수 없어요 (설정 → 일반 → 텍스트 음성 변환 확인)")
            } else log("TTS 시작 실패")
        }
        log("안경 진단기 v0.13 시작 · Android ${Build.VERSION.RELEASE}")
        log("테스트 전에 Genimiro 앱을 '강제 중지'해 주세요.")
    }

    // ---------------- 화면 ----------------
    private fun buildUi() {
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F4F2FB"))
            setPadding(px(12), px(12), px(12), px(8))
        }
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        titleRow.addView(TextView(this).apply {
            text = "안경 진단기"; textSize = 22f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2A1F7A"))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(styled(Button(this), "📖 설명서", false).apply {
            setOnClickListener { startActivity(Intent(this@MainActivity, ManualActivity::class.java)) }
        })
        titleRow.addView(styled(Button(this), "☁️ 서버", false).apply {
            setOnClickListener { startActivity(Intent(this@MainActivity, UploadActivity::class.java)) }
        })
        root.addView(titleRow)
        status = TextView(this).apply {
            text = "상태: 연결 안 됨"; textSize = 15f; setTextColor(Color.parseColor("#333333"))
            setPadding(0, px(4), 0, px(4))
        }
        root.addView(status)
        button = TextView(this).apply {
            text = "뒤쪽 버튼: 아직 감지 안 됨"; textSize = 17f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(px(8), px(10), px(8), px(10))
            setBackgroundColor(Color.parseColor("#E3E0F5")); setTextColor(Color.parseColor("#2A1F7A"))
        }
        frontView = TextView(this).apply {
            text = "앞쪽 버튼: 아직 감지 안 됨"; textSize = 17f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(px(8), px(10), px(8), px(10))
            setBackgroundColor(Color.parseColor("#E3E0F5")); setTextColor(Color.parseColor("#2A1F7A"))
        }
        root.addView(frontView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(4) })

        fun row(vararg items: Pair<String, () -> Unit>): LinearLayout {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(6), 0, 0) }
            items.forEach { (label, action) ->
                r.addView(styled(Button(this), label, true).apply { setOnClickListener { action() } },
                    LinearLayout.LayoutParams(0, px(48), 1f).apply { marginEnd = px(5) })
            }
            return r
        }
        root.addView(row("① 연결" to { startScan() }, "연결 해제" to { disconnect() }, "배터리 확인" to { sendBattery() }))
        root.addView(row("📷 찍고 설명" to { photoAndDescribe("앱 버튼") }, "▶ 마지막 음성" to { playLast() }, "음성 공유" to { shareWav() }))
        root.addView(row("로그 복사" to { copyLog() }, "로그 공유" to { shareLog() }, "② 초기화" to { sendInit() }))

        // ---- Gemini 설정 ----
        val dark = Color.parseColor("#1F2430"); val accent = Color.parseColor("#5B4BD6")
        val keyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(8), 0, 0) }
        keyEdit = EditText(this).apply {
            hint = "Gemini API 키 붙여넣기"; textSize = 14f; isSingleLine = true; setTextColor(dark); setHintTextColor(Color.GRAY)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("api_key", "") ?: "")
        }
        modelEdit = EditText(this).apply {
            textSize = 13f; isSingleLine = true; setTextColor(dark); setText(prefs.getString("model", Gemini.DEFAULT_MODEL))
        }
        keyRow.addView(keyEdit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f))
        keyRow.addView(modelEdit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(keyRow)
        root.addView(row("키·모델 저장" to { saveKey() }, "Gemini 연결 테스트" to { testGemini() }, "🤖 음성으로 질문" to { askLast() }))

        // 설정 카드: 체크 3개(한 줄에 하나씩) + 답변 음량
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(10), px(6), px(10), px(8))
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = px(12).toFloat(); setStroke(px(1), Color.parseColor("#DDD8F5")) }
        }
        fun check(label: String, key: String, def: Boolean) = CheckBox(this).apply {
            text = label; textSize = 15f; setTextColor(dark); isChecked = prefs.getBoolean(key, def)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply() }
        }
        autoAsk = check("말 끝나면 자동 질문", "auto", true)
        autoEnd = check("말 멈추면 자동으로 끝내기 (1.2초 조용하면)", "autoend", true)
        withPhoto = check("항상 사진 붙이기 (끄면 AI가 판단)", "photo", false)
        frontDescribe = check("앞쪽 버튼 누르면 사진 설명", "front", true)
        card.addView(autoAsk); card.addView(autoEnd); card.addView(withPhoto); card.addView(frontDescribe)

        val volLabel = TextView(this).apply { textSize = 15f; setTextColor(dark); setTypeface(null, Typeface.BOLD); setPadding(0, px(8), 0, 0) }
        fun showVol() { volLabel.text = "🔊 답변 음량  ${volBar.progress}%" }
        val volRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        volBar = SeekBar(this).apply { max = 100; progress = prefs.getInt("vol", 100)
            progressTintList = android.content.res.ColorStateList.valueOf(accent); thumbTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, v: Int, fromUser: Boolean) { prefs.edit().putInt("vol", v).apply(); showVol() }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) { applyVolume(); speak("음량 확인입니다") }
            }) }
        fun stepBtn(t: String, d: Int) = styled(Button(this), t, false).apply {
            textSize = 20f; setOnClickListener { volBar.progress = (volBar.progress + d).coerceIn(0, 100); applyVolume(); speak("음량 ${volBar.progress}") }
        }
        volRow.addView(stepBtn("−", -10), LinearLayout.LayoutParams(px(48), px(44)))
        volRow.addView(volBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        volRow.addView(stepBtn("+", 10), LinearLayout.LayoutParams(px(48), px(44)))
        card.addView(volLabel); card.addView(volRow)
        card.addView(TextView(this).apply { text = "그래도 작으면 안경 앞쪽 버튼 2번(볼륨+). 이때는 '앞쪽 버튼 누르면 사진 설명'을 잠깐 꺼 두세요."; textSize = 12f; setTextColor(Color.GRAY) })
        showVol()
        root.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(8) })
        answerView = TextView(this).apply {
            text = "AI 답변이 여기에 표시돼요"; textSize = 15f; setTextColor(Color.parseColor("#1D4D2B"))
            setBackgroundColor(Color.parseColor("#E6F4EA")); setPadding(px(8), px(8), px(8), px(8))
            setOnClickListener { speak(text.toString()) }
        }
        root.addView(answerView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(4) })

        photo = ImageView(this).apply { adjustViewBounds = true; visibility = android.view.View.GONE }
        root.addView(photo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(110)))

        logView = TextView(this).apply {
            textSize = 11.5f; typeface = Typeface.MONOSPACE; setTextColor(Color.parseColor("#111111"))
            setTextIsSelectable(true)
        }
        scroll = ScrollView(this).apply {
            setBackgroundColor(Color.WHITE); setPadding(px(6), px(6), px(6), px(6)); addView(logView)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = px(8) })
        setContentView(root)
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
        if (hasPerms()) { log("권한 허용됨"); startScan() } else log("권한이 거부됐어요. '근처 기기' 권한을 허용해 주세요.")
    }

    // ---------------- 검색·연결 ----------------
    private fun startScan() {
        if (!hasPerms()) { requestPermissions(needed(), 1); return }
        val a = adapter ?: run { log("이 폰에서 블루투스를 찾을 수 없어요"); return }
        if (!a.isEnabled) { log("블루투스가 꺼져 있어요. 켠 뒤 다시 눌러 주세요."); return }
        if (gatt != null) { log("이미 연결(시도) 중이에요"); return }
        triedAuto = false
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
        setStatus("$name 연결 중…")
        log("연결 시도: $name")
        gatt = dev.connectGatt(this, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    private fun disconnect() {
        if (scanning) { scanning = false; try { scanCb?.let { adapter?.bluetoothLeScanner?.stopScan(it) } } catch (_: Exception) {} ; log("검색 중지") }
        gatt?.let { it.disconnect(); it.close() }
        gatt = null; writeChar = null; queue.clear(); busy = false
        setStatus("연결 해제함"); log("연결 해제")
    }

    override fun onDestroy() { disconnect(); tts?.shutdown(); super.onDestroy() }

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
                if (audioCount == 0) { audioStart = System.currentTimeMillis(); gate = VoiceGate(); log("🎤 음성 데이터 시작 (Opus)") }
                audioCount++
                audioPackets.add(f.data)
                if (audioCount <= 3) log("   조각#$audioCount (${f.data.size}바이트) ${Protocol.hex(f.data, 16)}")
                main.removeCallbacks(audioEnd); main.postDelayed(audioEnd, 3000)
                if (autoEnd.isChecked) when (gate?.push(f.data)) {
                    VoiceGate.Result.END_SPOKE -> { log("🗣 말이 끝남 (1.2초 조용함)"); finishAudio(); stopGlassesMic() }
                    VoiceGate.Result.END_MAX -> { log("⏱ 30초가 넘어 끝냅니다"); finishAudio(); stopGlassesMic() }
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
            0x17 -> extra = " → 배터리 ${Protocol.ascii(f.data.copyOfRange(0, minOf(2, f.data.size)))}%"
            0x64 -> extra = " → \"${Protocol.ascii(f.data)}\""
            0xF8 -> {
                val front = f.data.isNotEmpty() && f.data[0].toInt() == 0
                extra = if (front) " → 앞쪽 버튼" else " → 뒤쪽 버튼"
                if (front) main.post { if (frontDescribe.isChecked && key().isNotEmpty()) { frontPending = true; answerView.text = "📷 안경이 사진 저장 중… 이어서 AI용 사진을 찍어요" } }
                main.post {
                    val v = if (front) frontView else button
                    if (front) { frontCount++; v.text = "🟠 앞쪽 버튼 눌림! (${frontCount}회)" }
                    else { rearCount++; v.text = "🔵 뒤쪽 버튼 눌림! (${rearCount}회)" }
                    v.setBackgroundColor(Color.parseColor("#C9F2D9"))
                    main.postDelayed({ v.setBackgroundColor(Color.parseColor("#E3E0F5")) }, 1500)
                }
            }
            0x42 -> {
                extra = " → 사진 번호 ${f.data.lastOrNull()?.toInt()?.and(0xFF)}"
                main.post { if (frontPending) { frontPending = false; main.postDelayed({ photoAndDescribe("앞쪽 버튼") }, 300) } }
            }
            0x53 -> extra = " → 값 ${f.data.lastOrNull()?.toInt()?.and(0xFF)}"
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
                main.post { if (autoAsk.isChecked && r.seconds >= 0.8) askLast() }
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

    private fun testGemini() {
        if (key().isEmpty()) { log("API 키를 먼저 넣고 '키·모델 저장'을 눌러 주세요"); return }
        saveKey(); log("Gemini 연결 테스트 중… (모델 ${model()})")
        Thread {
            try {
                val a = Gemini.ask(key(), model(), "연결 테스트야. '연결 성공'이라고 짧게 답해 줘.", null, null)
                showAnswer(a.text, a.ms)
            } catch (e: Exception) {
                log("❌ Gemini 오류: ${e.message}")
                try { log("이 키로 쓸 수 있는 Flash 모델: " + Gemini.listModels(key()).joinToString()) } catch (e2: Exception) { log("모델 목록도 실패: ${e2.message}") }
            }
        }.start()
    }

    private fun online(): Boolean = try {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) { true }

    private fun askLast() {
        if (asking) { log("⏳ 앞 질문을 처리 중이라 이번 음성은 질문하지 않았어요 (▶로 들어 볼 수 있어요)"); return }
        if (!online()) { log("📵 인터넷 연결이 없어요 (비행기 모드나 기내라면 Wi-Fi 확인)"); answerView.text = "📵 인터넷 연결이 없어요"; speak("인터넷 연결이 없어요"); return }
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
        main.post { answerView.text = "🤖 듣는 중…" }
        log("🤖 1단계: 사진이 필요한 질문인지 판단 요청")
        Thread {
            try {
                val d = Gemini.decide(key(), model(), w)
                log("🤖 들은 질문: \"${d.question}\" · 사진 필요: ${if (d.needPhoto) "예" else "아니오"} (${d.ms}ms)")
                if (d.question.isBlank() || d.question.contains("JSON") || d.question.contains("need_photo")) {
                    log("🤷 말소리를 알아듣지 못했어요 → 질문하지 않음"); main.post { answerView.text = "잘 못 들었어요. 다시 말해 주세요"; speak("잘 못 들었어요") }
                    asking = false; return@Thread
                }
                if (!d.needPhoto && d.answer.isNotBlank()) { showAnswer(d.answer, d.ms); return@Thread }
                main.post {
                    if (gatt != null && writeChar != null) {
                        answerView.text = "📷 보고 있는 걸 찍는 중…"
                        waitingPhotoFor = w
                        send(Protocol.AI_PHOTO, "AI 사진 22 31")
                        main.postDelayed({ waitingPhotoFor?.let { ww -> waitingPhotoFor = null; log("사진이 6초 안에 안 와서 음성만 보냅니다"); runAsk(ww, null) } }, 6000)
                    } else { log("안경이 연결되지 않아 사진 없이 답합니다"); runAsk(w, null) }
                }
            } catch (e: Exception) {
                log("❌ 판단 단계 오류: ${e.message} → 사진 없이 바로 질문")
                runAsk(w, null)
            }
        }.start()
    }

    /** 사진을 찍어서 AI가 설명하게 한다 (앱 버튼 / 안경 앞쪽 버튼) */
    private fun photoAndDescribe(from: String) {
        if (gatt == null || writeChar == null) { log("안경을 먼저 연결해 주세요"); return }
        if (key().isEmpty()) { log("API 키를 먼저 넣어 주세요"); return }
        log("📷 [$from] AI용 사진 요청 → 받으면 설명")
        describeNextPhoto = true
        val id = ++photoReq
        main.post { answerView.text = "📷 찍는 중…" }
        send(Protocol.AI_PHOTO, "AI 사진 22 31")
        main.postDelayed({ if (describeNextPhoto && id == photoReq) { describeNextPhoto = false; log("사진이 6초 안에 오지 않았어요") ; answerView.text = "사진을 받지 못했어요" } }, 6000)
    }

    private fun runAsk(wav: File?, jpg: File?) {
        main.post { answerView.text = "🤖 생각하는 중…" }
        log("🤖 Gemini에 질문 보냄 (${wav?.let { "음성 ${it.name}" } ?: "음성 없음"}${if (jpg != null) " + 사진" else ""}, 모델 ${model()})")
        Thread {
            try {
                val q = if (wav == null) "지금 안경으로 보고 있는 장면이야. 무엇이 보이는지 핵심만 말해 줘. 글자가 있으면 읽어 줘." else null
                val a = Gemini.ask(key(), model(), q, wav, jpg)
                showAnswer(a.text, a.ms)
            } catch (e: Exception) {
                asking = false
                log("❌ Gemini 오류: ${e.message}"); main.post { answerView.text = "오류: ${e.message}" }
            }
        }.start()
    }

    private fun showAnswer(text: String, ms: Long) {
        asking = false
        log("🤖 답변 (${ms}ms): $text")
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

    private fun speak(text: String) {
        if (!ttsReady) { log("TTS 준비 안 됨"); return }
        applyVolume()
        val params = Bundle().apply {
            putFloat(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            putInt(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_MUSIC)
        }
        tts?.speak(Gemini.forSpeech(text), android.speech.tts.TextToSpeech.QUEUE_FLUSH, params, "answer")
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
