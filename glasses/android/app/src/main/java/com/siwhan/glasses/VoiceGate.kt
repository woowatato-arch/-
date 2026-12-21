package com.siwhan.glasses

import io.github.jaredmdobson.concentus.OpusDecoder

/**
 * 말소리 감지(VAD). 음성 조각(20ms)이 올 때마다 바로 풀어서 소리 크기를 본다.
 * 닥또리 M88 사례의 기본값: 말 끝 무음 1.2초, 첫 말 기다림 5초, 최대 30초.
 * 소리 크기 기준은 2026-12-19 기록에서 잰 값(조용할 때 약 500, 말할 때 4,000 이상)을 바탕으로 한다.
 */
class VoiceGate(
    private val endSilenceMs: Int = 900,
    private val firstSpeechMs: Int = 5000,
    private val maxMs: Int = 30000,
    private val minLoud: Double = 1200.0,   // 휴대폰 마이크는 소리가 작게 들어와 더 낮게 (v0.19)
) {
    enum class Result { CONTINUE, END_SPOKE, END_NO_SPEECH, END_MAX }

    private val dec = OpusDecoder(16000, 1)
    private val pcm = ShortArray(1920)
    private var frames = 0
    private var noise = -1.0
    private var smooth = 0.0
    private var spoke = false
    private var lastLoud = 0
    private var run = 0
    var speechFrames = 0; private set
    var peakRms = 0; private set

    /** 조각 하나 넣기. 반환값이 END_* 이면 이번 말이 끝난 것 */
    fun push(packet: ByteArray): Result {
        frames++
        val n = try { dec.decode(packet, 0, packet.size, pcm, 0, pcm.size, false) } catch (_: Exception) { 0 }
        return pushPcm(pcm, n, counted = true)
    }

    /** 휴대폰 마이크용 (v0.19): 20ms(320개) PCM 조각을 바로 넣는다 */
    fun pushPcm(buf: ShortArray, n: Int, counted: Boolean = false): Result {
        if (!counted) frames++
        var sq = 0.0
        for (i in 0 until n) sq += buf[i].toDouble() * buf[i]
        val rms = if (n > 0) Math.sqrt(sq / n) else 0.0
        smooth = if (frames == 1) rms else smooth * 0.6 + rms * 0.4
        if (rms.toInt() > peakRms) peakRms = rms.toInt()
        // 배경 소음: 처음 0.3초로 시작, 이후엔 조용한 쪽으로만 천천히 따라감
        noise = when {
            noise < 0 -> rms
            frames <= 15 -> (noise * (frames - 1) + rms) / frames
            smooth < noise -> noise * 0.9 + smooth * 0.1
            else -> noise * 0.995 + smooth * 0.005
        }
        val threshold = maxOf(noise * 2.8, minLoud)
        // 처음 0.3초(버튼 효과음)는 무시, 0.12초 넘게 계속 클 때만 말로 본다
        val loud = frames > 15 && smooth > threshold
        run = if (loud) run + 1 else 0
        if (run >= 6) spoke = true
        if (spoke && loud) { lastLoud = frames; speechFrames++ }
        val ms = frames * 20
        return when {
            ms >= maxMs -> Result.END_MAX
            spoke && (frames - lastLoud) * 20 >= endSilenceMs -> Result.END_SPOKE
            !spoke && ms >= firstSpeechMs -> Result.END_NO_SPEECH
            else -> Result.CONTINUE
        }
    }
}
