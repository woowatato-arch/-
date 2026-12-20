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
}
