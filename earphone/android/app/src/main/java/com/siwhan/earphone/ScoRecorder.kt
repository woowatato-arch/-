package com.siwhan.earphone

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.sqrt

/**
 * 터치로 AI를 부를 때: 이어폰의 '통화용 블루투스 마이크'(HFP/SCO)로 녹음해 WAV로 저장.
 * (터치 때 이어폰 마이크를 BLE로 켜는 명령은 아직 확인되지 않아 통화 마이크를 쓴다.)
 * 말이 끝나고 endMs 조용하면 끝, 처음 5초 동안 말이 없으면 취소, 최대 20초.
 */
class ScoRecorder(ctx: Context) {
    private val app = ctx.applicationContext
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var oldMode = AudioManager.MODE_NORMAL
    @Volatile private var stopFlag = false
    @Volatile var running = false
        private set

    fun cancel() { stopFlag = true }
    /** 마지막 녹음 정보 (기록용): 길이·말소리 길이·최대 크기 */
    @Volatile var lastInfo = ""
    private fun info(d: SpeechDetector) = "녹음 ${d.t / 1000.0}초 · 말소리 ${d.loudMs / 1000.0}초 · 최대 크기 ${d.peak.toInt()}"

    @SuppressLint("MissingPermission")
    fun record(out: File, endMs: Int, onState: (String) -> Unit, onDone: (File?, String?) -> Unit) {
        if (running) return
        running = true; stopFlag = false
        Thread {
            var rec: AudioRecord? = null
            try {
                if (!scoOn()) { onDone(null, "통화 마이크를 켤 수 없어요 (이어폰이 휴대폰에 통화용으로도 연결됐는지 확인해 주세요)"); return@Thread }
                val rate = 16000
                val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                rec = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate / 5))
                if (rec.state != AudioRecord.STATE_INITIALIZED) { onDone(null, "녹음을 시작할 수 없어요 (마이크 권한 확인)"); return@Thread }
                rec.startRecording()
                onState("🎤 지금 말하세요 (통화 마이크)")
                val frame = ShortArray(rate / 50)             // 20ms
                val pcm = java.io.ByteArrayOutputStream()
                val det = SpeechDetector(endMs)
                var st = SpeechDetector.State.WAIT
                while (!stopFlag) {
                    val n = rec.read(frame, 0, frame.size)
                    if (n <= 0) break
                    var sum = 0.0
                    for (i in 0 until n) { val v = frame[i].toInt(); sum += v * v; pcm.write(v and 0xFF); pcm.write((v shr 8) and 0xFF) }
                    val rms = sqrt(sum / n)
                    st = det.push(rms, n * 1000 / rate)
                    if (st == SpeechDetector.State.NO_SPEECH) { lastInfo = info(det); onDone(null, "6초 동안 말소리가 없어 취소했어요"); return@Thread }
                    if (st == SpeechDetector.State.DONE || st == SpeechDetector.State.MAX) break
                }
                lastInfo = info(det)
                if (stopFlag) { onDone(null, "취소했어요"); return@Thread }
                writeWav(out, pcm.toByteArray(), rate)
                onDone(out, null)
            } catch (e: Exception) {
                onDone(null, "녹음 오류: ${e.javaClass.simpleName} ${e.message ?: ""}")
            } finally {
                try { rec?.stop() } catch (_: Exception) {}
                rec?.release()
                scoOff()
                running = false
            }
        }.start()
    }

    /**
     * 통화 마이크(SCO) 켜기 — 요청만 보고 판단하지 않고, 실제로 SCO 음성 연결이 됐다는
     * 시스템 알림(ACTION_SCO_AUDIO_STATE_UPDATED = CONNECTED)을 4초까지 기다린다 (리뷰 6).
     * 삼성 폰은 통화 모드(MODE_IN_COMMUNICATION)여야 SCO가 켜지는 경우가 있어 먼저 바꾼다.
     */
    @Suppress("DEPRECATION")
    private fun scoOn(): Boolean {
        val latch = java.util.concurrent.CountDownLatch(1)
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) {
                if (i.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1) == AudioManager.SCO_AUDIO_STATE_CONNECTED) latch.countDown()
            }
        }
        val f = android.content.IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_EXPORTED) else app.registerReceiver(r, f)
        try {
            oldMode = am.mode
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= 31) {
                val dev = am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO } ?: return false
                if (!am.setCommunicationDevice(dev)) return false
            } else {
                am.startBluetoothSco(); am.isBluetoothScoOn = true
            }
            if (!latch.await(4, java.util.concurrent.TimeUnit.SECONDS)) return false
            Thread.sleep(300)   // SCO가 켜질 때 나는 '딸깍' 소리 건너뛰기
            return true
        } finally {
            try { app.unregisterReceiver(r) } catch (_: Exception) {}
        }
    }

    @Suppress("DEPRECATION")
    private fun scoOff() {
        try {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else { am.isBluetoothScoOn = false; am.stopBluetoothSco() }
            am.mode = oldMode
        } catch (_: Exception) {}
    }

    private fun writeWav(f: File, pcm: ByteArray, rate: Int) {
        f.parentFile?.mkdirs()
        RandomAccessFile(f, "rw").use { r ->
            r.setLength(0)
            fun le32(v: Int) { r.write(v and 0xFF); r.write((v shr 8) and 0xFF); r.write((v shr 16) and 0xFF); r.write((v shr 24) and 0xFF) }
            fun le16(v: Int) { r.write(v and 0xFF); r.write((v shr 8) and 0xFF) }
            r.writeBytes("RIFF"); le32(36 + pcm.size); r.writeBytes("WAVEfmt "); le32(16); le16(1); le16(1)
            le32(rate); le32(rate * 2); le16(2); le16(16); r.writeBytes("data"); le32(pcm.size); r.write(pcm)
        }
    }
}
