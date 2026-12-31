package com.siwhan.speedkart

import android.content.pm.ActivityInfo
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
    /** 앱을 켜서 경기를 하고, 뒤로 가기·완주·메인 메뉴·기록 저장이 되는지 */
    @Test fun play() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            fun js(code: String): String {
                val l = CountDownLatch(1); var out = ""
                s.onActivity { a -> (a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as WebView).evaluateJavascript(code) { out = it; l.countDown() } }
                l.await(60, TimeUnit.SECONDS); return out
            }
            fun until(code: String, sec: Int = 90) {
                var t = ""
                for (i in 0 until sec * 2) { t = js(code); if (t == "true") return; Thread.sleep(500) }
                fail("$code → $t / ${js("SK.logs.join(' | ')")}")
            }
            until("!!(window.SK&&SK.game&&SK.game.show&&!document.getElementById('menu').hidden)")
            println("KART " + js("Droid.info()") + js("innerWidth+'x'+innerHeight"))
            assertEquals("true", js("innerWidth>innerHeight&&!SK.game.rot"))
            s.onActivity { assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, it.requestedOrientation) }
            js("SK.game.q=3;SK.game.resize();document.getElementById('go').click()")
            until("SK.game.race.state==='race'&&SK.game.race.player.kmh>60")
            s.onActivity { @Suppress("DEPRECATION") it.onBackPressed() }
            until("SK.game.state==='paused'")
            s.onActivity { @Suppress("DEPRECATION") it.onBackPressed() }
            until("SK.game.state==='race'")
            js("(()=>{const r=SK.game.race;r.auto=true;while(!r.player.finish)r.step(1/60)})()")
            until("!document.getElementById('result').hidden")
            js("document.getElementById('r-menu').click()")
            until("!document.getElementById('menu').hidden")
            assertEquals("true", js("!!JSON.parse(localStorage.getItem('speedkart.v1')).best.coast_speed.total"))
            assertEquals("true", js("!SK.logs.some(x=>x.includes('오류'))"))
            println("KART " + js("SK.logs.join(' | ')"))
        }
    }
}
