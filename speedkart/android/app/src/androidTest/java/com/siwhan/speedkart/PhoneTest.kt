package com.siwhan.speedkart

import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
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
                fail("$code → $t / ${js("SK.logs.join(' | ')+' 상태 '+SK.game.state+' 화면수 '+SK.game.fps.toFixed(2)+' 손가락 '+SK.game.isTouch+(SK.game.race?' 카운트 '+SK.game.race.count+' 시속 '+SK.game.race.player.kmh:'')")}")
            }
            until("!!(window.SK&&SK.game&&SK.game.show&&!document.getElementById('menu').hidden)")
            println("KART " + js("Droid.info()") + js("innerWidth+'x'+innerHeight"))
            assertEquals("true", js("innerWidth>innerHeight&&!SK.game.rot"))
            s.onActivity { assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, it.requestedOrientation) }
            fun shot(n: String) { InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /sdcard/$n.png").close(); Thread.sleep(4000) }
            // 0.1.7 첫 터치 막: 「탭하여 시작」을 눌러야 소리가 열리고 메뉴가 보인다
            assertEquals("true", js("!document.getElementById('gate').hidden&&document.getElementById('gate-start').textContent.indexOf('탭하여 시작')>=0"))
            js("document.getElementById('gate-start').click()")
            until("document.getElementById('gate').hidden&&SK.game.gateDone")
            assertEquals("true", js("SK.logs.some(x=>x.indexOf('시작 0.1.10')>=0)"))
            shot("kart_menu")
            js("SK.game.q=3;SK.game.resize();document.getElementById('go').click()")
            // 실제로 그려지는지 확인하고, 그래픽 장치가 없는 가상 휴대폰은 매우 느리므로 그 뒤에는 그리기를 가끔만 한다
            js("window.fr=0;(()=>{const r=SK.game.r,o=r.render.bind(r);r.render=(a,b)=>{fr++;if(fr<4||fr%150===0){const t=performance.now();o(a,b);window.lastMs=performance.now()-t}}})()")
            until("fr>=4&&SK.game.r.info.render.triangles>50000")
            println("KART 그리기 " + js("fr+'장, 삼각형 '+SK.game.r.info.render.triangles+', '+SK.game.r.getContext().getError()"))
            until("SK.game.race.state==='race'&&SK.game.race.player.kmh>60")
            shot("kart_race")
            s.onActivity { @Suppress("DEPRECATION") it.onBackPressed() }
            until("SK.game.state==='paused'")
            s.onActivity { @Suppress("DEPRECATION") it.onBackPressed() }
            until("SK.game.state==='race'")
            js("(()=>{const r=SK.game.race;r.auto=true;while(!r.player.finish)r.step(1/60)})()")
            until("!document.getElementById('result').hidden")
            shot("kart_result")
            js("document.getElementById('r-menu').click()")
            until("!document.getElementById('menu').hidden")
            assertEquals("true", js("!!JSON.parse(localStorage.getItem('speedkart.v1')).best.coast_speed.total"))
            assertEquals("true", js("!SK.logs.some(x=>x.includes('오류'))"))
            println("KART " + js("SK.logs.join(' | ')"))
        }
    }
}
