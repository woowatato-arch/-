package com.siwhan.earphone

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 통역 엔진 3 (v0.8): 휴대폰 음성인식(Google 등)으로 녹음 파일을 받아쓴다.
 * Android 13+의 EXTRA_AUDIO_SOURCE로 WAV의 PCM을 넘긴다. 작업 스레드에서 호출 (인식기는 메인 스레드에서 돎).
 */
class PhoneStt(ctx: Context) {
    private val app = ctx.applicationContext
    private val main = Handler(Looper.getMainLooper())

    class Result(val text: String, val confidence: Float, val error: String?)

    fun available(): Boolean = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isRecognitionAvailable(app)

    /** lang 예: "ko-KR", "zh-CN" */
    fun recognize(wav: File, lang: String, timeoutSec: Long = 15): Result {
        if (Build.VERSION.SDK_INT < 33) return Result("", -1f, "Android 13 이상 필요")
        val pcm = File(app.cacheDir, "stt_${lang}.pcm")
        val all = wav.readBytes()
        pcm.writeBytes(if (all.size > 44) all.copyOfRange(44, all.size) else ByteArray(0))
        val rate = if (all.size > 28) (all[24].toInt() and 0xFF) or ((all[25].toInt() and 0xFF) shl 8) or ((all[26].toInt() and 0xFF) shl 16) else 16000
        val latch = CountDownLatch(1)
        var out = Result("", -1f, "시간 초과")
        var rec: SpeechRecognizer? = null
        val pfd = ParcelFileDescriptor.open(pcm, ParcelFileDescriptor.MODE_READ_ONLY)
        main.post {
            try {
                val r = SpeechRecognizer.createSpeechRecognizer(app); rec = r
                r.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(b: Bundle?) {
                        val list = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val conf = b?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                        out = Result(list?.firstOrNull() ?: "", conf?.firstOrNull() ?: -1f, null); latch.countDown()
                    }
                    override fun onError(e: Int) { out = Result("", -1f, "인식 오류 $e" + when (e) { 9 -> " 마이크 권한 필요"; 7 -> " 말소리 못 찾음"; 6 -> " 말소리 없음"; 2, 1 -> " 인터넷 문제"; 5 -> " 이 폰의 음성인식이 파일 입력을 지원 안 함"; else -> "" }); latch.countDown() }
                    override fun onReadyForSpeech(p: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(v: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(b: Bundle?) {}
                    override fun onEvent(t: Int, b: Bundle?) {}
                })
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pfd)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, rate)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                r.startListening(i)
            } catch (e: Exception) { out = Result("", -1f, "${e.javaClass.simpleName} ${e.message}"); latch.countDown() }
        }
        latch.await(timeoutSec, TimeUnit.SECONDS)
        main.post { try { rec?.destroy() } catch (_: Exception) {} }
        try { pfd.close() } catch (_: Exception) {}
        return out
    }
}
