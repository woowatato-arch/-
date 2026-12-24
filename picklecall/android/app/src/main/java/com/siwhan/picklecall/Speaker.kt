package com.siwhan.picklecall

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** 짧은 안내 말하기 (휴대폰에 들어 있는 음성 합성). 말이 끝나면 done 을 꼭 한 번 부른다 */
object Speaker {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var failed = false
    private var seq = 0
    private var curDone: (() -> Unit)? = null
    private var waiting: String? = null

    fun say(ctx: Context, text: String, done: () -> Unit) {
        val app = ctx.applicationContext
        main.post {
            val my = ++seq
            curDone = done
            // 음성 합성이 응답하지 않아도 대화가 멈추지 않게 (준비 3초 + 글자 길이)
            main.postDelayed({ end(my) }, 4000L + text.length * 260L)
            when {
                ready -> speak(text, my)
                failed -> end(my)
                else -> { waiting = text; if (tts == null) open(app) }
            }
        }
    }

    private fun open(app: Context) {
        tts = TextToSpeech(app) { st ->
            main.post {
                val t = tts
                if (st != TextToSpeech.SUCCESS || t == null) { failed = true; tts = null; end(seq); return@post }
                t.language = Locale.KOREAN
                t.setSpeechRate(1.08f)
                t.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { main.post { end(id?.toIntOrNull() ?: -1) } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { main.post { end(id?.toIntOrNull() ?: -1) } }
                })
                ready = true
                waiting?.let { speak(it, seq) }
                waiting = null
            }
        }
    }

    private fun speak(text: String, id: Int) {
        // 이어폰 마이크로 듣는 동안에는 통화용 소리로 내야 이어폰에서 들린다
        try {
            tts?.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(if (ListenService.earOn) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        } catch (_: Exception) {}
        val r = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id.toString())
        if (r != TextToSpeech.SUCCESS) end(id)
    }

    private fun end(id: Int) {
        if (id != seq) return
        val d = curDone ?: return
        curDone = null
        d()
    }

    fun close() = main.post {
        seq++; curDone = null; waiting = null; ready = false; failed = false
        try { tts?.shutdown() } catch (_: Exception) {}
        tts = null
    }.let { }
}
