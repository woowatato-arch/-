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
    private var gatt: BluetoothGatt? = null
    private val byKey = HashMap<String, BluetoothGattCharacteristic>()
    private val catcher = JpegCatcher()
    private var queue: DescriptorQueue? = null
    var writable: List<BluetoothGattCharacteristic> = emptyList()
        private set
    val connected get() = gatt != null

    private fun key(c: BluetoothGattCharacteristic) = "${c.service.uuid}/${c.uuid}/${c.instanceId}"
    private fun short(u: UUID) = u.toString().substring(4, 8).uppercase()

    fun bonded(): List<BluetoothDevice> = adapter?.bondedDevices?.toList()?.sortedBy { it.name ?: "" } ?: emptyList()

    fun connect(addr: String) {
        disconnect()
        val dev = adapter?.getRemoteDevice(addr) ?: return
        log.note("연결 시도: ${dev.name} ($addr) 종류=${typeName(dev.type)}")
        onState("연결 중…")
        gatt = dev.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        gatt?.let { it.disconnect(); it.close() }
        if (gatt != null) log.note("연결 해제")
        gatt = null; byKey.clear(); writable = emptyList(); queue = null
    }

    /** 특성에 직접 바이트를 보낸다 (분석용) */
    @Suppress("DEPRECATION")
    fun send(c: BluetoothGattCharacteristic, data: ByteArray): Boolean {
        val g = gatt ?: return false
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

    private fun onData(c: BluetoothGattCharacteristic, v: ByteArray) {
        log.add("수신", short(c.uuid) + "#" + c.instanceId, v)
        catcher.feed(v)?.let { jpg ->
            log.note("📷 사진 완성 ${jpg.size}바이트 (망가진 조각 누적 ${catcher.broken})")
            main.post { onPhoto(jpg) }
        }
    }

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, st: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log.note("✅ BLE 연결됨 (status=$st)")
                onState("연결됨 · MTU 요청 중")
                main.postDelayed({ g.requestMtu(517) }, 300)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log.note("❌ 연결 끊김 (status=$st)")
                g.close(); if (gatt == g) gatt = null
                onState("연결 끊김")
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, st: Int) {
            log.note("MTU 결과: $mtu (status=$st)")
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, st: Int) {
            log.note("서비스 검색 완료 (status=$st)")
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
                queue = DescriptorQueue { enableNotify(it) }.also { q ->
                    q.start(notify)
                    if (q.finished) finishSubscribe(q)
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, st: Int) {
            val c = d.characteristic
            log.note("알림 켜기 ${short(c.uuid)}#${c.instanceId} → status=$st")
            main.post {
                val q = queue ?: return@post
                q.onDone(key(c), st == BluetoothGatt.GATT_SUCCESS)
                if (q.finished) finishSubscribe(q)
            }
        }

        @Deprecated("Android 12 이하")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) { @Suppress("DEPRECATION") onData(c, c.value ?: ByteArray(0)) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = onData(c, value)

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, st: Int) {
            log.note("보냄 결과 ${short(c.uuid)} status=$st")
        }
    }

    private fun finishSubscribe(q: DescriptorQueue) {
        if (q.failed.isNotEmpty()) log.note("⚠️ 알림을 못 켠 특성: " + q.failed.joinToString { it.split("/")[1].substring(4, 8) })
        log.note("✅ 준비 완료. 이어폰 버튼·터치를 하나씩 눌러 보세요.")
        onState("준비 완료 · 버튼·터치를 눌러 보세요")
    }

    private fun typeName(t: Int) = when (t) {
        BluetoothDevice.DEVICE_TYPE_CLASSIC -> "일반"; BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
        BluetoothDevice.DEVICE_TYPE_DUAL -> "일반+BLE"; else -> "모름"
    }
}
