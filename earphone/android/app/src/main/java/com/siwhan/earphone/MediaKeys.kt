package com.siwhan.earphone

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.view.KeyEvent

/**
 * 이어폰 터치(미디어 버튼)가 이 앱으로 오는지 기록한다.
 * 안드로이드는 '마지막으로 소리를 낸 앱'에 미디어 버튼을 보내므로,
 * 켤 때 아주 짧은 무음을 재생해 이 앱이 받는 쪽이 되게 한다.
 * 다른 앱에서 음악이 나오기 시작하면 신호는 그 앱으로 간다(정상).
 */
class MediaKeys(private val ctx: Context, private val log: LogBook) {
    private var session: MediaSession? = null
    val on get() = session != null

    fun start() {
        if (session != null) return
        val s = MediaSession(ctx, "earphone-touch")
        s.setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(i: Intent): Boolean {
                @Suppress("DEPRECATION")
                val e = i.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
                val act = if (e.action == KeyEvent.ACTION_DOWN) "누름" else "뗌"
                log.note("🎵 미디어 버튼 ${KeyEvent.keyCodeToString(e.keyCode)} ($act, 반복 ${e.repeatCount})")
                return true
            }
        })
        s.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
        s.isActive = true
        session = s
        playSilence()
        log.note("🎵 터치 듣기 켬 — 다른 앱에서 음악이 나오면 터치 신호는 그 앱으로 가요(정상)")
    }

    fun stop() {
        session?.let { it.isActive = false; it.release() } ?: return
        session = null
        log.note("🎵 터치 듣기 끔")
    }

    /** 0.3초 무음: 이 앱을 '마지막으로 소리 낸 앱'으로 만든다 */
    private fun playSilence() {
        try {
            val rate = 16000; val n = rate * 3 / 10
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build()
            t.write(ShortArray(n), 0, n)
            t.play()
            Thread { Thread.sleep(600); try { t.release() } catch (_: Exception) {} }.start()
        } catch (e: Exception) { log.note("무음 재생 실패: ${e.message}") }
    }
}
