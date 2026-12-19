package com.siwhan.glasses

import android.media.MediaCodec
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 안경 마이크 음성(Opus, 16kHz 모노, 20ms 조각)을 안드로이드 내장 디코더로 PCM으로 풀어 WAV로 저장한다.
 * 2026-12-19 기록 분석에서 같은 방식(PC의 libopus)으로 "앞에 보이는 게 뭐야?"가 들리는 것을 확인했다.
 */
object OpusWav {

    class Result(val file: File, val sampleRate: Int, val seconds: Double, val errors: Int)

    fun decodeToWav(packets: List<ByteArray>, out: File): Result {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, 16000, 1)
        // OpusHead: 버전1, 1채널, pre-skip 0, 원래 16000Hz, gain 0, 매핑 0
        val head = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("OpusHead".toByteArray()); put(1); put(1); putShort(0); putInt(16000); putShort(0); put(0)
        }.array()
        fmt.setByteBuffer("csd-0", ByteBuffer.wrap(head))
        fmt.setByteBuffer("csd-1", ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(0).flip() as ByteBuffer)
        fmt.setByteBuffer("csd-2", ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(80_000_000L).flip() as ByteBuffer)

        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        codec.configure(fmt, null, null, 0)
        codec.start()
        val pcm = ByteArrayOutputStream()
        var rate = 48000
        var channels = 1
        val info = MediaCodec.BufferInfo()
        var i = 0
        var inputDone = false
        var errors = 0
        var idle = 0
        try {
            while (true) {
                if (!inputDone) {
                    val ix = codec.dequeueInputBuffer(5000)
                    if (ix >= 0) {
                        val buf = codec.getInputBuffer(ix)!!
                        buf.clear()
                        if (i < packets.size) {
                            buf.put(packets[i])
                            codec.queueInputBuffer(ix, 0, packets[i].size, i * 20_000L, 0)
                            i++
                        } else {
                            codec.queueInputBuffer(ix, 0, 0, i * 20_000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        }
                    }
                }
                val ox = codec.dequeueOutputBuffer(info, 5000)
                when {
                    ox >= 0 -> {
                        idle = 0
                        if (info.size > 0) {
                            val ob = codec.getOutputBuffer(ox)!!
                            val arr = ByteArray(info.size); ob.position(info.offset); ob.get(arr); pcm.write(arr)
                        }
                        codec.releaseOutputBuffer(ox, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                    ox == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    else -> if (inputDone && ++idle > 400) { errors++; break }   // 2초 동안 출력 없음
                }
            }
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
        }
        val data = pcm.toByteArray()
        writeWav(out, data, rate, channels)
        return Result(out, rate, data.size / 2.0 / channels / rate, errors)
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
