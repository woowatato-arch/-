package com.siwhan.daebon

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PhoneTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val c = ins.targetContext

    private fun run(name: String, job: AudioPull.Job = AudioPull.Job()): AudioPull.Result {
        val f = File(c.cacheDir, name)
        ins.context.assets.open(name).use { i -> f.outputStream().use { i.copyTo(it) } }
        return AudioPull.pull(c, Uri.fromFile(f), File(c.cacheDir, "audio"), job) { }
    }
    /** 꺼낸 파일을 다시 열어 소리만 있고 길이가 맞는지 본다 */
    private fun check(r: AudioPull.Result, ext: String) {
        assertEquals("", r.why); assertEquals(ext, r.ext)
        val ex = MediaExtractor(); ex.setDataSource(r.file!!.path)
        assertEquals(1, ex.trackCount)
        val f = ex.getTrackFormat(0)
        assertTrue(f.getString(MediaFormat.KEY_MIME)!!.startsWith("audio/"))
        ex.selectTrack(0); var last = 0L; var n = 0
        while (ex.sampleTime >= 0) { last = ex.sampleTime; n++; ex.advance() }
        assertTrue("길이 $last", last in 2_700_000L..3_200_000L); assertTrue(n > 50)
        ex.release()
    }
    @Test fun aac() = check(run("aac.mp4"), "m4a")
    @Test fun mp3() = check(run("mp3.mkv"), "mp3")
    @Test fun opus() = check(run("opus.webm"), "ogg")
    @Test fun silent() = assertEquals("none", run("silent.mp4").why)
    @Test fun broken() {
        val f = File(c.cacheDir, "x.mp4"); f.writeText("영상 아님")
        assertEquals("read", AudioPull.pull(c, Uri.fromFile(f), File(c.cacheDir, "audio"), AudioPull.Job()) { }.why)
    }
    @Test fun stop() = assertEquals("stop", run("aac.mp4", AudioPull.Job().apply { stop = true }).why)

    /** 앱을 켜서 화면이 뜨고, 저장과 대본/음성 고르기가 되는지 */
    @Test fun screen() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            fun js(code: String): String {
                val l = CountDownLatch(1); var out = ""
                s.onActivity { a -> (a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as WebView).evaluateJavascript(code) { out = it; l.countDown() } }
                l.await(10, TimeUnit.SECONDS); return out
            }
            var t = ""
            for (i in 0 until 40) { t = js("(document.querySelector('.ask')||{}).textContent"); if (t.contains("영상")) break; Thread.sleep(500) }
            assertTrue(t, t.contains("대본"))
            assertTrue(js("setKind('audio');document.querySelector('.ask').textContent").contains("음성"))
            assertEquals("true", js("Droid.noteSave('t1','{\"id\":\"t1\",\"at\":1}')&&Droid.notes().includes('t1')&&Droid.noteDelete('t1')"))
            assertEquals("\"function\"", js("typeof Droid.openMusic"))
            assertTrue(js("Droid.info()").contains("0.3"))
        }
    }
}
