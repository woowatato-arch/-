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
    private val tokens = HashMap<String, Int>()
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
            maxActivePaths = 8,
            hotwordsScore = 2.0f,
        ))
        spk = SpeakerEmbeddingExtractor(am, SpeakerEmbeddingExtractorConfig(model = "spk.onnx", numThreads = 1))
        loadTokens(ctx)
        ready = true
        return true
    }

    @Synchronized
    fun loadTokens(ctx: Context) {
        if (tokens.isNotEmpty()) return
        ctx.assets.open("asr/tokens.txt").bufferedReader().useLines { ls ->
            ls.forEach { l ->
                val k = l.substringBeforeLast(' '); val id = l.substringAfterLast(' ').toIntOrNull() ?: 9999
                if (k.isNotEmpty()) tokens[k] = id
            }
        }
    }

    /** 고르기 쉬운 이름 후보 */
    val CANDIDATES = listOf("하이피클", "짱구야", "하이추추", "피클아", "헤이피클", "자비스", "비서야", "도우미야",
        "친구야", "오케이짱구", "똘똘아", "반디야", "코코야", "하이코코", "짱구짱구")

    /**
     * 예상 인식 점수 (0~99): 모델이 자주 본 글자 조각인지, 음절 수(3~4가 좋음),
     * 또렷한 소리(ㅊㅋㅌㅍ·된소리)가 있는지로 매긴다. 실제 인식률은 '직접 시험'으로 잰다.
     */
    fun nameScore(ctx: Context, name: String): Int {
        loadTokens(ctx)
        val w = Match.norm(name)
        if (w.isEmpty()) return 0
        val pieces = phrase(name) ?: return 10
        val ids = pieces.split(" ").map { tokens[it] ?: 5000 }
        var s = 55
        s += when (w.length) { 1 -> -30; 2 -> -8; 3 -> 15; 4 -> 14; 5 -> 6; else -> -5 }
        val avg = ids.average()
        s += when { avg < 300 -> 14; avg < 1000 -> 9; avg < 2500 -> 4; else -> 0 }
        if (ids.size < w.length) s += 4
        if (Match.jamo(w).any { it in "ㅊㅋㅌㅍㄲㄸㅃㅆㅉ" }) s += 6
        if (w.toSet().size < w.length) s -= 2
        return s.coerceIn(5, 99)
    }

    fun newVad(ctx: Context) = Vad(ctx.assets, VadModelConfig(
        sileroVadModelConfig = SileroVadModelConfig(
            model = "silero_vad.onnx", threshold = 0.35f,
            minSilenceDuration = 0.6f, minSpeechDuration = 0.2f,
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
                if (tokens.containsKey(piece)) { hit = piece; len = l; break }
            }
            if (hit == null) {
                if (first && tokens.containsKey("▁")) { out.add("▁"); first = false; continue }
                return null
            }
            out.add(hit); i += len; first = false
        }
        return out
    }

    fun phrase(text: String): String? {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val parts = words.map { tokenize(it) ?: return null }
        return parts.flatten().joinToString(" ")
    }

    /** 지정이름·명령을 핫워드로: 이 말들은 비슷하게만 들려도 그 글자로 알아듣는다 */
    /** inCall: 통화 중일 때만 '끊어'·'스피커' 말을 더 잘 듣게 한다 (평소엔 이름 뒤에 없는 말이 붙어 들리는 것을 막음) */
    fun hotwords(name: String, callWord: String, cmdMode: Boolean = false, inCall: Boolean = false): String {
        val lines = mutableListOf<String>()
        val c = if (cmdMode) 3.5 else 2.0
        phrase(name)?.let { lines += "$it :3.0" }
        phrase("$name $callWord")?.let { lines += "$it :3.0" }
        phrase(callWord)?.let { lines += "$it :$c" }
        phrase("$name 스피커로 $callWord")?.let { lines += "$it :2.0" }
        if (cmdMode) phrase("스피커로 $callWord")?.let { lines += "$it :2.5" }
        phrase("$name 내비")?.let { lines += "$it :2.5" }
        if (cmdMode) phrase("내비")?.let { lines += "$it :3.0" }
        return lines.joinToString("/")
    }

    /** 목적지를 물을 때 "취소"만 골라 듣는 핫워드 */
    fun cancelWords(): String = listOf("취소", "취소해").mapNotNull { t -> phrase(t)?.let { "$it :3.0" } }.joinToString("/")

    /** 끄는 말("분홍이 실행해줘")을 들을 때 쓰는 핫워드 (2026-12-24 시험: 휴대폰 10/10, 이어폰 흉내 9/10, 다른 말 64개 중 잘못 들음 0) */
    fun offWords(name: String, callWord: String): String =
        (listOf(hotwords(name, callWord, true)) + listOf("분홍이" to 3.0, "분홍이 실행해줘" to 2.5, "초록이 실행해줘" to 2.5,
            "노랑이" to 3.0, "주황이" to 3.0, "피클과 통화해줘" to 2.5, "피클한테 전화해줘" to 2.5, "피클스피커한테 전화해줘" to 2.5, "네비게이션 켜줘" to 2.5)
            .mapNotNull { (t, s) -> phrase(t)?.let { "$it :$s" } }).filter { it.isNotEmpty() }.joinToString("/")

    /** 소리 크기(dBFS, 0이 최대) */
    fun levelDb(x: FloatArray): Double {
        var sum = 0.0
        for (v in x) sum += v * v
        val rms = kotlin.math.sqrt(sum / maxOf(x.size, 1))
        return 20 * kotlin.math.log10(maxOf(rms, 1e-6))
    }

    /** 작은 목소리도 모델이 잘 듣도록 크기를 맞춘다 (평균 -20dBFS, 최대 30배) */
    fun normalize(x: FloatArray): FloatArray {
        var sum = 0.0; var peak = 0f
        for (v in x) { sum += v * v; peak = maxOf(peak, kotlin.math.abs(v)) }
        val rms = kotlin.math.sqrt(sum / maxOf(x.size, 1)).toFloat()
        if (rms < 1e-5f) return x
        var g = 0.1f / rms
        g = minOf(g, 60f, 0.95f / maxOf(peak, 1e-5f))
        return FloatArray(x.size) { (x[it] * g).coerceIn(-1f, 1f) }
    }

    private fun decode(samples: FloatArray, hot: String): String {
        val r = rec ?: return ""
        val s = r.createStream(hot)
        s.acceptWaveform(FloatArray(RATE / 5), RATE)   // 앞에 0.2초 조용함
        s.acceptWaveform(samples, RATE)
        s.acceptWaveform(FloatArray(RATE), RATE)       // 끝에 1초 조용함 (마지막 글자까지)
        s.inputFinished()
        while (r.isReady(s)) r.decode(s)
        val t = r.getResult(s).text
        s.release()
        return t.trim()
    }

    fun recognize(samples: FloatArray, hot: String): String {
        val x = normalize(samples)
        val narrow = highDb(x) < NARROW_DB
        var t = decode(if (narrow) hiss(x) else x, hot)
        // 아무 말도 못 들었으면 고른 잡음을 섞어 한 번 더 (너무 깨끗해서 비는 경우가 있다)
        if (t.isEmpty() && !narrow && samples.size < RATE * 3) t = decode(hiss(x), hot)
        // 혹시 이름 가중치 때문에 비면 가중치 없이 한 번 더
        return if (t.isEmpty() && hot.isNotEmpty()) decode(x, "") else t
    }

    /**
     * 이어폰용: 이름이 안 들렸으면 소리를 조금 바꿔 두 번 더 듣는다 (잡음 섞기 → 높은 소리 살리기).
     * 이어폰은 높은 소리가 약해 "하이피클 전화해"에서 앞의 이름을 자주 놓친다
     * (2026-12-24 시험: 한 번만 들으면 27/40, 세 번 들으면 36/40. 다른 말을 이름으로 의심한 수는 2/24로 같음)
     */
    fun recognizeName(samples: FloatArray, hot: String, isName: (String) -> Boolean): String {
        val first = recognize(samples, hot)
        if (first.isNotEmpty() && isName(first)) return first
        val x = normalize(samples)
        decode(hiss(x), hot).let { if (it.isNotEmpty() && isName(it)) return it }
        val b = FloatArray(x.size) { if (it == 0) x[0] else x[it] - 0.6f * x[it - 1] }
        decode(hiss(normalize(b)), hot).let { if (it.isNotEmpty() && isName(it)) return it }
        return first
    }

    // ---------- 좁은 소리(통화용 이어폰) ----------
    // 통화 방식 이어폰 중에는 4kHz 위를 잘라 보내는 것이 있다. 모델은 그런 소리를 배운 적이 없어 거의 빈칸을 낸다
    // (2026-12-24 같은 모델로 시험: 그대로 0/40 → 고른 잡음 -22dB를 섞으면 비슷하게 28/40, 원본은 34/40)
    private const val NARROW_DB = -46.0
    private val HIGH = arrayOf(   // 5.2kHz 고역 6차 버터워스
        doubleArrayOf(0.005451665, -0.01090333, 0.005451665, 0.48799229, 0.07489537),
        doubleArrayOf(1.0, -2.0, 1.0, 0.557031, 0.2269662),
        doubleArrayOf(1.0, -2.0, 1.0, 0.73783034, 0.62521098))
    /** 전체 소리에 비해 5.2kHz 위 소리가 얼마나 있는지(dB) */
    fun highDb(x: FloatArray): Double {
        val z = Array(3) { DoubleArray(2) }
        var hi = 0.0; var all = 1e-12
        for (v in x) {
            var s = v.toDouble(); all += s * s
            for (k in 0..2) { val c = HIGH[k]; val m = z[k]
                val y = c[0] * s + m[0]; m[0] = c[1] * s - c[3] * y + m[1]; m[1] = c[2] * s - c[4] * y; s = y }
            hi += s * s
        }
        return 10 * kotlin.math.log10(hi / all + 1e-12)
    }
    fun narrow(samples: FloatArray) = highDb(samples) < NARROW_DB
    /** 말소리보다 22dB 작은 고른 잡음을 섞는다 (늘 같은 잡음이라 결과가 흔들리지 않는다) */
    private fun hiss(x: FloatArray): FloatArray {
        var sum = 0.0; for (v in x) sum += v * v
        val g = kotlin.math.sqrt(sum / maxOf(x.size, 1)) * 0.0794
        val r = java.util.Random(7)
        return FloatArray(x.size) { (x[it] + r.nextGaussian() * g).toFloat().coerceIn(-1f, 1f) }
    }

    fun embed(samples: FloatArray): FloatArray? {
        val e = spk ?: return null
        val s = e.createStream()
        s.acceptWaveform(normalize(samples).let { if (highDb(it) < NARROW_DB) hiss(it) else it }, RATE)
        s.inputFinished()
        val v = if (e.isReady(s)) e.compute(s) else null
        s.release()
        return v
    }
}
