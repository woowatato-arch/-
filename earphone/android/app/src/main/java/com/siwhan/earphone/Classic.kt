package com.siwhan.earphone

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import java.util.UUID

/**
 * 일반(클래식) 블루투스 진단.
 * 이어폰이 어떤 통로(SDP 서비스 UUID)를 열어 두었는지 기록하고,
 * SPP·제조사 전용 통로에 RFCOMM으로 연결해 받은 바이트를 그대로 기록한다.
 * 음악·통화 통로(A2DP·HFP 등)는 소리가 끊길 수 있어 연결하지 않는다.
 */
@SuppressLint("MissingPermission")
class Classic(private val ctx: Context, private val log: LogBook) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    @Volatile private var socket: BluetoothSocket? = null
    val connected get() = socket?.isConnected == true

    companion object {
        private const val BASE = "-0000-1000-8000-00805f9b34fb"
        val SPP: UUID = UUID.fromString("00001101$BASE")
        private val KNOWN = mapOf(
            "1101" to "SPP(데이터 통로)", "1108" to "HSP 헤드셋", "1112" to "HSP 오디오", "110a" to "A2DP 음원", "110b" to "A2DP 출력",
            "110c" to "AVRCP 리모컨", "110d" to "A2DP", "110e" to "AVRCP 리모컨", "110f" to "AVRCP", "111e" to "HFP 통화", "111f" to "HFP 통화",
            "1200" to "기기 정보(PnP)", "1132" to "문자(MAP)", "112f" to "연락처(PBAP)", "1105" to "파일 보내기(OPP)", "1124" to "HID 입력",
            "1115" to "PAN 네트워크(PANU)", "1116" to "PAN 네트워크(NAP)",
        )

        fun isStandard(u: UUID) = u.toString().lowercase().endsWith(BASE)
        fun short(u: UUID) = if (isStandard(u)) u.toString().substring(4, 8) else u.toString()
        /** 애플 액세서리 프로토콜(iAP) 통로 — 아이폰용이라 우선순위 낮음 */
        val IAP: UUID = UUID.fromString("00000000-deca-fade-deca-deafdecacaff")
        fun nameOf(u: UUID): String = when {
            u == IAP -> "애플 기기용(iAP)"
            isStandard(u) -> KNOWN[short(u)] ?: "표준 ${short(u).uppercase()}"
            else -> "제조사 전용"
        }
        /** 연결해 봐도 되는 통로: SPP 또는 제조사 전용 */
        fun tryable(u: UUID) = u == SPP || !isStandard(u)
    }

    /** 이어폰이 열어 둔 통로 목록을 기록하고, 연결해 볼 만한 것을 돌려준다 */
    fun services(addr: String, onResult: (List<UUID>) -> Unit) {
        val dev = adapter?.getRemoteDevice(addr) ?: return
        val cached = dev.uuids?.map { it.uuid } ?: emptyList()
        log.note("📡 일반 블루투스 통로(저장된 목록) ${cached.size}개: " + cached.joinToString { "${short(it)}=${nameOf(it)}" })
        var done = false
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                @Suppress("DEPRECATION") val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                if (d.address != addr || done) return
                done = true
                try { ctx.unregisterReceiver(this) } catch (_: Exception) {}
                @Suppress("DEPRECATION") val arr = i.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID)
                val list = arr?.mapNotNull { (it as? ParcelUuid)?.uuid }?.distinct() ?: cached
                log.note("📡 일반 블루투스 통로(이어폰에 새로 물어봄) ${list.size}개:")
                list.forEach { log.note("   └ $it  ${nameOf(it)}${if (tryable(it)) "  ← 연결해 볼 통로" else ""}") }
                onResult(list.filter(::tryable).sortedBy { if (it == IAP) 1 else 0 })
            }
        }
        val f = IntentFilter(BluetoothDevice.ACTION_UUID)
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, f, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(r, f)
        val ok = dev.fetchUuidsWithSdp()
        log.note("이어폰에 통로 목록을 물어보는 중… (${if (ok) "요청함" else "요청 실패"})")
        main.postDelayed({
            if (!done) {
                done = true
                try { ctx.unregisterReceiver(r) } catch (_: Exception) {}
                log.note("⚠️ 10초 동안 답이 없어 저장된 목록으로 진행해요")
                onResult(cached.filter(::tryable).sortedBy { if (it == IAP) 1 else 0 })
            }
        }, 10000)
    }

    /** 128비트 UUID 바이트 순서 뒤집기 (일부 기기는 SDP에서 거꾸로 보고함) */
    private fun reversed(u: UUID): UUID {
        val b = java.nio.ByteBuffer.allocate(16).putLong(u.mostSignificantBits).putLong(u.leastSignificantBits).array().reversedArray()
        val bb = java.nio.ByteBuffer.wrap(b)
        return UUID(bb.long, bb.long)
    }

    /** 한 통로에 붙는 여러 방법: 보안 연결 → 보안 없는 연결 → 바이트 순서 뒤집은 UUID */
    private fun ways(dev: BluetoothDevice, uuid: UUID): List<Pair<String, () -> BluetoothSocket>> {
        val list = mutableListOf<Pair<String, () -> BluetoothSocket>>(
            "보안 연결" to { dev.createRfcommSocketToServiceRecord(uuid) },
            "보안 없는 연결" to { dev.createInsecureRfcommSocketToServiceRecord(uuid) },
        )
        if (!isStandard(uuid)) {
            val r = reversed(uuid)
            list += "뒤집은 UUID $r" to { dev.createInsecureRfcommSocketToServiceRecord(r) }
        }
        return list
    }

    /** 통로 번호(채널)로 직접 붙기 — UUID로 안 될 때 진단용 */
    fun waysByChannel(dev: BluetoothDevice, range: IntRange): List<Pair<String, () -> BluetoothSocket>> = range.map { ch ->
        "채널 $ch 직접" to {
            dev.javaClass.getMethod("createInsecureRfcommSocket", Int::class.javaPrimitiveType).invoke(dev, ch) as BluetoothSocket
        }
    }

    /** RFCOMM 통로에 연결하고 받은 바이트를 계속 기록한다. 실패하면 이유를 남기고 다음 방법으로 */
    fun open(addr: String, uuid: UUID?, onState: (String) -> Unit, onFail: () -> Unit = {}) {
        close()
        val dev = adapter?.getRemoteDevice(addr) ?: return
        val tries = if (uuid != null) ways(dev, uuid) else waysByChannel(dev, 1..12)
        log.note("🔌 일반 블루투스 통로 연결 시도: ${uuid ?: "채널 1~12"} (${uuid?.let { nameOf(it) } ?: "채널 직접"})")
        onState("일반 블루투스 통로 연결 중…")
        Thread {
            var s: BluetoothSocket? = null
            var how = ""
            for ((name, make) in tries) {
                try {
                    adapter.cancelDiscovery()
                    val t = make()
                    t.connect()
                    s = t; how = name
                    break
                } catch (e: Exception) {
                    val c = (e as? java.lang.reflect.InvocationTargetException)?.targetException ?: e
                    log.note("   ✗ $name 실패: ${c.javaClass.simpleName} ${c.message ?: ""}")
                }
            }
            if (s == null) { onState("일반 블루투스 통로 연결 실패"); main.post(onFail); return@Thread }
            socket = s
            log.note("✅ 일반 블루투스 통로 연결됨 ($how) — 이제 버튼·터치를 하나씩 눌러 보세요")
            onState("일반 블루투스 연결됨 ($how) · 버튼·터치를 눌러 보세요")
            try {
                val buf = ByteArray(1024)
                val inp = s.inputStream
                val tag = uuid?.let { short(it).take(8) } ?: how
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    log.add("SPP수신", tag, buf.copyOf(n))
                }
                log.note("❌ 일반 블루투스 통로가 닫혔어요")
            } catch (e: Exception) {
                if (socket != null) log.note("❌ 일반 블루투스 통로 끊김: ${e.javaClass.simpleName} ${e.message ?: ""}")
            } finally {
                try { s.close() } catch (_: Exception) {}
                socket = null
                onState("일반 블루투스 연결 끊김")
            }
        }.start()
    }

    fun send(data: ByteArray): Boolean {
        val s = socket ?: return false
        return try { s.outputStream.write(data); s.outputStream.flush(); log.add("SPP보냄", "", data); true }
        catch (e: Exception) { log.note("SPP 보내기 실패: ${e.message}"); false }
    }

    fun close() {
        val s = socket ?: return
        socket = null
        try { s.close() } catch (_: Exception) {}
        log.note("일반 블루투스 통로 닫음")
    }
}
