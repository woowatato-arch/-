package com.siwhan.earphone

import io.github.jaredmdobson.concentus.OpusDecoder
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 이어폰 마이크 음성(Opus, 16kHz 모노, 20ms 조각)을 WAV로 저장한다.
 * v0.4: 폰 내장 디코더(MediaCodec) → 잡음이 심하고 소리가 깨짐 (사용자 확인, 2026-12-19)
 * v0.5: libopus를 자바로 옮긴 Concentus로 교체 (PC libopus 복원에서 "앞에 보이는 게 뭐야?"가 들린 것과 같은 방식)
 *       비교용으로 원본 Opus 조각도 함께 저장한다 (.opus.bin: [길이 2바이트][조각]…)
 */
object OpusWav {

    class Result(val file: File, val sampleRate: Int, val seconds: Double, val errors: Int, val peak: Int, val rms: Int)

    private const val SR = 16000

    /** 저장된 WAV의 최대 크기와 길이(초) — 엔진 비교에서 말한 녹음 고르기용 */
    fun peakOf(f: File): Pair<Int, Double> = try {
        val b = f.readBytes(); var peak = 0
        var i = 44
        while (i + 1 < b.size) { val v = kotlin.math.abs(((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xFF)).toShort().toInt()); if (v > peak) peak = v; i += 2 }
        peak to ((b.size - 44).coerceAtLeast(0) / 2.0 / 16000)
    } catch (_: Exception) { 0 to 0.0 }

    fun decodeToWav(packets: List<ByteArray>, out: File): Result {
        // 비교용 원본 저장
        DataOutputStream(File(out.parentFile, out.nameWithoutExtension + ".opus.bin").outputStream()).use { o ->
            packets.forEach { o.writeShort(it.size); o.write(it) }
        }
        val dec = OpusDecoder(SR, 1)
        val frame = ShortArray(SR * 120 / 1000)   // 최대 120ms
        val pcm = ArrayList<Short>(packets.size * 320)
        var errors = 0
        for (p in packets) {
            try {
                val n = dec.decode(p, 0, p.size, frame, 0, frame.size, false)
                for (k in 0 until n) pcm.add(frame[k])
            } catch (e: Exception) {
                errors++
                for (k in 0 until SR / 50) pcm.add(0)   // 20ms 무음으로 채움
            }
        }
        // 소리 키우기: 가장 큰 소리가 30000이 되도록 (최대 6배)
        val rawPeak = pcm.maxOfOrNull { kotlin.math.abs(it.toInt()) } ?: 0
        val gain = if (rawPeak > 0) minOf(6.0, 30000.0 / rawPeak) else 1.0
        val bytes = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        var peak = 0; var sq = 0.0
        pcm.forEach { val v = (it * gain).toInt().coerceIn(-32767, 32767); bytes.putShort(v.toShort()); val a = kotlin.math.abs(v); if (a > peak) peak = a; sq += a.toDouble() * a }
        writeWav(out, bytes.array(), SR, 1)
        val rms = if (pcm.isEmpty()) 0 else kotlin.math.sqrt(sq / pcm.size).toInt()
        return Result(out, SR, pcm.size.toDouble() / SR, errors, peak, rms)
    }

    private fun writeWav(f: File, pcm: ByteArray, rate: Int, ch: Int) {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt(36 + pcm.size); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(ch.toShort()); h.putInt(rate)
        h.putInt(rate * ch * 2); h.putShort((ch * 2).toShort()); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(pcm.size)
        f.outputStream().use { it.write(h.array()); it.write(pcm) }
    }
}
