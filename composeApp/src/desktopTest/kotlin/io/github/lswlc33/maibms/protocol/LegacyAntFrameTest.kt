package io.github.lswlc33.maibms.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LegacyAntFrameTest {
    // 合成数学向量，不是真机数据：134 * unsigned(FF) = 34170 = 0x857A。
    // 尾校验写死，与解析器计算方法独立，锁定无符号累加及大端顺序。
    private fun vector() = hex("AA55AAFF") + ByteArray(134) { 0xFF.toByte() } + hex("857A")

    @Test fun fixedUnsignedChecksumVector() {
        val wire = vector()
        assertEquals(140, wire.size)
        val parser = LegacyAntFrameParser()
        assertContentEquals(wire, parser.feed(wire).single())
        assertEquals(0, parser.buffered)
    }

    @Test fun waitsAtEverySplitPoint() {
        val wire = vector()
        for (split in 0 until wire.size) {
            val parser = LegacyAntFrameParser()
            assertTrue(parser.feed(wire, 0, split).isEmpty(), "split=$split")
            assertContentEquals(wire, parser.feed(wire, split).single(), "split=$split")
        }
    }

    @Test fun byteByByteAndEmptyNotifications() {
        val parser = LegacyAntFrameParser()
        val wire = vector()
        assertTrue(parser.feed(byteArrayOf()).isEmpty())
        for (i in 0 until wire.lastIndex) {
            assertTrue(parser.feed(wire, i, i + 1).isEmpty())
            assertTrue(parser.buffered < LegacyAntFrameParser.FRAME_SIZE)
        }
        assertContentEquals(wire, parser.feed(wire, wire.lastIndex).single())
    }

    @Test fun rejectsBadSumAndRecovers() {
        val bad = vector().also { it[4] = 0xFE.toByte() }
        val parser = LegacyAntFrameParser()
        assertTrue(parser.feed(bad).isEmpty())
        assertContentEquals(vector(), parser.feed(vector()).single())
    }

    @Test fun rejectsLittleEndianChecksum() {
        val bad = vector().also { it[138] = 0x7A; it[139] = 0x85.toByte() }
        assertTrue(LegacyAntFrameParser().feed(bad).isEmpty())
    }

    @Test fun rejectsWrongHeader() {
        val bad = vector().also { it[2] = 0xAB.toByte() }
        assertTrue(LegacyAntFrameParser().feed(bad).isEmpty())
    }

    @Test fun coalescedFramesAndLargeNoiseKeepBoundedBuffer() {
        val wire = vector()
        val parser = LegacyAntFrameParser()
        assertTrue(parser.feed(ByteArray(8192) { 0x12 }).isEmpty())
        assertTrue(parser.buffered < 4)
        val joined = ByteArray(wire.size * 100)
        repeat(100) { wire.copyInto(joined, it * wire.size) }
        val frames = parser.feed(joined)
        assertEquals(100, frames.size)
        frames.forEach { assertContentEquals(wire, it) }
        assertEquals(0, parser.buffered)
    }

    @Test fun badCandidatePreservesOverlappingNextHeader() {
        val parser = LegacyAntFrameParser()
        val incomplete = hex("AA55AAFF") + ByteArray(30)
        assertContentEquals(vector(), parser.feed(incomplete + vector()).single())
    }

    @Test fun headerInsidePayloadIsData() {
        val data = ByteArray(134)
        hex("AA55AAFF7EA1110000AA55").copyInto(data, 20)
        val sum = data.sumOf { it.toInt() and 0xFF }
        val wire = hex("AA55AAFF") + data + byteArrayOf((sum ushr 8).toByte(), sum.toByte())
        assertContentEquals(wire, LegacyAntFrameParser().feed(wire).single())
    }

    @Test fun resetDiscardsTruncatedFrame() {
        val wire = vector()
        val parser = LegacyAntFrameParser()
        assertTrue(parser.feed(wire, 0, 139).isEmpty())
        assertEquals(139, parser.buffered)
        parser.reset()
        assertEquals(0, parser.buffered)
        assertTrue(parser.feed(wire, 139).isEmpty())
        assertContentEquals(wire, parser.feed(wire).single())
    }

    @Test fun respectsInputRangeAndDoesNotEmitNewAntFrames() {
        val wire = vector()
        val wrapped = byteArrayOf(1, 2) + wire + byteArrayOf(3)
        assertContentEquals(wire, LegacyAntFrameParser().feed(wrapped, 2, 142).single())
        assertTrue(LegacyAntFrameParser().feed(Frame.readRealtime()).isEmpty())
        assertTrue(FrameParser().feed(wire).isEmpty())
    }

    @Test fun emittedFrameDoesNotAliasInputOrReceivingBuffer() {
        val wire = vector()
        val parser = LegacyAntFrameParser()
        val result = parser.feed(wire).single()
        wire[4] = 0
        parser.feed(vector())
        assertContentEquals(vector(), result)
    }

    private fun hex(value: String) = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
