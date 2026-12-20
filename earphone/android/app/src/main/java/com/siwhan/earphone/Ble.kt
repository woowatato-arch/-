package com.siwhan.earphone

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID

/**
 * 이어폰 BLE 진단 연결.
 * 등록(페어링)된 기기에 주소로 바로 연결하고, 모든 서비스·특성을 기록한 뒤
 * 알림(NOTIFY/INDICATE)을 하나씩 켜서 받은 신호를 전부 LogBook에 남긴다.
 */
@SuppressLint("MissingPermission")
class Ble(
    private val ctx: Context,
    private val log: LogBook,
    private val onPhoto: (ByteArray) -> Unit,
    private val onState: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    @Volatile private var gatt: BluetoothGatt? = null
    private val byKey = HashMap<String, BluetoothGattCharacteristic>()
    /** 특성마다 따로 사진을 모은다 (다른 신호가 섞이지 않게) */
    private val catchers = HashMap<String, JpegCatcher>()
    private val idle = HashMap<String, Runnable>()
    private var warned5258 = false
    private val photoAsm = PhotoAssembler()
    private var queue: DescriptorQueue? = null
    private var cccdTimeout: Runnable? = null
    private var mtuFallback: Runnable? = null
    /** 알림 켜기가 끝나야 직접 보내기를 허용 (GATT 작업은 한 번에 하나) */
    @Volatile var ready = false
        private set
    var writable: List<BluetoothGattCharacteristic> = emptyList()
        private set
    val connected get() = gatt != null

    private fun key(c: BluetoothGattCharacteristic) = "${c.service.uuid}/${c.uuid}/${c.instanceId}"
    private fun short(u: UUID) = u.toString().substring(4, 8).uppercase()

    fun bonded(): List<BluetoothDevice> = adapter?.bondedDevices?.toList()?.sortedBy { it.name ?: "" } ?: emptyList()

    /** 바로 연결이 실패하면 한 번은 '자동 연결'(이어폰이 광고할 때 붙기)로 기다린다 */
    private var triedAuto = false
    private var lastAddr: String? = null

    fun connect(addr: String, auto: Boolean = false) {
        disconnect()
        if (adapter?.isEnabled != true) { log.note("⚠️ 블루투스가 꺼져 있어요"); onState("블루투스 꺼짐"); return }
        val dev = adapter!!.getRemoteDevice(addr) ?: return
        if (!auto) triedAuto = false
        lastAddr = addr
        log.note("연결 시도${if (auto) "(자동 연결 대기)" else ""}: ${dev.name} ($addr) 종류=${typeName(dev.type)}")
        onState(if (auto) "BLE 자동 연결 대기 중… (휴대폰 블루투스 연결과는 별개예요. SPP 확인을 눌러도 돼요)" else "BLE 연결 중…")
        gatt = dev.connectGatt(ctx, auto, cb, BluetoothDevice.TRANSPORT_LE)
    }

    // ---------------- 주변 BLE 찾기 ----------------
    class Found(val addr: String, var name: String?, var rssi: Int, var connectable: Boolean, var detail: String)
    private var scanCb: android.bluetooth.le.ScanCallback? = null
    val scanning get() = scanCb != null

    /** 주변에서 광고하는 BLE 기기를 모두 기록한다. 이어폰의 진짜 BLE 주소를 찾기 위함 */
    fun scan(seconds: Int, onUpdate: (List<Found>) -> Unit, onEnd: (List<Found>) -> Unit) {
        val sc = adapter?.bluetoothLeScanner
        if (sc == null || adapter?.isEnabled != true) { log.note("⚠️ 블루투스가 꺼져 있어 찾을 수 없어요"); onEnd(emptyList()); return }
        stopScan()
        val found = LinkedHashMap<String, Found>()
        log.note("🔍 주변 BLE 찾기 시작 (${seconds}초)")
        val cb = object : android.bluetooth.le.ScanCallback() {
            override fun onScanResult(type: Int, r: android.bluetooth.le.ScanResult) {
                val a = r.device.address
                val rec = r.scanRecord
                val name = rec?.deviceName ?: r.device.name
                val uuids = rec?.serviceUuids?.joinToString { it.uuid.toString().substring(4, 8).uppercase() } ?: ""
                val mfr = rec?.manufacturerSpecificData?.let { m -> (0 until m.size()).joinToString { "${"%04X".format(m.keyAt(it))}:${Hex.of(m.valueAt(it), 24)}" } } ?: ""
                val conn = if (android.os.Build.VERSION.SDK_INT >= 26) r.isConnectable else true
                val detail = listOf(if (uuids.isNotEmpty()) "서비스[$uuids]" else "", if (mfr.isNotEmpty()) "제조사[$mfr]" else "").filter { it.isNotEmpty() }.joinToString(" ")
                main.post {
                    val f = found[a]
                    if (f == null) {
                        found[a] = Found(a, name, r.rssi, conn, detail)
                        log.note("   발견 ${name ?: "(이름 없음)"} $a ${r.rssi}dBm ${if (conn) "연결가능" else "연결불가"} $detail")
                        onUpdate(found.values.toList())
                    } else { f.rssi = r.rssi; if (f.name == null && name != null) f.name = name }
                }
            }
            override fun onScanFailed(errorCode: Int) { log.note("⚠️ 찾기 실패 코드 $errorCode"); main.post { stopScan(); onEnd(found.values.toList()) } }
        }
        scanCb = cb
        sc.startScan(null, android.bluetooth.le.ScanSettings.Builder().setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        main.postDelayed({
            if (scanCb === cb) { stopScan(); log.note("🔍 찾기 끝: ${found.size}개"); onEnd(found.values.toList()) }
        }, seconds * 1000L)
    }

    fun stopScan() {
        scanCb?.let { try { adapter?.bluetoothLeScanner?.stopScan(it) } catch (_: Exception) {} }
        scanCb = null
    }

    fun disconnect() {
        gatt?.let { it.disconnect(); it.close() }
        if (gatt != null) log.note("연결 해제")
        gatt = null
        main.post { cleanup("연결 해제") }
    }

    /** 특성에 직접 바이트를 보낸다 (분석용) */
    @Suppress("DEPRECATION")
    fun send(c: BluetoothGattCharacteristic, data: ByteArray): Boolean {
        val g = gatt ?: return false
        if (!ready) { log.note("⚠️ 아직 알림 켜는 중이라 보내지 않았어요. '준비 완료' 뒤에 다시 보내 주세요"); return false }
        val noResp = c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0 &&
            c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE == 0
        val type = if (noResp) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        val ok = if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, data, type) == BluetoothStatusCodes.SUCCESS
        else { c.writeType = type; c.value = data; g.writeCharacteristic(c) }
        log.add(if (ok) "보냄" else "보냄실패", short(c.uuid), data)
        return ok
    }

    @Suppress("DEPRECATION")
    private fun enableNotify(k: String): Boolean {
        val g = gatt ?: return false
        val c = byKey[k] ?: return false
        if (!g.setCharacteristicNotification(c, true)) return false
        val d = c.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")) ?: return false
        val v = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        return if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, v) == BluetoothStatusCodes.SUCCESS
        else { d.value = v; g.writeDescriptor(d) }
    }

    /** 알림 신호 처리. GATT 콜백은 한 줄로 들어오지만, 상태는 메인 스레드에서만 바꾼다 */
    private fun onData(c: BluetoothGattCharacteristic, v: ByteArray) {
        val name = short(c.uuid) + "#" + c.instanceId
        log.add("수신", name, v)
        main.post {
            // 사진 통로(AA15)는 안경식 97/98/99 포장 → PhotoAssembler로 정확히 조립 (2단계 계획 Task 3)
            if (c.uuid.toString().startsWith("0000aa15")) {
                photoAsm.feed(v)?.let { jpg -> log.note("📷 사진 완성 ${jpg.size}바이트 ($name)"); onPhoto(jpg) }
                return@post
            }
            // AC55 명령·음성(46)은 사진이 아님 — 음성 바이트 속 우연한 FF D8을 사진으로 착각하지 않게
            if (Frame.parse(v) != null) return@post
            if (!warned5258 && FrameGuess.describe(v).startsWith("5258")) {
                warned5258 = true
                log.note("⚠️ 5258 틀(안경식 사진 포장) 감지 — 사진 자동 조립 결과는 믿을 수 없어요. 원본 기록으로 분석합니다")
            }
            val k = key(c)
            val cat = catchers.getOrPut(k) { JpegCatcher() }
            val before = cat.broken
            cat.feed(v)?.let { jpg ->
                log.note("📷 사진 완성 ${jpg.size}바이트 ($name)")
                onPhoto(jpg)
            }
            if (cat.broken > before) log.note("⚠️ 불완전한 사진 조각을 버렸어요 ($name, 누적 ${cat.broken})")
            idle.remove(k)?.let { main.removeCallbacks(it) }
            if (cat.open) {
                val r = Runnable {
                    if (cat.open) { cat.reset(); log.note("⚠️ 사진 전송이 2초 동안 멈춰 불완전으로 버렸어요 ($name)") }
                }
                idle[k] = r; main.postDelayed(r, 2000)
            }
        }
    }

    /** 메인 스레드에서: 연결이 끝났을 때 상태 정리 */
    private fun cleanup(why: String) {
        cccdTimeout?.let { main.removeCallbacks(it) }; cccdTimeout = null
        mtuFallback?.let { main.removeCallbacks(it) }; mtuFallback = null
        queue?.let { q ->
            val left = q.abort()
            if (left.isNotEmpty()) log.note("⚠️ $why — 알림을 켜지 못하고 남은 특성 ${left.size}개: " + left.joinToString { it.split("/")[1].substring(4, 8) })
        }
        queue = null
        idle.values.forEach { main.removeCallbacks(it) }; idle.clear()
        catchers.values.forEach { if (it.open) { it.reset(); log.note("⚠️ $why — 받는 중이던 사진은 불완전으로 버렸어요") } }
        catchers.clear(); byKey.clear(); writable = emptyList(); ready = false
    }

    /** 메인 스레드에서: 알림 하나 켜기 + 3초 응답 없으면 실패로 넘어감 */
    private fun startCccd(k: String): Boolean {
        val ok = enableNotify(k)
        if (ok) {
            val r = Runnable {
                log.note("⚠️ 알림 켜기 응답 없음(3초 시간 초과): ${k.split("/")[1].substring(4, 8)}")
                queue?.let { q -> q.onDone(k, false); if (q.finished) finishSubscribe(q) }
            }
            cccdTimeout = r; main.postDelayed(r, 3000)
        }
        return ok
    }

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, st: Int, newState: Int) {
            if (g !== gatt) { g.close(); return }   // 예전 연결의 늦은 소식은 무시
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log.note("✅ BLE 연결됨 (status=$st)")
                onState("연결됨 · MTU 요청 중")
                main.postDelayed({
                    if (g !== gatt) return@postDelayed
                    if (!g.requestMtu(517)) { log.note("MTU 요청 실패 → 바로 서비스 검색"); g.discoverServices(); return@postDelayed }
                    val r = Runnable { if (g === gatt) { log.note("MTU 응답 없음(3초) → 바로 서비스 검색"); g.discoverServices() } }
                    mtuFallback = r; main.postDelayed(r, 3000)
                }, 300)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log.note("❌ 연결 끊김 (status=$st)")
                if (st == 133 || st == 147 || st == 62 || st == 8)
                    log.note("   ↳ 이 주소로 BLE 응답이 없어요. 이어폰 전원·거리를 확인하고, 그래도 안 되면 BLE 주소가 따로 있을 수 있어요 (기록 공유해 주세요)")
                val wasReady = ready
                g.close(); gatt = null
                main.post { cleanup("연결 끊김") }
                onState("연결 끊김")
                val a = lastAddr
                if (!wasReady && !triedAuto && a != null) {
                    triedAuto = true
                    log.note("   ↳ '자동 연결' 방식으로 한 번 더 기다립니다 (이어폰 전원을 껐다 켜면 빨리 붙어요)")
                    main.postDelayed({ connect(a, auto = true) }, 500)
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, st: Int) {
            if (g !== gatt) return
            main.post { mtuFallback?.let { main.removeCallbacks(it) }; mtuFallback = null }
            log.note("MTU 결과: $mtu (status=$st)")
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, st: Int) {
            if (g !== gatt) return
            log.note("서비스 검색 완료 (status=$st)")
            if (st != BluetoothGatt.GATT_SUCCESS) { log.note("⚠️ 서비스 검색 실패 — '다시 연결'을 눌러 주세요"); onState("서비스 검색 실패"); return }
            if (byKey.isNotEmpty()) return   // MTU 응답이 늦게 와서 두 번 검색된 경우
            val notify = mutableListOf<String>()
            val w = mutableListOf<BluetoothGattCharacteristic>()
            for (s in g.services) {
                log.note("■ 서비스 ${s.uuid}")
                for (c in s.characteristics) {
                    val p = c.properties
                    val props = buildList {
                        if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("READ")
                        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("WRITE")
                        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("WRITE_NR")
                        if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("NOTIFY")
                        if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("INDICATE")
                    }.joinToString("/")
                    log.note("   └ #%d  %s  [%s]".format(c.instanceId, c.uuid, props))
                    val k = key(c); byKey[k] = c
                    if (p and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) notify += k
                    if (p and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) w += c
                }
            }
            writable = w
            log.note("알림 켤 특성 ${notify.size}개, 보낼 수 있는 특성 ${w.size}개")
            onState("알림 켜는 중…")
            main.post {
                queue = DescriptorQueue { startCccd(it) }.also { q ->
                    q.start(notify)
                    if (q.finished) finishSubscribe(q)
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, st: Int) {
            if (g !== gatt) return
            val c = d.characteristic
            log.note("알림 켜기 ${short(c.uuid)}#${c.instanceId} → status=$st")
            main.post {
                val q = queue ?: return@post
                if (q.current == key(c)) { cccdTimeout?.let { main.removeCallbacks(it) }; cccdTimeout = null }
                q.onDone(key(c), st == BluetoothGatt.GATT_SUCCESS)
                if (q.finished) finishSubscribe(q)
            }
        }

        @Deprecated("Android 12 이하")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) { @Suppress("DEPRECATION") onData(c, c.value ?: ByteArray(0)) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (g === gatt) onData(c, value)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, st: Int) {
            log.note("보냄 결과 ${short(c.uuid)} status=$st")
        }
    }

    private fun finishSubscribe(q: DescriptorQueue) {
        if (q.failed.isNotEmpty()) log.note("⚠️ 알림을 못 켠 특성: " + q.failed.joinToString { it.split("/")[1].substring(4, 8) })
        ready = true
        log.note("✅ 준비 완료. 이어폰 버튼·터치를 하나씩 눌러 보세요.")
        onState("준비 완료 · 버튼·터치를 눌러 보세요")
    }

    private fun typeName(t: Int) = when (t) {
        BluetoothDevice.DEVICE_TYPE_CLASSIC -> "일반"; BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
        BluetoothDevice.DEVICE_TYPE_DUAL -> "일반+BLE"; else -> "모름"
    }
}
