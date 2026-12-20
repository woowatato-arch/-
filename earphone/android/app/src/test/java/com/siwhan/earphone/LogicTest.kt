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
        assertEquals(100, Regex("11").findAll(f.readText()).count())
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

    private val tap = listOf(0x69 to h("0E 0A 0F"), 0x45 to h("00 00 00 01 00 00 00 00 00 00 00"))
    private val swipe = listOf(0x69 to h("0E 0A 0F"), 0x45 to h("00 00 00 00 01 00 00 00 00 00 00"))

    @Test fun signatureFromTap() {
        assertEquals("45:000000010000000000", TouchPattern.signature(tap))
    }

    @Test fun noMatchWithoutSaved() {
        assertFalse(TouchPattern.matches(null, tap))
    }

    @Test fun swipeDoesNotMatchTap() {
        val saved = TouchPattern.signature(tap)
        assertTrue(TouchPattern.matches(saved, tap))
        assertFalse(TouchPattern.matches(saved, swipe))
    }

    // 리뷰 4: 음량 단계(69 값)가 바뀌어도 같은 터치로 인식
    @Test fun volumeChangeStillMatches() {
        val saved = TouchPattern.signature(tap)
        val tapAtOtherVolume = listOf(0x69 to h("0F 0A 0F"), 0x45 to h("00 00 00 01 00 00 00 00 00 00 00"))
        assertTrue(TouchPattern.matches(saved, tapAtOtherVolume))
    }

    // 리뷰 5: '0으로 돌아온' 45 알림이 같은 묶음에 들어와도 결과가 같아야 함
    @Test fun zeroStatusFrameIgnored() {
        val saved = TouchPattern.signature(tap)
        assertTrue(TouchPattern.matches(saved, tap + (0x45 to h("00 00 00 00 00 00 00 00 00 00 00"))))
    }

    // 리뷰 Minor 3: 69 없는 상태 알림(사진·녹음)은 터치가 아님
    @Test fun statusWithoutTouchIsNotTouch() {
        assertFalse(TouchPattern.isTouch(listOf(0x45 to h("01 00 00 00 00 00 00 00 00 00 00"))))
        assertTrue(TouchPattern.isTouch(tap))
    }
}
