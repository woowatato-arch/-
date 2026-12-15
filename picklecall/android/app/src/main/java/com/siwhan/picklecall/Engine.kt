package com.siwhan.picklecall

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig

/**
 * 음성 엔진 (sherpa-onnx, 무료·오프라인)
 * - Silero VAD: 사람 목소리 구간만 골라낸다 (음악·소음·기계음은 버림)
 * - 한국어 스트리밍 Zipformer(2024): 말 → 글자. 지정이름은 '핫워드'로 더 잘 듣게 가중치를 준다
 * - 3D-Speaker CAM++: 목소리 특징(성문)으로 내 목소리인지 확인
 */
object Engine {
    @Volatile var ready = false
    private var rec: OnlineRecognizer? = null
    private var spk: SpeakerEmbeddingExtractor? = null
    private val tokens = HashSet<String>()
    private const val RATE = 16000

    @Synchronized
    fun load(ctx: Context): Boolean {
        if (ready) return true
        val am = ctx.assets
        rec = OnlineRecognizer(am, OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "asr/encoder.int8.onnx",
                    decoder = "asr/decoder.onnx",
                    joiner = "asr/joiner.int8.onnx",
                ),
                tokens = "asr/tokens.txt",
                numThreads = 2,
                modelType = "zipformer",
                modelingUnit = "cjkchar",
            ),
            enableEndpoint = false,
            decodingMethod = "modified_beam_search",
            maxActivePaths = 4,
            hotwordsScore = 2.0f,
        ))
        spk = SpeakerEmbeddingExtractor(am, SpeakerEmbeddingExtractorConfig(model = "spk.onnx", numThreads = 1))
        am.open("asr/tokens.txt").bufferedReader().useLines { ls ->
            ls.forEach { l -> l.substringBeforeLast(' ').takeIf { it.isNotEmpty() }?.let { tokens.add(it) } }
        }
        ready = true
        return true
    }

    fun newVad(ctx: Context) = Vad(ctx.assets, VadModelConfig(
        sileroVadModelConfig = SileroVadModelConfig(
            model = "silero_vad.onnx", threshold = 0.5f,
            minSilenceDuration = 0.35f, minSpeechDuration = 0.2f,
            windowSize = 512, maxSpeechDuration = 8f,
        ),
        sampleRate = RATE, numThreads = 1,
    ))

    /** 단어를 모델 토큰으로 쪼갠다: 하이추추 → ▁하 이 추 추 */
    private fun tokenize(word: String): List<String>? {
        val out = mutableListOf<String>()
        var i = 0; var first = true
        while (i < word.length) {
            var hit: String? = null; var len = 0
            for (l in minOf(6, word.length - i) downTo 1) {
                val piece = (if (first) "▁" else "") + word.substring(i, i + l)
                if (piece in tokens) { hit = piece; len = l; break }
            }
            if (hit == null) {
                if (first && "▁" in tokens) { out.add("▁"); first = false; continue }
                return null
            }
            out.add(hit); i += len; first = false
        }
        return out
    }

    private fun phrase(text: String): String? {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val parts = words.map { tokenize(it) ?: return null }
        return parts.flatten().joinToString(" ")
    }

    /** 지정이름·명령을 핫워드로: 이 말들은 비슷하게만 들려도 그 글자로 알아듣는다 */
    fun hotwords(name: String, callWord: String): String {
        val lines = mutableListOf<String>()
        phrase(name)?.let { lines += "$it :2.5" }
        phrase("$name $callWord")?.let { lines += "$it :2.5" }
        phrase(callWord)?.let { lines += "$it :1.5" }
        return lines.joinToString("/")
    }

    fun recognize(samples: FloatArray, hot: String): String {
        val r = rec ?: return ""
        val s = r.createStream(hot)
        s.acceptWaveform(samples, RATE)
        s.acceptWaveform(FloatArray(RATE / 2), RATE)   // 끝에 0.5초 조용함
        s.inputFinished()
        while (r.isReady(s)) r.decode(s)
        val t = r.getResult(s).text
        s.release()
        return t.trim()
    }

    fun embed(samples: FloatArray): FloatArray? {
        val e = spk ?: return null
        val s = e.createStream()
        s.acceptWaveform(samples, RATE)
        s.inputFinished()
        val v = if (e.isReady(s)) e.compute(s) else null
        s.release()
        return v
    }
}
