package com.siwhan.earphone

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 이어폰 핫스팟에 잠깐 붙어서 파일을 받는다 (v1.1).
 * 이 앱만 쓰는 연결이라 휴대폰의 평소 인터넷(데이터)은 그대로 둔다.
 * 비밀번호는 사용자가 설정에 넣은 것만 쓰고, 기록에 남기지 않는다.
 */
class EarWifi(ctx: Context) {
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var cb: ConnectivityManager.NetworkCallback? = null
    @Volatile var network: Network? = null
        private set

    /** 붙을 때까지 기다린다 (이 함수는 바깥 스레드에서 부를 것). 실패하면 이유를 돌려줌, 성공이면 null */
    fun connect(ssid: String, pass: String, timeoutMs: Long = 30_000): String? {
        if (Build.VERSION.SDK_INT < 29) return "안드로이드 10 이상에서만 돼요"
        release()
        val spec = WifiNetworkSpecifier.Builder().setSsid(ssid).setWpa2Passphrase(pass).build()
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(spec).build()
        val latch = CountDownLatch(1)
        var why: String? = "시간 안에 연결되지 않았어요"
        val c = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) { network = n; why = null; latch.countDown() }
            override fun onUnavailable() { why = "연결을 못 했어요 (비밀번호가 틀렸거나 연결 창에서 취소)"; latch.countDown() }
            override fun onLost(n: Network) { if (network == n) network = null }
        }
        cb = c
        try { cm.requestNetwork(req, c, timeoutMs.toInt()) } catch (e: Exception) { return "연결 요청 실패: ${e.message}" }
        latch.await(timeoutMs + 2_000, TimeUnit.MILLISECONDS)
        return why
    }

    fun release() {
        cb?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        cb = null; network = null
    }

    private fun open(path: String, timeoutMs: Int): HttpURLConnection {
        val n = network ?: throw RuntimeException("이어폰 와이파이에 연결돼 있지 않아요")
        val c = n.openConnection(URL(EarCam.url(path))) as HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs; c.useCaches = false
        return c
    }

    /** 글 받기 → (응답 번호, 글). 실패는 (-1, 이유) */
    fun getText(path: String, timeoutMs: Int = 6000): Pair<Int, String> = try {
        val c = open(path, timeoutMs)
        val code = c.responseCode
        val t = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        c.disconnect(); code to t
    } catch (e: Exception) { -1 to (e.message ?: e.javaClass.simpleName) }

    /** 파일 받기: 임시 파일에 받은 뒤 다 받으면 이름을 바꾼다 */
    fun download(path: String, dest: File, onBytes: (Long) -> Unit = {}): Long {
        val tmp = File(dest.parentFile, dest.name + ".part")
        val c = open(path, 20_000)
        try {
            val code = c.responseCode
            if (code !in 200..299) throw RuntimeException("응답 $code")
            var total = 0L
            c.inputStream.use { inp -> tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) { val r = inp.read(buf); if (r < 0) break; out.write(buf, 0, r); total += r; onBytes(total) }
            } }
            if (total == 0L) throw RuntimeException("빈 파일")
            if (!tmp.renameTo(dest)) throw RuntimeException("저장 실패")
            return total
        } catch (e: Exception) { tmp.delete(); throw e } finally { c.disconnect() }
    }
}
