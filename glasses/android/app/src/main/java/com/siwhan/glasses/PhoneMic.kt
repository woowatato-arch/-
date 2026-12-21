package com.siwhan.glasses

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.File
import java.io.RandomAccessFile

/**
 * 휴대폰 마이크로 통역 듣기 (v0.19): 텔레비전·영화 소리처럼 안경 마이크가 잘 못 잡는 소리용.
 * 말소리가 있으면 말이 끝날 때(또는 10초마다) 한 조각으로 끊어 WAV로 넘긴다. 말소리 없는 조각은 버린다.
 */
class PhoneMic(private val dir: File, private val endSilenceMs: Int, private val onChunk: (File, Double) -> Unit, private val onLog: (String) -> Unit) {
    @Volatile private var running = false
    private var th: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        running = true
        th = Thread {
            val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = try { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400)) }
                      catch (e: Exception) { onLog("휴대폰 마이크를 열 수 없어요: ${e.message}"); running = false; return@Thread }
            if (rec.state != AudioRecord.STATE_INITIALIZED) { onLog("휴대폰 마이크를 열 수 없어요 (권한 확인)"); running = false; return@Thread }
            rec.startRecording(); onLog("📱 휴대폰 마이크로 듣는 중")
            val frame = ShortArray(320)
            var gate = VoiceGate(endSilenceMs = endSilenceMs, firstSpeechMs = Int.MAX_VALUE, maxMs = 10000, minLoud = 500.0)
            var pcm = java.io.ByteArrayOutputStream()
            var n = 0
            try {
                while (running) {
                    val r = rec.read(frame, 0, frame.size)
                    if (r <= 0) continue
                    for (i in 0 until r) { val v = frame[i].toInt(); pcm.write(v and 0xFF); pcm.write((v shr 8) and 0xFF) }
                    val res = gate.pushPcm(frame, r)
                    if (res == VoiceGate.Result.END_SPOKE || res == VoiceGate.Result.END_MAX) {
                        if (gate.speechFrames >= 8) {
                            val f = File(dir, "phone_${System.currentTimeMillis()}.wav")
                            writeWav(f, pcm.toByteArray()); onChunk(f, pcm.size() / 32000.0); n++
                        }
                        gate = VoiceGate(endSilenceMs = endSilenceMs, firstSpeechMs = Int.MAX_VALUE, maxMs = 10000, minLoud = 500.0)
                        pcm = java.io.ByteArrayOutputStream()
                    }
                }
            } finally { runCatching { rec.stop() }; rec.release(); onLog("📱 휴대폰 마이크 끔 (보낸 조각 ${n}개)") }
        }.apply { start() }
    }

    fun stop() { running = false }
    val isRunning get() = running

    companion object {
        fun writeWav(f: File, data: ByteArray) {
            RandomAccessFile(f, "rw").use { w ->
                w.setLength(0)
                fun i32(v: Int) { w.write(v and 0xFF); w.write((v shr 8) and 0xFF); w.write((v shr 16) and 0xFF); w.write((v shr 24) and 0xFF) }
                fun i16(v: Int) { w.write(v and 0xFF); w.write((v shr 8) and 0xFF) }
                w.writeBytes("RIFF"); i32(36 + data.size); w.writeBytes("WAVEfmt "); i32(16); i16(1); i16(1); i32(16000); i32(32000); i16(2); i16(16)
                w.writeBytes("data"); i32(data.size); w.write(data)
            }
        }
    }
}
