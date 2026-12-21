package com.siwhan.earphone

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LogicTest {
    private fun h(s: String) = Hex.parse(s)!!

    @Test fun hexRoundTrip() {
        assertEquals("AB 55 00 02", Hex.of(byteArrayOf(0xAB.toByte(), 0x55, 0, 2)))
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 0x55), Hex.parse("ab 55"))
        assertNull(Hex.parse("zz"))
    }

    @Test fun guessGlassesFrame() {
        assertTrue(FrameGuess.describe(h("AC 55 00 02 F8 01 F9")).startsWith("AC55 명령 F8"))
    }

    @Test fun guessUnknown() {
        assertEquals("모름", FrameGuess.describe(byteArrayOf(1, 2, 3)))
    }

    @Test fun jpegAcrossChunks() {
        val c = JpegCatcher()
        assertNull(c.feed(h("00 FF D8 FF E0 11")))
        val j = c.feed(h("22 FF D9 00"))!!
        assertArrayEquals(h("FF D8 FF E0 11 22 FF D9"), j)
    }

    @Test fun jpegEndWithoutStartIsBroken() {
        val c = JpegCatcher()
        assertNull(c.feed(h("11 FF D9")))
        assertEquals(1, c.broken)
    }

    @Test fun logBookKeeps500OnScreenAllInFile() {
        val f = File.createTempFile("log", ".txt")
        val l = LogBook(f)
        repeat(600) { l.note("n$it") }
        assertEquals(500, l.recent().size)
        assertEquals(600, f.readLines().size)
    }

    @Test fun queueWritesOneAtATime() {
        val written = mutableListOf<String>()
        val q = DescriptorQueue { written += it; true }
        q.start(listOf("a", "b", "c"))
        assertEquals(listOf("a"), written)
        q.onDone("a", true)
        assertEquals(listOf("a", "b"), written)
    }

    @Test fun queueRecordsFailure() {
        val q = DescriptorQueue { true }
        q.start(listOf("a", "b"))
        q.onDone("a", false)
        assertEquals(listOf("a"), q.failed)
        assertFalse(q.finished)
        q.onDone("b", true)
        assertTrue(q.finished)
    }

    @Test fun queueSkipsImmediateWriteFailure() {
        val q = DescriptorQueue { it != "a" }
        q.start(listOf("a", "b"))
        assertEquals(listOf("a"), q.failed)
        q.onDone("b", true)
        assertTrue(q.finished)
    }

    // 리뷰 I1: 파일에는 원본 전체, 화면에만 줄임
    @Test fun logFileKeepsFullPacket() {
        val f = File.createTempFile("log", ".txt")
        val l = LogBook(f)
        l.add("수신", "AA14", ByteArray(100) { 0x11 })
        assertFalse(f.readText().contains("…"))
        // 시각(예: 16:11)에 든 '11'은 빼고 헥스 부분만 센다
        assertEquals(100, Regex("11").findAll(f.readText().substringAfter("| ").substringBefore(" |")).count())
        assertTrue(l.recent().last().contains("…(+36)"))
    }

    // 리뷰 I2: 열린 사진이 있는데 새 시작이 오면 앞의 것은 망가진 것으로
    @Test fun jpegNewStartWhileOpenCountsBroken() {
        val c = JpegCatcher()
        assertNull(c.feed(h("FF D8 FF 01 02")))
        val j = c.feed(h("FF D8 FF 03 FF D9"))!!
        assertArrayEquals(h("FF D8 FF 03 FF D9"), j)
        assertEquals(1, c.broken)
    }

    @Test fun jpegResetDropsOpenBufferAsBroken() {
        val c = JpegCatcher()
        c.feed(h("FF D8 FF 01"))
        assertTrue(c.open)
        c.reset()
        assertFalse(c.open)
        assertEquals(1, c.broken)
        assertNull(c.feed(h("02 FF D9")))
    }

    // 리뷰 I3: 연결이 끊기면 남은 항목을 돌려주고 멈춤
    @Test fun queueAbortReturnsPending() {
        val q = DescriptorQueue { true }
        q.start(listOf("a", "b", "c"))
        assertEquals("a", q.current)
        assertEquals(listOf("a", "b", "c"), q.abort())
        assertTrue(q.finished)
        q.onDone("a", true)
        assertTrue(q.failed.isEmpty())
    }

    // GlassX 블루투스 기록(2026-12-20 21:02~21:09)에서 실제로 보낸 바이트와 같아야 함
    @Test fun frameMatchesGlassXLog() {
        assertArrayEquals(h("AB 55 00 03 17 00 17"), Frame.cmd(0x17, 0x00))
        assertArrayEquals(h("AB 55 00 02 64 64"), Frame.cmd(0x64))
        assertArrayEquals(h("AB 55 00 03 22 30 52"), Frame.cmd(0x22, 0x30))
        assertArrayEquals(h("AB 55 00 03 39 30 69"), Frame.cmd(0x39, 0x30))
        assertArrayEquals(h("AB 55 00 08 59 1A 0C 14 15 02 14 BE"), Frame.cmd(0x59, 0x1A, 0x0C, 0x14, 0x15, 0x02, 0x14))
    }

    @Test fun parseNotifyFromEarphone() {
        val f = Frame.parse(h("AC 55 00 0F 25 44 48 2D 54 77 49 2D 36 41 34 36 33 43 76"))!!
        assertEquals(0x25, f.cmd)
        assertTrue(f.checksumOk)
        assertEquals("DH-TwI-6A463C", String(f.data, Charsets.US_ASCII))
        assertNull(Frame.parse(h("11 22 33")))
    }

    // ===== 2단계 =====
    @Test fun earphoneName() {
        assertTrue(EarphoneId.isEarphone("E12-91CF"))
        assertTrue(EarphoneId.isEarphone("e12-0001"))
        assertFalse(EarphoneId.isEarphone("Glasses_3154"))
        assertFalse(EarphoneId.isEarphone(null))
    }

    @Test fun modelFromInfo() {
        assertEquals("T2 / Y302", EarphoneId.model(h("54 32 00 00 59 33 30 32")))
    }

    private fun photoFrame(vararg body: Int): ByteArray {
        val b = body.map { it.toByte() }.toByteArray() + byteArrayOf(0)   // 끝 1바이트(합계 자리)
        return byteArrayOf(0x52, 0x58, (b.size shr 8).toByte(), b.size.toByte()) + b + byteArrayOf(0x58, 0x52)
    }

    @Test fun assemblesGlassesFraming() {
        val a = PhotoAssembler()
        assertNull(a.feed(photoFrame(0x97, 0, 0, 0, 6, 2)))
        assertNull(a.feed(photoFrame(0x98, 0, 0, 0, 0, 0xFF, 0xD8, 1, 2, 0xFF, 0xD9)))
        assertArrayEquals(h("FF D8 01 02 FF D9"), a.feed(photoFrame(0x99)))
    }

    @Test fun ignoresChunkWithoutStart() {
        val a = PhotoAssembler()
        assertNull(a.feed(photoFrame(0x98, 0, 0, 0, 0, 1, 2)))
        assertNull(a.feed(photoFrame(0x99)))
    }

    @Test fun userShotWhenNoRequest() {
        val t = ShotTracker { 10_000L }
        assertTrue(t.onShot22())
    }

    @Test fun appShotWithin5s() {
        var now = 10_000L
        val t = ShotTracker { now }
        t.appRequested(); now += 1_000
        assertFalse(t.onShot22())
    }

    @Test fun userShotAfter5s() {
        var now = 10_000L
        val t = ShotTracker { now }
        t.appRequested(); now += 6_000
        assertTrue(t.onShot22())
    }

    // ---- v0.7 ----
    @Test fun netRetryWaitsForNetworkThenRetriesOnce() {
        var calls = 0; var waited = 0L; var onlineAfter = 3
        val r = NetRetry.run({ onlineAfter-- <= 0 }, { waited += it }, {}) {
            calls++; if (calls == 1) throw java.net.UnknownHostException("Unable to resolve host"); "ok"
        }
        assertEquals("ok", r); assertEquals(2, calls); assertEquals(1500L, waited)
    }

    @Test fun netRetryGivesUpAfterSecondFailure() {
        var calls = 0
        try {
            NetRetry.run({ true }, {}, {}) { calls++; throw java.io.IOException("down") }
            fail("should throw")
        } catch (e: java.io.IOException) { assertEquals(2, calls) }
    }

    @Test fun netRetryDoesNotRetryHttpErrors() {
        var calls = 0
        try { NetRetry.run({ true }, {}, {}) { calls++; throw RuntimeException("HTTP 400") }; fail("should throw") }
        catch (e: RuntimeException) { assertEquals(1, calls) }
    }

    @Test fun threeTapCallsAiOncePerTap() {
        val t = TapCall()
        assertTrue(t.isAiCall(88, true, 0, 1000))
        assertFalse(t.isAiCall(88, false, 0, 1050))     // 뗌
        assertFalse(t.isAiCall(88, true, 0, 1500))      // 1.5초 안 중복
        assertTrue(t.isAiCall(88, true, 0, 3000))
    }

    @Test fun otherKeysDoNotCallAi() {
        val t = TapCall()
        assertFalse(t.isAiCall(87, true, 0, 0))         // 다음 곡(2탭)
        assertFalse(t.isAiCall(85, true, 0, 0))         // 재생/정지(1탭)
    }

    @Test fun previewShootsEvery3sWhenIdle() {
        val p = PreviewLoop()
        assertFalse(p.shouldShoot(0, false))
        p.start(0)
        assertTrue(p.shouldShoot(0, false)); p.shot(0)
        assertFalse(p.shouldShoot(2000, false))
        assertFalse(p.shouldShoot(3000, true))          // 앞 사진 받는 중
        assertTrue(p.shouldShoot(3000, false))
    }

    @Test fun previewStopsAfterOneMinute() {
        val p = PreviewLoop()
        p.start(0)
        assertEquals(60, p.leftSec(0)); assertEquals(1, p.leftSec(59_500))
        assertFalse(p.expired(59_999)); assertTrue(p.expired(60_000))
        assertFalse(p.shouldShoot(60_000, false))
        p.stop(); assertFalse(p.running)
    }

    @Test fun errorReasonsInPlainWords() {
        assertTrue(AiError.reason("Unable to resolve host \"generativelanguage.googleapis.com\"").startsWith("인터넷"))
        assertTrue(AiError.reason("HTTP 429: quota").contains("한도"))
        assertTrue(AiError.reason("HTTP 400: API key not valid").contains("API 키"))
        assertTrue(AiError.reason(null).contains("개발자 화면"))
    }

    // v0.7.1: 3탭 녹음이 '딸깍' 잡음만으로 2초 만에 끝난 문제
    @Test fun scoClickAtStartIsIgnored() {
        val d = SpeechDetector(900)
        repeat(20) { d.push(5000.0) }              // 처음 0.4초 큰 잡음
        var st = SpeechDetector.State.WAIT
        repeat(100) { st = d.push(100.0) }         // 그 뒤 2초 조용
        assertEquals(SpeechDetector.State.WAIT, st)
        assertFalse(d.spoke)
    }

    @Test fun shortBlipIsNotSpeech() {
        val d = SpeechDetector(900)
        repeat(30) { d.push(100.0) }
        repeat(5) { d.push(3000.0) }               // 0.1초 잡음
        var st = SpeechDetector.State.WAIT
        repeat(80) { st = d.push(100.0) }
        assertEquals(SpeechDetector.State.WAIT, st)
    }

    @Test fun speechThenQuietEndsAfterAtLeast1200ms() {
        val d = SpeechDetector(900)
        repeat(30) { d.push(100.0) }
        repeat(50) { d.push(3000.0) }              // 1초 말
        repeat(59) { assertEquals(SpeechDetector.State.SPEAKING, d.push(100.0)) }
        assertEquals(SpeechDetector.State.DONE, d.push(100.0))
    }

    @Test fun noSpeechCancelsAt6s() {
        val d = SpeechDetector(900)
        var st = SpeechDetector.State.WAIT
        repeat(300) { st = d.push(100.0) }
        assertEquals(SpeechDetector.State.NO_SPEECH, st)
    }

    // v0.7.3 통역: 방향을 번역문의 글자로 판단
    @Test fun interpDirectionFromTranslationText() {
        assertFalse(Interp2.isKorean("我今天星期天"))       // 한국어를 들었으면 번역문은 중국어 → 중국어 목소리
        assertTrue(Interp2.isKorean("왜 이렇게 됐어요?"))
        assertFalse(Interp2.isKorean(""))
    }

    @Test fun wakeWordAloneIsNotTranslated() {
        assertTrue(Interp2.onlyWakeWord("하이루마."))
        assertTrue(Interp2.onlyWakeWord("Hi Luma"))
        assertFalse(Interp2.onlyWakeWord("하이루마 지금 몇 시야"))
    }

    @Test fun echoedPromptIsIgnored() {
        assertTrue(Interp2.isEcho("이 음성을 통역해"))
        assertFalse(Interp2.isEcho("서문시장 보러 가니?"))
    }

    // v0.8.1: 17:07 기록의 조용한 구간(최대 2046·평균 432)은 건너뛰고, 말한 구간(최대 30000·평균 3679)은 통역
    @Test fun silentChunkSkipped() {
        assertTrue(Interp2.isSilent(2046, 432))
        assertFalse(Interp2.isSilent(30000, 3679))
    }

    @Test fun shortLoudWordInQuietChunkIsSent() {
        assertFalse(Interp2.isSilent(30000, 476))   // 17:25 voice_172504: 짧은 한마디
        assertTrue(Interp2.isSilent(6660, 420))     // 17:24 voice_172354: 잡음
    }

    // v0.8.4: 동시에 보낸 통역이 늦게 와도 말한 순서대로
    @Test fun inOrderWaitsForEarlierResult() {
        val o = InOrder<String>()
        val a = o.take(); val b = o.take(); val c = o.take()
        assertEquals(emptyList<String>(), o.complete(b, "둘"))
        assertEquals(emptyList<String>(), o.complete(c, "셋"))
        assertEquals(listOf("하나", "둘", "셋"), o.complete(a, "하나"))
    }

    @Test fun inOrderSkipsFailedResult() {
        val o = InOrder<String>()
        val a = o.take(); val b = o.take()
        assertEquals(emptyList<String>(), o.complete(b, "둘"))
        assertEquals(listOf("둘"), o.complete(a, null))
    }

    // v1.0: 동영상 길이
    @Test fun videoLengthFromSettingOrSpeech() {
        assertEquals(30, CameraCmd.videoSeconds(0, 1))     // 설정 기본 30초
        assertEquals(180, CameraCmd.videoSeconds(0, 3))
        assertEquals(60, CameraCmd.videoSeconds(60, 0))    // "1분 동영상 찍어"
        assertEquals(600, CameraCmd.videoSeconds(3600, 1)) // 최대 10분
        assertEquals(3, CameraCmd.videoSeconds(1, 1))
        assertEquals("1분", CameraCmd.label(60)); assertEquals("1분 30초", CameraCmd.label(90)); assertEquals("30초", CameraCmd.label(30))
    }

    // ---- v1.1 이어폰 보관함 ----
    @Test fun earCamParsesPathsFromAnyText() {
        val t = """{"files":[{"name":"EVENT/20261221063610736.jpg"},{"name":"LOOP/20261221190839681.mp4"}, "AAC/20261221185128111.aac"]}"""
        val l = EarCam.parseList(t)
        assertEquals(listOf("EVENT/20261221063610736.jpg", "LOOP/20261221190839681.mp4", "AAC/20261221185128111.aac"), l.map { it.path })
        assertEquals(2, l.count { EarCam.wanted(it) })     // 녹음은 보관함에 넣지 않음
    }

    @Test fun earCamBareNamesGetFolderByExtension() {
        val l = EarCam.parseList("<a href=\"20261220215612734.jpg\">x</a> 20261220215618677.mp4 20261220215612734.jpg")
        assertEquals(listOf("EVENT/20261220215612734.jpg", "LOOP/20261220215618677.mp4"), l.map { it.path })
    }

    @Test fun earCamTakenAt() {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = EarCam.takenAt("20261221063610736.jpg")!! }
        assertEquals(2026, c.get(java.util.Calendar.YEAR)); assertEquals(11, c.get(java.util.Calendar.MONTH))
        assertEquals(21, c.get(java.util.Calendar.DAY_OF_MONTH)); assertEquals(6, c.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(736, c.get(java.util.Calendar.MILLISECOND))
        assertNull(EarCam.takenAt("photo.jpg"))
    }

    @Test fun earCamWifiCommandsMatchGlassX() {
        assertEquals("AB 55 00 03 39 30 69", Hex.of(EarCam.WIFI_ON))          // 19:12:40 기록
        assertEquals("AB 55 00 04 44 30 00 74", Hex.of(EarCam.WIFI_OFF))      // 19:13:58 기록
    }

    @Test fun earCamDeleteResponse() {
        assertTrue(EarCam.deleteLooksOk(200, "{\"result\":0}"))
        assertTrue(EarCam.deleteLooksOk(200, ""))
        assertFalse(EarCam.deleteLooksOk(200, "{\"result\":-1}"))
        assertFalse(EarCam.deleteLooksOk(200, "delete fail"))
        assertFalse(EarCam.deleteLooksOk(404, ""))
    }

    @Test fun galleryNameToVaultName() {
        assertEquals("20261221063610736.jpg", EarCam.vaultName("DH-261221-063610736-20261221063610736.jpg"))
        assertEquals("20261220215618677.mp4", EarCam.vaultName("DH-261220-215618677-20261220215618677.mp4"))
        assertNull(EarCam.vaultName("DH-261221-185128111-20261221185128111.aac"))   // 녹음은 보관함에 넣지 않음
        assertNull(EarCam.vaultName("IMG_20261221.jpg"))
    }
}
