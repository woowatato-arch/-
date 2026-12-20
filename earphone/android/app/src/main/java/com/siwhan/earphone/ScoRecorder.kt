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
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    @Volatile private var stopFlag = false
    @Volatile var running = false
        private set

    fun cancel() { stopFlag = true }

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
                onState("🎤 듣고 있어요… (통화 마이크)")
                val frame = ShortArray(rate / 50)             // 20ms
                val pcm = java.io.ByteArrayOutputStream()
                var t = 0; var spoke = false; var quiet = 0
                while (!stopFlag && t < 20_000) {
                    val n = rec.read(frame, 0, frame.size)
                    if (n <= 0) break
                    var sum = 0.0
                    for (i in 0 until n) { val v = frame[i].toInt(); sum += v * v; pcm.write(v and 0xFF); pcm.write((v shr 8) and 0xFF) }
                    val rms = sqrt(sum / n)
                    t += 20
                    if (rms > 700) { spoke = true; quiet = 0 } else quiet += 20
                    if (!spoke && t >= 5_000) { onDone(null, "5초 동안 말소리가 없어 취소했어요"); return@Thread }
                    if (spoke && quiet >= endMs) break
                }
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

    /** 통화 마이크(SCO) 켜기. 3초 안에 켜지면 true */
    @Suppress("DEPRECATION")
    private fun scoOn(): Boolean {
        if (Build.VERSION.SDK_INT >= 31) {
            val dev = am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO } ?: return false
            if (!am.setCommunicationDevice(dev)) return false
            repeat(30) { if (am.communicationDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) { Thread.sleep(300); return true }; Thread.sleep(100) }
            return false
        }
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        am.startBluetoothSco(); am.isBluetoothScoOn = true
        repeat(30) { if (am.isBluetoothScoOn) { Thread.sleep(300); return true }; Thread.sleep(100) }
        return false
    }

    @Suppress("DEPRECATION")
    private fun scoOff() {
        try {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else { am.isBluetoothScoOn = false; am.stopBluetoothSco(); am.mode = AudioManager.MODE_NORMAL }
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
