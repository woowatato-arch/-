package com.siwhan.daebon

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/** 영상 파일에서 소리만 옮겨 담는다. 다시 압축하지 않으므로 음질이 그대로다. */
object AudioPull {
    class Job { @Volatile var stop = false }
    /** 성공이면 file 이 있고, 실패면 why: none(소리 없음) kind(형식) space(공간) read(읽기) stop(멈춤) */
    class Result(val file: File?, val ext: String, val fileType: String, val sec: Double, val mime: String, val why: String)

    private fun fail(why: String, mime: String = "") = Result(null, "", "", 0.0, mime, why)

    fun pull(c: Context, uri: Uri, dir: File, job: Job, progress: (Int) -> Unit): Result {
        val ex = MediaExtractor()
        var mux: MediaMuxer? = null
        var raw: FileOutputStream? = null
        var mime = ""
        var out: File? = null
        var done = false
        try {
            dir.deleteRecursively(); dir.mkdirs()
            ex.setDataSource(c, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return fail("none")
            val fmt = ex.getTrackFormat(track)
            mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
            val (ext, type, box) = when {
                mime == MediaFormat.MIMETYPE_AUDIO_AAC -> Triple("m4a", "audio/mp4", MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                mime == MediaFormat.MIMETYPE_AUDIO_AMR_NB || mime == MediaFormat.MIMETYPE_AUDIO_AMR_WB -> Triple("3gp", "audio/3gpp", MediaMuxer.OutputFormat.MUXER_OUTPUT_3GPP)
                mime == MediaFormat.MIMETYPE_AUDIO_OPUS && Build.VERSION.SDK_INT >= 29 -> Triple("ogg", "audio/ogg", MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
                mime == MediaFormat.MIMETYPE_AUDIO_MPEG -> Triple("mp3", "audio/mpeg", -1)
                else -> return fail("kind", mime)
            }
            val f = File(dir, "audio.$ext"); out = f
            var to = -1
            if (box >= 0) mux = MediaMuxer(f.path, box).also { to = it.addTrack(fmt); it.start() } else raw = FileOutputStream(f)
            ex.selectTrack(track)
            val total = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            val max = if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
            val buf = ByteBuffer.allocate(maxOf(max, 1 shl 20))
            val info = MediaCodec.BufferInfo()
            var last = -1L; var pct = 0; var n = 0
            while (true) {
                if (job.stop) return fail("stop", mime)
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                val t = ex.sampleTime
                if (t >= 0 && t > last && size > 0) {
                    if (mux != null) { info.set(0, size, t, MediaCodec.BUFFER_FLAG_KEY_FRAME); mux.writeSampleData(to, buf, info) }
                    else raw!!.write(buf.array(), 0, size)
                    last = t; n++
                    if (total > 0) { val p = (t * 100 / total).toInt().coerceIn(0, 99); if (p != pct) { pct = p; progress(p) } }
                }
                ex.advance()
            }
            if (n == 0) return fail("none", mime)
            mux?.stop(); mux?.release(); mux = null
            raw?.close(); raw = null
            done = true
            return Result(f, ext, type, maxOf(total, last) / 1e6, mime, "")
        } catch (e: Exception) {
            return fail(if (dir.usableSpace < 20L shl 20) "space" else "read", mime)
        } finally {
            ex.release()
            try { mux?.release() } catch (e: Exception) { }
            try { raw?.close() } catch (e: Exception) { }
            if (!done) out?.delete()
        }
    }
}
