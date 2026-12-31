package com.siwhan.daebon

import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PhoneTest {
    /** 앱을 켜서 화면이 뜨고, 대본 저장과 지우기가 되는지 */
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
            assertEquals("true", js("Droid.noteSave('t1','{\"id\":\"t1\",\"at\":1}')&&Droid.notes().includes('t1')&&Droid.noteDelete('t1')"))
            assertTrue(js("Droid.info()").contains("0.4"))
        }
    }
}
