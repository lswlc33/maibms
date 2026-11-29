package io.github.lswlc33.maibms.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FrameBoundaryTest {
    @Test fun singleSegmentWaitsForBothTailBytes() {
        val wire = frame()
        val parser = FrameParser()
        assertTrue(parser.feed(wire, 0, wire.size - 2).isEmpty())
        assertTrue(parser.feed(wire, wire.size - 2, wire.size - 1).isEmpty())
        assertEquals(1, parser.feed(wire, wire.size - 1).size)
    }

    @Test fun invalidTailDiscardsPendingSegmentAndRecovers() {
        val parser = FrameParser()
        val wire = frame()
        assertTrue(parser.feed(wire.dropLast(2).toByteArray()).isEmpty())
        assertTrue(parser.feed(byteArrayOf(0xAA.toByte(), 0x54)).isEmpty())
        assertEquals(1, parser.feed(wire).size)
    }

    @Test fun newHeadDiscardsUnterminatedPreviousMessage() {
        val old = frame(data = byteArrayOf(1))
        val next = frame(data = byteArrayOf(2))
        val parser = FrameParser()
        assertTrue(parser.feed(old, 0, old.size - 2).isEmpty())
        val result = parser.feed(next)
        assertEquals(1, result.size)
        assertContentEquals(byteArrayOf(2), result.single().data)
    }

    @Test fun realAuthChainIsAtomicAtEverySplit() {
        // Repository capture: auth reply + FF result segment + one shared AA55.
        val wire = hex("7EA1434A010201009D5BFF0500002031AA55")
        for (split in 0 until wire.size) {
            val parser = FrameParser()
            assertTrue(parser.feed(wire, 0, split).isEmpty(), "early output at split=$split")
            val result = parser.feed(wire, split)
            assertEquals(listOf(0x43, 0xFF), result.map { it.func }, "split=$split")
            assertEquals(listOf(false, true), result.map { it.isSeg2 })
        }
    }

    @Test fun corruptContinuationDiscardsEntireMessage() {
        val first = frame()
        val extra = continuation().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        val parser = FrameParser()
        assertTrue(parser.feed(first.dropLast(2).toByteArray() + extra + hex("AA55")).isEmpty())
        assertEquals(1, parser.feed(first).size)
    }

    @Test fun unknownContinuationCannotMasqueradeAsRealtime() {
        val wire = frame().dropLast(2).toByteArray() + continuation(0x11) + hex("AA55")
        assertTrue(FrameParser().feed(wire).isEmpty())
    }

    @Test fun garbageContinuationDoesNotWaitOnAnInventedLength() {
        val wire = frame()
        val parser = FrameParser()
        assertTrue(parser.feed(wire, 0, wire.size - 2).isEmpty())
        val result = parser.feed(hex("000000FF") + wire)
        assertEquals(1, result.size)
        assertContentEquals(byteArrayOf(1, 2, 3), result.single().data)
    }

    @Test fun validContinuationMayContainHeadAndTailBytes() {
        val data = hex("7EA143AA55FF")
        val wire = frame().dropLast(2).toByteArray() + continuation(data = data) + hex("AA55")
        val parser = FrameParser()
        for (i in 0 until wire.lastIndex) assertTrue(parser.feed(wire, i, i + 1).isEmpty())
        val result = parser.feed(wire, wire.lastIndex)
        assertEquals(2, result.size)
        assertContentEquals(data, result.last().data)
    }

    @Test fun pendingSegmentsAreBoundedWithoutATail() {
        val parser = FrameParser()
        assertTrue(parser.feed(frame(), 0, frame().size - 2).isEmpty())
        repeat(100) { assertTrue(parser.feed(continuation()).isEmpty()) }
        assertTrue(parser.feed(hex("AA55")).isEmpty())
        assertEquals(1, parser.feed(frame()).size)
    }

    @Test fun otherBoardAddressesRemainSupported() {
        for (addr in listOf(0xA0, 0xC1, 0x5A)) {
            assertEquals(addr, FrameParser().feed(frame(addr)).single().addr)
        }
    }

    @Test fun motexaStaticReadCommandsMatchExistingFraming() {
        assertContentEquals(hex("7EA1010000F55862AA55"), Frame.readRealtime())
        assertContentEquals(hex("7EA1026C022058C4AA55"),
            Frame.build(0xA1.toByte(), 0x02, 0x026C, byteArrayOf(), 0x20))
    }

    @Test fun headedFeFrameRemainsSupported() {
        val data = hex("7EAA55FF")
        val wire = Frame.build(0x5A, 0xFE, 0x100, data, data.size)
        val result = FrameParser().feed(wire).single()
        assertEquals(0xFE, result.func)
        assertEquals(0x5A, result.addr)
        assertEquals(false, result.isSeg2)
        assertContentEquals(data, result.data)
    }

    @Test fun completeInnerFrameDoesNotSplitAnIncompletePayload() {
        val inner = frame(0x5A)
        val data = ByteArray(255) { 0x12 }
        inner.copyInto(data, 20)
        val wire = frame(data = data)
        val parser = FrameParser()
        val split = 6 + 20 + inner.size
        assertTrue(parser.feed(wire, 0, split).isEmpty())
        assertContentEquals(data, parser.feed(wire, split).single().data)
    }

    @Test fun messageAtPendingLimitStillClosesNormally() {
        var wire = frame().dropLast(2).toByteArray()
        repeat(15) { wire += continuation() }
        assertEquals(16, FrameParser().feed(wire + hex("AA55")).size)
    }

    @Test fun laterBrokenChainDoesNotDiscardAnEarlierCompleteMessage() {
        val complete = frame(0x5A)
        val broken = frame().dropLast(2).toByteArray() + continuation(0x11) + hex("AA55")
        assertEquals(0x5A, FrameParser().feed(complete + broken).single().addr)
    }

    private fun frame(addr: Int = 0xA1, data: ByteArray = byteArrayOf(1, 2, 3)) =
        Frame.build(addr.toByte(), 0x11, 0, data, data.size)

    private fun continuation(func: Int = 0xFE, data: ByteArray = byteArrayOf(4, 5)): ByteArray {
        val body = byteArrayOf(func.toByte(), 0, 1, data.size.toByte()) + data
        val crc = Crc16.modbus(body)
        return body + byteArrayOf(crc.toByte(), (crc ushr 8).toByte())
    }

    private fun hex(value: String) = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
