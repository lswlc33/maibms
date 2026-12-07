package io.github.lswlc33.maibms.protocol.board

import io.github.lswlc33.maibms.data.DeviceCapabilities
import io.github.lswlc33.maibms.transport.BoardConnectionProbe
import io.github.lswlc33.maibms.transport.DeviceFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuoxuanProtocolTest {
    @Test fun factoryKeepsIndependentReadOnlyIdentity() {
        val protocol = protocol(DeviceFamily.Guoxuan)
        assertEquals(DeviceFamily.Guoxuan, protocol.family)
        assertEquals(DeviceCapabilities.Guoxuan, protocol.caps)
        assertEquals(64, protocol.caps.maxCells)
        assertTrue(protocol.caps.readOnly)
        assertFalse(protocol.caps.controlCharge || protocol.caps.controlDischarge || protocol.caps.controlBalance)
        assertEquals("DDA50300FFFD77", protocol.nextRequest(0)!!.hex())
    }

    // 合成边界向量；字段位置与 native APK DEX 对照，不冒充国轩实物抓包。
    @Test fun thirtyThreeAndSixtyFourCellsReachTheRealFactoryWithFullIdentity() {
        for (family in listOf(DeviceFamily.Jbd, DeviceFamily.Guoxuan)) {
            for (count in listOf(33, 64)) {
                val p = protocol(family)
                assertEquals(64, p.caps.maxCells)
                p.nextRequest(0)
                val basic = p.onNotification(response(3, basicPayload(count)), 10).single()
                assertEquals(count.toString(), basic.identity["cellCount"])
                assertEquals(75, basic.soc)
                assertEquals(-1.0, basic.current)
                assertEquals(40.0, basic.totalCapAh)
                assertFalse(p.snapshotReady)
                assertEquals("DDA50400FFFC77", p.nextRequest(300)!!.hex())
                val cells = response(4, cellPayload(count)).toList().chunked(20)
                    .flatMap { p.onNotification(it.toByteArray(), 320) }.single()
                assertEquals(count, cells.cells!!.size)
                assertEquals(3.25, cells.cells!!.last())
                assertTrue(p.snapshotReady)
                assertNull(p.error)
            }
        }
    }

    @Test fun temperatureCountIsClampedToCompleteWordsAndEightDisplaySlots() {
        for ((reported, available) in listOf(9 to 9, 16 to 16, 255 to 2, 3 to 1, 0 to 0)) {
            val p = protocol(DeviceFamily.Guoxuan)
            val reading = p.onNotification(response(3, basicPayload(4, reported, available)), 0).single()
            val expected = minOf(reported, available, 8)
            assertEquals(expected, reading.temps!!.size)
            assertEquals(expected.toString(), reading.identity["temperatureCount"])
            assertEquals(reported.toString(), reading.identity["reportedTemperatureCount"])
            assertEquals(-1.0, reading.current)
            assertTrue(reading.temps!!.all { it.second in 20.0..22.0 })
            assertNull(p.error)
        }
    }

    @Test fun extensionScaleUsesTheFullDeclaredTableAndNeverTheNinthTemperature() {
        val nineTemperatures = basicPayload(4, 9, 9)
        nineTemperatures[39] = 0x80.toByte() // 第九个温度高字节不是扩展控制字。
        val noControl = protocol(DeviceFamily.Guoxuan).onNotification(response(3, nineTemperatures), 0).single()
        assertEquals(-1.0, noControl.current)
        val extended = protocol(DeviceFamily.Guoxuan).onNotification(
            response(3, nineTemperatures + byteArrayOf(0x80.toByte())), 0).single()
        assertEquals(-10.0, extended.current)
        assertEquals(400.0, extended.totalCapAh)
    }

    @Test fun apkReferenceVectorsSeparateTailControlFromMosBits() {
        // 多圆屏 APK Parser.feed 可复放的合成向量；同一字段集只改变尾控制字/MOS。
        val tail = hex("DD03001C05280064138827100000000000000000000000320304020BA50BA580FC6677")
        val mos = hex("DD03001B05280064138827100000000000000000000000328304020BA50BA5FC6777")
        val a = protocol(DeviceFamily.Guoxuan).onNotification(tail, 0).single()
        val b = protocol(DeviceFamily.Guoxuan).onNotification(mos, 0).single()
        assertEquals(10.0, a.current)
        assertEquals(500.0, a.remainCapAh)
        assertEquals(1000.0, a.totalCapAh)
        assertEquals(1.0, b.current)
        assertEquals(50.0, b.remainCapAh)
        assertEquals(100.0, b.totalCapAh)
        assertEquals(true, b.chMos)
        assertEquals(true, b.disMos)
    }

    @Test fun mismatchedCellFramesAreRejectedAndMissingCellsKeepTheirSlots() {
        val p = protocol(DeviceFamily.Guoxuan)
        p.onNotification(response(3, basicPayload(64)), 0)
        assertTrue(p.onNotification(response(4, cellPayload(33)), 20).isEmpty())
        assertFalse(p.snapshotReady)
        assertTrue(p.error!!.contains("国轩"))
        val payload = cellPayload(64).also { put16(it, 0, 0); put16(it, 126, 0xFFFF) }
        val cells = p.onNotification(response(4, payload), 30).single().cells!!
        assertEquals(64, cells.size)
        assertNull(cells.first())
        assertNull(cells.last())
        assertEquals(3.25, cells[1])
        assertTrue(p.snapshotReady)
    }

    @Test fun badChecksumTailStatusAndIncompleteFramesNeverConfirmAConnection() {
        val good = response(3, basicPayload(4))
        val samples = listOf(good.copyOf().also { it[5] = (it[5].toInt() xor 1).toByte() },
            good.copyOf().also { it[it.lastIndex] = 0 }, good.copyOf(good.size - 1),
            response(3, basicPayload(4), 0x80), response(3, ByteArray(22)))
        for (frame in samples) {
            val probe = BoardConnectionProbe(DeviceFamily.Guoxuan, null, null)
            probe.nextRequest(0)
            assertFalse(probe.onNotification(frame, 10))
        }
        for (count in listOf(0, 65)) {
            assertTrue(protocol(DeviceFamily.Guoxuan).onNotification(response(3, basicPayload(count)), 0).isEmpty())
        }
        val badSoc = basicPayload(4).also { it[19] = 101 }
        assertTrue(protocol(DeviceFamily.Guoxuan).onNotification(response(3, badSoc), 0).isEmpty())
    }

    @Test fun everyBasicFrameSplitIsAssembledBeforeProbeConfirmation() {
        val frame = response(3, basicPayload(64))
        for (split in 1 until frame.size) {
            val probe = BoardConnectionProbe(DeviceFamily.Guoxuan, null, null)
            probe.nextRequest(0)
            assertFalse(probe.onNotification(frame.copyOfRange(0, split), 10))
            assertTrue(probe.onNotification(frame.copyOfRange(split, frame.size), 20))
        }
    }

    @Test fun resetRefreshAndChangedCellCountCannotReuseOldCellConfirmation() {
        val p = protocol(DeviceFamily.Guoxuan)
        assertTrue(p.onNotification(response(4, cellPayload(4)), 0).isEmpty())
        p.onNotification(response(3, basicPayload(4)), 10)
        p.onNotification(response(4, cellPayload(4)), 20)
        assertTrue(p.snapshotReady)
        p.onNotification(response(3, basicPayload(64)), 30)
        assertFalse(p.snapshotReady)
        p.onNotification(response(4, cellPayload(64)), 40)
        assertTrue(p.snapshotReady)
        p.refreshSettings()
        assertFalse(p.snapshotReady)
        assertTrue(p.onNotification(response(4, cellPayload(64)), 50).isEmpty())
        p.reset()
        assertFalse(p.snapshotReady)
        assertEquals("DDA50300FFFD77", p.nextRequest(60)!!.hex())
    }

    @Test fun guoxuanAccessKeepsTheSameReadOnlyAndRedactionBoundaries() {
        val p = protocol(DeviceFamily.Guoxuan)
        p.configureAccess("123456", null)
        p.nextRequest(0)
        val login = p.nextRequest(3000)!!
        assertEquals("FFAA150631323334353650", login.hex())
        assertTrue(isSafeBoardRead(DeviceFamily.Guoxuan, login))
        assertFalse(boardFrameForLog(DeviceFamily.Guoxuan, login).contains("31 32 33"))
        assertFalse(isSafeBoardRead(DeviceFamily.Guoxuan, hex("DD5A00025678FF3077")))
        assertFalse(isSafeBoardRead(DeviceFamily.Guoxuan, hex("FFAA16063030303030303C")))
    }

    private fun protocol(family: DeviceFamily) = assertNotNull(ReadOnlyBoardProtocol.forFamily(family))
    private fun basicPayload(count: Int, reportedTemps: Int = 2, availableTemps: Int = 2): ByteArray {
        val data = ByteArray(23 + availableTemps * 2)
        put16(data, 0, count * 325)
        put16(data, 2, -100)
        put16(data, 4, 3000)
        put16(data, 6, 4000)
        data[18] = 0x12; data[19] = 75; data[20] = 3
        data[21] = count.toByte(); data[22] = reportedTemps.toByte()
        repeat(availableTemps) { put16(data, 23 + it * 2, 2931 + it) }
        return data
    }
    private fun cellPayload(count: Int) = ByteArray(count * 2).also { data -> repeat(count) { put16(data, it * 2, 3250) } }
    private fun put16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 8).toByte(); data[offset + 1] = value.toByte()
    }
    private fun response(command: Int, payload: ByteArray, status: Int = 0): ByteArray {
        val checksum = -(payload.sumOf { it.toInt() and 255 } + payload.size + status) and 65535
        return byteArrayOf(0xDD.toByte(), command.toByte(), status.toByte(), payload.size.toByte()) + payload +
            byteArrayOf((checksum ushr 8).toByte(), checksum.toByte(), 0x77)
    }
    private fun hex(value: String) = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun ByteArray.hex() = joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0').uppercase() }
}
