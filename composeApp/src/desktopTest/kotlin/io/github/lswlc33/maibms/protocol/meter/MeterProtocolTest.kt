package io.github.lswlc33.maibms.protocol.meter

import io.github.lswlc33.maibms.data.DeviceCapabilities
import io.github.lswlc33.maibms.transport.DeviceFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 电量计协议：组帧结构 + 应答解码（合成帧自洽性；量纲以 EM02.js 的换算为准）。 */
class MeterProtocolTest {

    // ---- 蓝宝 FA50 ----

    @Test
    fun lanbao_read_frame_structure() {
        val p = LanBaoProtocol()
        val f = p.nextPollFrames().first()
        assertEquals(0xFA, f[0].toInt() and 0xFF)
        assertEquals(0x50, f[1].toInt() and 0xFF)
        assertEquals(0x28, f[2].toInt() and 0xFF)
        assertEquals(0xA0, f[3].toInt() and 0xFF)
        assertEquals(0x15, f[4].toInt() and 0xFF)
        assertEquals(9, f[6].toInt() and 0xFF)
        assertEquals(listOf(6, 6, 6, 6, 6, 6), (7..12).map { f[it].toInt() and 0xFF })
        assertEquals(1, f[13].toInt() and 0xFF)
        assertEquals(0xE5, f[18].toInt() and 0xFF)
    }

    @Test
    fun lanbao_decodes_table1() {
        val p = LanBaoProtocol()
        val data = ByteArray(111)
        putBE(data, 0, 2, 4800)
        putBE(data, 2, 4, 500)
        putBE(data, 6, 2, 800)
        data[14] = 25
        putBE(data, 19, 4, 240)
        putBE(data, 82, 2, 4200)
        putBE(data, 84, 2, 4180)
        putBE(data, 86, 2, 20)
        data[50] = 2
        listOf(0xAA, 0xBB, 0xCC, 0x11, 0x22, 0x33).forEachIndexed { i, v -> data[51 + i] = v.toByte() }
        // 57 = 表1「名称」：被中继保护板的蓝牙名（不是本机设备名，见 MeterReading.relayBoardName）
        "LB-PACK".forEachIndexed { i, c -> data[57 + i] = c.code.toByte() }
        val r = p.onData(lanbaoFrame(1, data))!!
        assertEquals(48.0, r.totalVoltage)
        // 原始 Total_Current=+500 表示放电；项目边界统一为 -5.0 A。
        assertEquals(-5.0, r.current)
        assertEquals(80, r.soc)
        // 原始 Realtime_Power=+240 W 表示放电；项目边界统一为 -240 W。
        assertEquals(-240, r.power)
        assertEquals(4.2, r.maxCell)
        assertEquals(4.18, r.minCell)
        assertEquals(0.02, r.deltaCell)
        assertEquals("彦阳保护板", r.relayBoardBrand)
        assertEquals("LB-PACK", r.relayBoardName)
        assertEquals("AA:BB:CC:11:22:33", r.relayBoardMac)
    }

    @Test
    fun lanbao_remaining_capacity_uses_official_ah_scale() {
        val data = ByteArray(111)
        // 官方 Remaining_Capacity: decimalPlaces=5，主界面直接按 Ah 显示。
        // 113.0 Ah → 11_300_000；此前的实现多除 1000，会算成 0.113 Ah。
        putBE(data, 15, 4, 11_300_000)
        val r = LanBaoProtocol().onData(lanbaoFrame(1, data))!!
        assertEquals(113.0, r.remainCapAh)
    }

    @Test
    fun lanbao_zero_voltage_difference_is_a_valid_reading() {
        val data = ByteArray(111)
        putBE(data, 82, 2, 4180)
        putBE(data, 84, 2, 4180)
        // 偏移 86 的 voltageDifference 保持 0：均衡良好时 0.000 V 是合法读数，不能显示 "--"
        val r = LanBaoProtocol().onData(lanbaoFrame(1, data))!!
        assertEquals(0.0, r.deltaCell)
    }

    @Test
    fun lanbao_rejects_bad_crc_or_foreign_frame() {
        val p = LanBaoProtocol()
        assertNull(p.onData(byteArrayOf(0x7E, 0x01, 0x11)))
        // 正确帧但故意破坏 CRC → 必须拒绝
        val data = ByteArray(111)
        val bad = lanbaoFrame(1, data).also { it[it.size - 3] = (it[it.size - 3] + 1).toByte() }
        assertNull(p.onData(bad))
    }

    // ---- 陆行 EM2APP ----

    @Test
    fun luxing_poll_frames_match_em02_commands() {
        val p = LuXingProtocol()
        // 官方 EM02.js：40 00/89、40 92/54、42 00/45、41 52/48（每拍 4 条）
        val expected = listOf(
            byteArrayOf(0x01, 0x03, 0x0F, 0xA0.toByte(), 0x00, 0x59, 0x86.toByte(), 0xC6.toByte()),
            byteArrayOf(0x01, 0x03, 0x0F, 0xFC.toByte(), 0x00, 0x36, 0x06, 0xF8.toByte()),
            byteArrayOf(0x01, 0x03, 0x10, 0x68, 0x00, 0x2D, 0x00, 0xCB.toByte()),
            byteArrayOf(0x01, 0x03, 0x10, 0x38, 0x00, 0x30, 0xC0.toByte(), 0xD3.toByte()),
        )
        assertEquals(4, p.nextPollFrames().size)
        expected.forEachIndexed { i, e -> assertTrue(p.nextPollFrames()[i].contentEquals(e)) }
    }

    @Test
    fun luxing_decodes_realtime_len108() {
        val p = LuXingProtocol()
        val d = ByteArray(108)
        var i = 0
        fun u8(v: Int) { d[i++] = v.toByte() }
        fun i8(v: Int) { d[i++] = v.toByte() }
        fun u16(v: Int) { d[i++] = v.toByte(); d[i++] = (v ushr 8).toByte() }
        fun i16(v: Int) = u16(if (v < 0) v + 0x10000 else v)
        fun u32(v: Long) { u16((v and 0xFFFF).toInt()); u16(((v ushr 16) and 0xFFFF).toInt()) }
        u8(4)                     // cellNum
        u8(1)                     // batType
        u8(1); i8(68)             // mosTemp：原始 68 − 40 = 28℃
        u8(0); i8(0)              // 均衡温度 0 路
        u8(0)                     // rsv
        u8(2); i8(60); i8(61); repeat(6) { i8(0) }   // batTemps：原始 60/61 − 40 = 20/21℃
        u8(0); u8(1)              // min/max temp idx
        u8(0); i8(0)              // validMaxTemp/minTemp
        i16(240)                  // power
        u32(48000)                // 系统电压 mV → 48.0V
        u32(12345)                // 系统电流 /100 → 123.45A
        u16(4200); u16(4190); u16(4180); u16(4210)   // 单体 /1000
        repeat(60 - 2 * 4) { u8(0) }
        u8(3); u8(2)              // max/min 电压下标
        u16(4210); u16(4180)      // validMax/Min 电压
        u16(0); u16(0)            // 最大充/放电流
        u8(0); u8(0)              // 死区
        u16(1000)                 // 额定容量 /10 → 100.0Ah
        u16(500)                  // actualCapacity：官方界面/CSV 都不用，解析层也不采用（见下）
        u8(80)                    // SOC
        u8(100)                   // SOH
        assertEquals(108, i)
        val r = p.onData(modbusResp(d))!!
        assertEquals(48.0, r.totalVoltage)
        // 原始 systemCurrent=+12345 表示放电；项目边界统一为 -123.45 A。
        assertEquals(-123.45, r.current)
        // 原始 systemPower=+240 W 表示放电；项目边界统一为 -240 W。
        assertEquals(-240, r.power)
        assertEquals(80, r.soc)
        assertEquals(100.0, r.totalCapAh)
        // 剩余容量 = SOC × 额定容量（官方 EM02.js `(q/100*j).toFixed(1)`），**不是**帧里的
        // actualCapacity——真机那个寄存器恒等于额定值，照搬会让「剩余容量」永远等于「总容量」
        assertEquals(80.0, r.remainCapAh)
        assertEquals(4, r.cells!!.size)
        assertEquals(4.21, r.maxCell)
        assertEquals(4.18, r.minCell)
        assertEquals(28.0, r.temps!!.first { it.first == "MOS" }.second)
        assertEquals(20.0, r.temps!!.first { it.first == "T1" }.second)
        assertEquals(21.0, r.temps!!.first { it.first == "T2" }.second)
    }

    @Test
    fun luxing_unconnected_cell_keeps_original_index() {
        val data = ByteArray(108)
        data[0] = 4                                  // cellNum
        putLE(data, 30, 2, 4200)
        putLE(data, 32, 2, 4190)
        putLE(data, 34, 2, 0xFFFF)                   // 第 3 串未接
        putLE(data, 36, 2, 4210)
        val r = LuXingProtocol().onData(modbusResp(data))!!
        assertEquals(3, r.cells!!.size)
        assertEquals(4, r.cellCount, "帧声明的总串数要保留，供界面补占位格")
        assertEquals(listOf(1, 2, 4), r.cellIndices, "未接串不能把后面的串号前移")
        assertEquals(4.2, r.cells!![0], 1e-9)
        assertEquals(4.19, r.cells!![1], 1e-9)
        assertEquals(4.21, r.cells!![2], 1e-9)
    }

    @Test
    fun luxing_relay_vendor_names_cover_newer_boards() {
        val expected = mapOf(16 to "比亚迪", 17 to "亿纬", 25 to "星恒", 33 to "新能安", 34 to "美顺")
        for ((id, name) in expected) {
            val data = ByteArray(90)
            data[50] = id.toByte()
            val r = LuXingProtocol().onData(modbusResp(data))!!
            assertEquals(name, r.relayBoardBrand, "vendorId=$id")
        }
    }

    @Test
    fun luxing_realtime_sentinels_become_null() {
        val p = LuXingProtocol()
        val d = ByteArray(108)
        var i = 0
        fun u8(v: Int) { d[i++] = v.toByte() }
        fun i8(v: Int) { d[i++] = v.toByte() }
        fun u16(v: Int) { d[i++] = v.toByte(); d[i++] = (v ushr 8).toByte() }
        fun u32(v: Long) { u16((v and 0xFFFF).toInt()); u16(((v ushr 16) and 0xFFFF).toInt()) }
        u8(1); u8(0)                 // cellNum=1, batType
        u8(0); i8(0)                 // mosTemp 0 路
        u8(0); i8(0)                 // balaTemp 0 路
        u8(0); u8(0)                 // rsv / batTempNum=0
        repeat(8) { i8(0) }          // batTemps
        u8(0); u8(0); u8(0); i8(0)   // 温度下标/限值
        u16(0x7FFF)                  // power 未上报
        u32(0xFFFFFFFFL)             // 电压未上报
        u32(0x7FFFFFFFL)             // 电流未上报（哨兵是 0x7FFFFFFF）
        u16(0xFFFF)                  // 单体未接
        repeat(60 - 2 * 1) { u8(0) }
        u8(0); u8(0)                 // max/min 下标
        u16(0xFFFF); u16(0xFFFF)     // 最高/最低单体未上报
        u16(0); u16(0)               // 充/放电流
        u8(0); u8(0)                 // 死区
        u16(0xFFFF); u16(0xFFFF)     // 容量未上报
        u8(0); u8(0)                 // soc / soh
        assertEquals(108, i)
        val r = p.onData(modbusResp(d))!!
        assertNull(r.totalVoltage)
        assertNull(r.current)
        assertNull(r.power)
        assertNull(r.totalCapAh)
        assertNull(r.remainCapAh)
        assertNull(r.maxCell)
        // 显式空列表（不是 null）：本帧没有任何单体/温度，合并层要把上一帧的旧值清掉
        assertTrue(r.cells!!.isEmpty())
        assertTrue(r.cellIndices!!.isEmpty())
        assertTrue(r.temps!!.isEmpty())
    }

    @Test
    fun luxing_decodes_bms_data_len90() {
        val p = LuXingProtocol()

        val d = ByteArray(90)
        var i = 0
        fun u8(v: Int) { d[i++] = v.toByte() }
        fun u16(v: Int) { d[i++] = v.toByte(); d[i++] = (v ushr 8).toByte() }
        fun u32(v: Long) { u16((v and 0xFFFF).toInt()); u16(((v ushr 16) and 0xFFFF).toInt()) }
        u8(1); u8(1)              // bmsBound / bmsConnected
        u16(0); u16(0)            // Tx/Rx
        u16(0); u16(0)            // rpm/speed
        u16(0); u16(0)            // tempIn/ntc
        u16(0); u16(0)            // cal
        u32(48000)                // 中继板自报 48.0V——**不采用**（见下）
        u8(0); u8(0)              // localSoc/skip
        u16(0)                    // localcap
        u8(0); u8(0)              // localCellNum/BatType
        repeat(11) { u16(0) }     // ocv
        u8(2)                     // BoundBmsVendorID = 蚂蚁
        "ANT-BLE".forEach { u8(it.code) }; repeat(33 - 7) { u8(0) }
        listOf(0xAA, 0xBB, 0xCC, 0x11, 0x22, 0x33).forEach { u8(it) }
        assertEquals(90, i)
        val r = p.onData(modbusResp(d))!!
        // 总电压只认 108 实时帧：90 帧的 batTotalVolt 是中继那块保护板自报的数，
        // 两套测量不一致，写进去会让界面在 600ms 一拍里来回跳（官方首页/CSV 也都不用这一路）
        assertNull(r.totalVoltage)
        assertEquals("蚂蚁保护板", r.relayBoardBrand)
        assertEquals("AA:BB:CC:11:22:33", r.relayBoardMac)
        assertEquals("ANT-BLE", r.relayBoardName)
    }

    // ---- 家族/能力 ----

    @Test
    fun protocol_selection_and_caps() {
        assertTrue(MeterProtocol.forFamily(DeviceFamily.LanBao) is LanBaoProtocol)
        assertTrue(MeterProtocol.forFamily(DeviceFamily.LuXing) is LuXingProtocol)
        assertNull(MeterProtocol.forFamily(DeviceFamily.Ant))
        assertEquals(DeviceCapabilities.LanBao, DeviceCapabilities.forFamily(DeviceFamily.LanBao))
        assertTrue(DeviceCapabilities.LuXing.perCellVoltage)
    }

    // ---- helpers ----

    /**
     * 真机实录（EM2APP-A581，2026-10-15 19:41，整车静置）：
     * 额定容量与 actualCapacity 两处**都是 0x046A = 113.0Ah**，SOC 83%。
     * 官方口径的剩余容量 = 113.0 × 83% = 93.79Ah；若照搬 actualCapacity 就会显示 113.0。
     */
    @Test
    fun luxing_real_frame_remaining_capacity_is_soc_times_rated() {
        val frame = hexStr(
            "01 03 6C 14 00 00 00 00 00 00 04 40 40 40 40 00 00 00 00 00 00 40 40 07 00 36 37 01 00 0A 00 00 00 8D 0F 93 0F " +
            "8E 0F 8E 0F 8E 0F 8F 0F 93 0F 94 0F 8F 0F 8E 0F 8E 0F 90 0F 92 0F 8F 0F 90 0F 8E 0F 8F 0F 8E 0F 8E 0F 93 0F 00 " +
            "00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 07 94 0F 8D 0F 00 00 00 00 00 00 6A 04 6A 04 53 64 " +
            "96 0F"
        )
        val r = LuXingProtocol().onData(frame)!!
        assertEquals(83, r.soc)
        val total = r.totalCapAh!!
        val remain = r.remainCapAh!!
        assertEquals(113.0, total, 1e-9, "额定容量 0x046A/10")
        assertEquals(93.79, remain, 1e-9, "剩余容量必须是 SOC×额定容量，不是帧里恒等于额定值的 actualCapacity")
        assertTrue(remain < total, "车辆静置、SOC 83% 时剩余容量不该等于总容量")
        assertEquals(79.67, r.totalVoltage!!, 1e-9)
        // 帧里 T1~T4 原始字节 0x40=64，官方口径减 40 → 24℃
        assertEquals(List(4) { "T${it + 1}" to 24.0 }, r.temps)
    }

    // ---- 通知分片 / 有符号值 / 快照就绪 ----

    @Test
    fun meter_live_reading_flag_ignores_relay_cycle_and_table2_frames() {
        // 90/96/表2 这类增量帧不能把 hasData 置真，否则界面会先显示 0.0 V / 0%
        assertFalse(MeterReading(relayBoardName = "ANT-BLE", cycles = 12, totalCapAh = 113.0).hasLiveReading)
        assertTrue(MeterReading(soc = 80).hasLiveReading)
        assertTrue(MeterReading(totalVoltage = 48.0).hasLiveReading)
        assertTrue(MeterReading(current = -1.2).hasLiveReading)
    }

    @Test
    fun default_notification_api_keeps_whole_frame_callers() {
        val reading = MeterReading(totalVoltage = 48.0)
        val protocol = object : MeterProtocol {
            override val family = DeviceFamily.LuXing
            override val caps = DeviceCapabilities.LuXing
            override fun nextPollFrames(): List<ByteArray> = emptyList()
            override fun onData(bytes: ByteArray): MeterReading? = if (bytes.isEmpty()) null else reading
        }
        assertEquals(listOf(reading), protocol.onNotification(byteArrayOf(1)))
        assertTrue(protocol.onNotification(byteArrayOf()).isEmpty())
        protocol.reset()
        assertFalse(protocol.snapshotReady)
    }

    @Test
    fun luxing_signed_current_and_power_keep_sentinels() {
        for (rawCurrent in listOf(-12345, -100, -1, Int.MIN_VALUE, 0, Int.MAX_VALUE - 1)) {
            val reading = LuXingProtocol().onData(luxingRealtime(rawCurrent = rawCurrent, rawPower = -240))!!
            assertEquals(-rawCurrent.toDouble() / 100.0, reading.current, "current raw=$rawCurrent")
            // 原始 -240 W 表示充电；统一口径后功率与电流同向为 +240 W。
            assertEquals(240, reading.power)
        }
        for (power in listOf(-1, Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt() - 1)) {
            val expected = if (power == 32767) null else -power
            assertEquals(expected, LuXingProtocol().onData(luxingRealtime(rawPower = power))!!.power, "power raw=$power; canonical charge-positive")
        }
        val sentinel = LuXingProtocol().onData(luxingRealtime(rawCurrent = Int.MAX_VALUE, rawPower = 32767))!!
        assertNull(sentinel.current)
        assertNull(sentinel.power)
        assertEquals("充电", LuXingProtocol().onData(luxingRealtime(rawCurrent = -100))!!.battState)
        assertEquals("放电", LuXingProtocol().onData(luxingRealtime(rawCurrent = 100))!!.battState)
    }

    @Test
    fun lanbao_signed_current_power_and_temperature_extrema() {
        for (raw in listOf(-12345, -100, -1, Int.MIN_VALUE, 0, Int.MAX_VALUE)) {
            val reading = LanBaoProtocol().onData(lanbaoTable1(rawCurrent = raw, rawPower = raw))!!
            assertEquals(-raw.toDouble() / 100.0, reading.current, "current raw=$raw")
            // 蓝宝原始功率与原始电流同号；协议边界统一翻转为充电正、放电负。
            assertEquals(-raw, reading.power, "power raw=$raw; canonical charge-positive")
        }
        for (temp in listOf(-1, -128, 127)) {
            val reading = LanBaoProtocol().onData(lanbaoTable1(rawTemp = temp))!!
            assertEquals(listOf("温度" to temp.toDouble()), reading.temps)
        }
        assertEquals("充电", LanBaoProtocol().onData(lanbaoTable1(rawCurrent = -100))!!.battState)
        assertEquals("放电", LanBaoProtocol().onData(lanbaoTable1(rawCurrent = 100))!!.battState)
    }

    @Test
    fun notifications_split_at_every_boundary() {
        for (frames in listOf(luxingReadingFrames(), lanbaoReadingFrames())) {
            val luxing = (frames.first()[0].toInt() and 0xFF) == 1
            for (frame in frames) {
                val expected = newProtocol(luxing).onData(frame)!!
                for (split in 0..frame.size) {
                    val protocol = newProtocol(luxing)
                    val first = protocol.onNotification(frame.copyOfRange(0, split))
                    if (split < frame.size) assertTrue(first.isEmpty(), "size=${frame.size}, split=$split")
                    val second = protocol.onNotification(frame.copyOfRange(split, frame.size))
                    assertEquals(listOf(expected), first + second, "size=${frame.size}, split=$split")
                }
            }
        }
    }

    @Test
    fun notifications_in_twenty_byte_chunks_emit_all_tables() {
        for (luxing in listOf(true, false)) {
            val frames = if (luxing) luxingReadingFrames() else lanbaoReadingFrames()
            val stream = joinFrames(frames)
            val protocol = newProtocol(luxing)
            val actual = ArrayList<MeterReading>()
            for (offset in stream.indices step 20) {
                actual.addAll(protocol.onNotification(stream.copyOfRange(offset, minOf(offset + 20, stream.size))))
            }
            val expected = frames.map { newProtocol(luxing).onData(it)!! }
            assertEquals(expected, actual)
            assertTrue(protocol.snapshotReady)
        }
    }

    @Test
    fun coalesced_notifications_emit_ordered_separate_patches_and_keep_suffix() {
        for (luxing in listOf(true, false)) {
            val frames = if (luxing) luxingReadingFrames() else lanbaoReadingFrames()
            val expected = frames.map { newProtocol(luxing).onData(it)!! }
            val protocol = newProtocol(luxing)
            val stream = joinFrames(frames)
            assertEquals(expected, protocol.onNotification(stream))
            assertTrue(protocol.snapshotReady)
            assertTrue(protocol.onNotification(byteArrayOf()).isEmpty())
            protocol.reset()
            assertFalse(protocol.snapshotReady)
            assertEquals(expected, protocol.onNotification(stream + frames.first().copyOfRange(0, 2)))
            assertEquals(listOf(expected.first()), protocol.onNotification(frames.first().copyOfRange(2, frames.first().size)))
            // A single oversized notification must not discard later complete frames.
            assertEquals(expected + expected, newProtocol(luxing).onNotification(stream + stream))
        }
    }

    @Test
    fun noise_is_dropped_and_reset_discards_partial_prefixes() {
        for (luxing in listOf(true, false)) {
            val frames = if (luxing) luxingReadingFrames() else lanbaoReadingFrames()
            val expected = frames.map { newProtocol(luxing).onData(it)!! }
            val noise = ByteArray(4096) { 0x55.toByte() }
            val rejectedHeader = if (luxing) byteArrayOf(1, 3, 7)
                else byteArrayOf(0xFA.toByte(), 0x50, 0, 0, 0x18)
            val protocol = newProtocol(luxing)
            assertTrue(protocol.onNotification(noise + rejectedHeader + frames.first().copyOfRange(0, 1)).isEmpty())
            assertEquals(listOf(expected.first()), protocol.onNotification(frames.first().copyOfRange(1, frames.first().size)))
            protocol.reset()
            assertTrue(protocol.onNotification(frames.last().copyOfRange(0, 2)).isEmpty())
            protocol.reset()
            assertTrue(protocol.onNotification(frames.last().copyOfRange(2, frames.last().size)).isEmpty())
            assertFalse(protocol.snapshotReady)
            assertEquals(expected, protocol.onNotification(joinFrames(frames)))
            assertTrue(protocol.snapshotReady)
        }
    }

    @Test
    fun luxing_consumes_valid_information_and_exceptions_without_readings() {
        val info = modbusResp(ByteArray(178))
        val exception = hexStr("01 83 02 C0 F1")
        assertEquals(183, info.size)
        for (ignored in listOf(info, exception)) {
            for (split in 0..ignored.size) {
                val protocol = LuXingProtocol()
                assertTrue(protocol.onNotification(ignored.copyOfRange(0, split)).isEmpty())
                assertTrue(protocol.onNotification(ignored.copyOfRange(split, ignored.size)).isEmpty())
                assertFalse(protocol.snapshotReady)
                assertEquals(listOf(LuXingProtocol().onData(luxingRealtime())!!), protocol.onNotification(luxingRealtime()))
            }
        }
        val frames = luxingReadingFrames()
        val expected = frames.map { LuXingProtocol().onData(it)!! }
        val protocol = LuXingProtocol()
        assertEquals(expected, protocol.onNotification(info + exception + joinFrames(frames)))
        assertTrue(protocol.snapshotReady)
    }

    @Test
    fun luxing_rejects_corrupt_frames_without_completing_snapshot() {
        val frames = luxingReadingFrames()
        val expected = frames.map { LuXingProtocol().onData(it)!! }
        for (index in frames.indices) {
            // Independently damage payload, CRC low byte, and CRC high byte.
            for (offset in listOf(3, frames[index].lastIndex - 1, frames[index].lastIndex)) {
                val bad = frames[index].copyOf().also { it[offset] = (it[offset].toInt() xor 1).toByte() }
                val protocol = LuXingProtocol()
                assertNull(protocol.onData(bad), "frame=$index, corrupt offset=$offset")
                assertTrue(protocol.onNotification(bad).isEmpty())
                frames.filterIndexed { other, _ -> other != index }.forEach { protocol.onNotification(it) }
                assertFalse(protocol.snapshotReady, "A corrupt block must not complete the snapshot")
                assertEquals(listOf(expected[index]), protocol.onNotification(frames[index]))
                assertTrue(protocol.snapshotReady)
            }
        }
        val frame = frames.first()
        assertNull(LuXingProtocol().onData(frame + byteArrayOf(0)), "onData requires exactly one frame")
    }

    @Test
    fun luxing_bad_crc_resynchronizes_without_losing_following_frames() {
        val frames = luxingReadingFrames()
        val expected = frames.map { LuXingProtocol().onData(it)!! }
        // A false long-frame or exception header overlaps the next valid frame.
        for (prefix in listOf(hexStr("01 03 B2"), hexStr("01 83 02"))) {
            val stream = prefix + joinFrames(frames)
            for (split in 0..stream.size) {
                val protocol = LuXingProtocol()
                val actual = protocol.onNotification(stream.copyOfRange(0, split)) +
                    protocol.onNotification(stream.copyOfRange(split, stream.size))
                assertEquals(expected, actual, "split=$split, prefix size=${prefix.size}")
                assertTrue(protocol.snapshotReady)
            }
        }
    }

    @Test
    fun luxing_readiness_requires_valid_voltage_bms_and_cycles_since_reset() {
        val protocol = LuXingProtocol()
        assertFalse(protocol.snapshotReady)
        assertNull(protocol.onData(luxingRealtime().copyOfRange(0, 112)))
        protocol.onData(luxingBms())
        protocol.onData(luxingCycle())
        protocol.onData(luxingRealtime(rawVoltage = 0xFFFFFFFFL))
        assertFalse(protocol.snapshotReady)
        protocol.onData(luxingRealtime(rawVoltage = 0))
        assertTrue(protocol.snapshotReady, "零电压是有效读数，不增设官方没有的非零判据")
        protocol.onData(luxingRealtime())
        assertTrue(protocol.snapshotReady)
        protocol.reset()
        assertFalse(protocol.snapshotReady)
        protocol.onData(luxingRealtime())
        protocol.onData(luxingCycle())
        assertFalse(protocol.snapshotReady)
        protocol.onData(luxingBms())
        assertTrue(protocol.snapshotReady)
    }

    @Test
    fun lanbao_accepts_complete_lengths_despite_reflected_id_or_unvalidated_header_fields() {
        for (frame in listOf(lanbaoTable1(), lanbaoTable2())) {
            val expected = LanBaoProtocol().onData(frame)!!
            for (reflected in listOf(0, 1, 2, 255)) {
                val modified = withLanbaoCrc(frame.copyOf().also {
                    it[2] = 0x7E; it[3] = 0x33
                    it[5] = 0x12; it[6] = 0x34
                    it[13] = reflected.toByte()
                })
                assertEquals(expected, LanBaoProtocol().onData(modified))
                assertEquals(listOf(expected), LanBaoProtocol().onNotification(modified))
                val split = minOf(130, modified.size - 1)
                val protocol = LanBaoProtocol()
                assertTrue(protocol.onNotification(modified.copyOfRange(0, split)).isEmpty())
                assertEquals(listOf(expected), protocol.onNotification(modified.copyOfRange(split, modified.size)))
            }
        }
    }

    @Test
    fun lanbao_rejects_crc_header_command_tail_and_unsupported_lengths() {
        val frame = lanbaoTable1()
        val invalid = listOf(
            frame.copyOf().also { it[0] = 0 },
            withLanbaoCrc(frame.copyOf().also { it[0] = 0 }),
            withLanbaoCrc(frame.copyOf().also { it[1] = 0 }),
            withLanbaoCrc(frame.copyOf().also { it[4] = 0x18 }),
            frame.copyOf().also { it[it.size - 1] = 0 },
            frame.copyOf().also { it[it.size - 3] = (it[it.size - 3].toInt() xor 1).toByte() },
            frame.copyOfRange(0, frame.size - 1),
            lanbaoFrame(1, ByteArray(110)),
            lanbaoFrame(2, ByteArray(133)),
            lanbaoFrame(1, ByteArray(135)),
        )
        for (bad in invalid) {
            val protocol = LanBaoProtocol()
            assertNull(protocol.onData(bad), "bad size=${bad.size}")
            assertTrue(protocol.onNotification(bad).isEmpty())
            assertFalse(protocol.snapshotReady)
        }
        val table2 = lanbaoTable2()
        val protocol = LanBaoProtocol()
        val badCrc = frame.copyOf().also { it[it.size - 2] = (it[it.size - 2].toInt() xor 1).toByte() }
        assertEquals(listOf(LanBaoProtocol().onData(table2)!!), protocol.onNotification(badCrc + table2))
        assertFalse(protocol.snapshotReady)
        assertEquals(listOf(LanBaoProtocol().onData(frame)!!), protocol.onNotification(frame))
        assertTrue(protocol.snapshotReady)
    }

    @Test
    fun lanbao_crc_framing_does_not_split_at_payload_e5() {
        val frame = withLanbaoCrc(lanbaoTable1().also { it[16 + 60] = 0xE5.toByte() })
        val protocol = LanBaoProtocol()
        assertTrue(protocol.onNotification(frame.copyOfRange(0, 77)).isEmpty())
        assertEquals(listOf(LanBaoProtocol().onData(frame)!!), protocol.onNotification(frame.copyOfRange(77, frame.size)))
    }

    @Test
    fun lanbao_reset_preserves_secret_poll_schedule_but_requires_both_tables_again() {
        val protocol = LanBaoProtocol("123456")
        val requests = List(4) { protocol.nextPollFrames().single() }
        assertEquals(listOf(1, 1, 1, 1), requests.map { it[13].toInt() and 0xFF })
        protocol.onData(lanbaoTable2())
        assertFalse(protocol.snapshotReady)
        protocol.onData(lanbaoTable1())
        assertTrue(protocol.snapshotReady)
        protocol.reset()
        assertFalse(protocol.snapshotReady)
        val fifth = protocol.nextPollFrames().single()
        assertEquals(2, fifth[13].toInt() and 0xFF)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), (7..12).map { fifth[it].toInt() and 0xFF })
        assertEquals(1, protocol.nextPollFrames().single()[13].toInt() and 0xFF)
        protocol.onData(lanbaoTable1())
        assertFalse(protocol.snapshotReady)
        protocol.onData(lanbaoTable2())
        assertTrue(protocol.snapshotReady)
        protocol.setSecret("654321")
        assertTrue(protocol.snapshotReady)
    }

    // ---- ⑤ 补全：蓝宝表2 的设备信息（此前只取了容量与循环） ----

    @Test
    fun lanbao_table2_device_info_is_decoded() {
        val r = LanBaoProtocol().onData(lanbaoTable2())!!
        assertEquals("SN-2026-0001", r.serialNo)
        assertEquals("HW1.2", r.hwVersion)
        assertEquals("SW3.4", r.swVersion)
        assertEquals("磷酸铁锂", r.batteryType)
        assertEquals(20, r.cellCount)
        // 原有字段不受影响
        assertEquals(100.0, r.totalCapAh)
        assertEquals(123, r.cycles)
    }

    @Test
    fun lanbao_battery_type_uses_its_own_code_table() {
        // 官方 Battery_Type.options：1=三元锂 / 2=磷酸铁锂 / 3=铅酸电池（小整数），
        // **与保护板实时帧的 0xFAFx 编码是两套码表**（docs/13 §13.5），不能互相套用
        fun type(code: Int) = LanBaoProtocol().onData(lanbaoTable2(batteryTypeCode = code))!!.batteryType
        assertEquals("三元锂", type(1))
        assertEquals("磷酸铁锂", type(2))
        assertEquals("铅酸电池", type(3))
        // 未定义码不猜，显示 "--"（尤其不能用保护板那套 0xFAF1/0xFAF2 去套）
        assertNull(type(0))
        assertNull(type(10))
    }

    @Test
    fun lanbao_table2_cell_count_out_of_range_is_dropped() {
        // 串数 0 或超范围（脏数据/未接电池）时不给值，避免身份区显示「0 串」
        fun cells(code: Int): Int? {
            val data = ByteArray(134)
            data[47] = code.toByte()
            return LanBaoProtocol().onData(lanbaoFrame(2, data))!!.cellCount
        }
        assertEquals(20, cells(20))
        assertNull(cells(0))
        assertNull(cells(200))
    }

    private fun newProtocol(luxing: Boolean): MeterProtocol = if (luxing) LuXingProtocol() else LanBaoProtocol()

    private fun luxingReadingFrames() = listOf(luxingRealtime(), luxingBms(), luxingCycle())
    private fun lanbaoReadingFrames() = listOf(lanbaoTable1(), lanbaoTable2())
    private fun joinFrames(frames: List<ByteArray>): ByteArray = frames.fold(byteArrayOf()) { bytes, frame -> bytes + frame }

    private fun luxingRealtime(
        rawCurrent: Int = 500,
        rawPower: Int = 240,
        rawVoltage: Long = 48000L,
    ): ByteArray {
        val data = ByteArray(108)
        data[0] = 1
        putLE(data, 20, 2, rawPower.toLong())
        putLE(data, 22, 4, rawVoltage)
        putLE(data, 26, 4, rawCurrent.toLong())
        putLE(data, 30, 2, 4200)
        putLE(data, 92, 2, 4200)
        putLE(data, 94, 2, 4180)
        putLE(data, 102, 2, 1000)
        data[106] = 80
        return modbusResp(data)
    }

    private fun luxingBms(): ByteArray {
        val data = ByteArray(90)
        data[50] = 2
        "ANT-BLE".forEachIndexed { i, c -> data[51 + i] = c.code.toByte() }
        return modbusResp(data)
    }

    private fun luxingCycle(): ByteArray {
        val data = ByteArray(96)
        putLE(data, 0, 2, 123)
        return modbusResp(data)
    }

    private fun lanbaoTable1(rawCurrent: Int = 500, rawPower: Int = 240, rawTemp: Int = 25): ByteArray {
        val data = ByteArray(111)
        putBE(data, 0, 2, 4800)
        putBE(data, 2, 4, rawCurrent)
        putBE(data, 6, 2, 800)
        data[14] = rawTemp.toByte()
        putBE(data, 19, 4, rawPower)
        putBE(data, 82, 2, 4200)
        putBE(data, 84, 2, 4180)
        putBE(data, 86, 2, 20)
        return lanbaoFrame(1, data)
    }

    private fun lanbaoTable2(batteryTypeCode: Int = 2): ByteArray {
        val data = ByteArray(134)
        // 设备信息区（createParamNew.js createTableTwo 的 startAddress/readLength）：
        // 序列号(0,16 ascii) 硬件版本(16,8) 软件版本(24,8) 电池类型(46,1) 串数(47,1) 容量(48,4) 循环(57,2)
        putAscii(data, 0, "SN-2026-0001")
        putAscii(data, 16, "HW1.2")
        putAscii(data, 24, "SW3.4")
        data[46] = batteryTypeCode.toByte()
        data[47] = 20
        putBE(data, 48, 4, 100000)
        putBE(data, 57, 2, 123)
        return lanbaoFrame(2, data)
    }

    private fun putAscii(d: ByteArray, off: Int, s: String) {
        s.encodeToByteArray().copyInto(d, off)
    }

    private fun withLanbaoCrc(frame: ByteArray): ByteArray {
        val crc = lanbaoCrc(frame.copyOfRange(0, frame.size - 3))
        frame[frame.size - 3] = (crc ushr 8).toByte()
        frame[frame.size - 2] = crc.toByte()
        return frame
    }

    private fun putLE(data: ByteArray, offset: Int, length: Int, value: Long) {
        for (i in 0 until length) data[offset + i] = (value ushr (8 * i)).toByte()
    }

    private fun hexStr(s: String) =
        s.trim().split(' ', '\n').filter { it.isNotBlank() }.map { it.toInt(16).toByte() }.toByteArray()

    private fun lanbaoFrame(dataNumber: Int, data: ByteArray): ByteArray {
        val head = ByteArray(16)
        head[0] = 0xFA.toByte(); head[1] = 0x50.toByte(); head[4] = 0x15
        head[13] = dataNumber.toByte()
        val body = head + data
        val crc = lanbaoCrc(body)
        return body + byteArrayOf((crc ushr 8).toByte(), (crc and 0xFF).toByte(), 0xE5.toByte())
    }

    private fun lanbaoCrc(b: ByteArray): Int {
        var v = 0xFFFF
        for (x in b) {
            v = v xor (x.toInt() and 0xFF)
            repeat(8) { v = if (v and 1 != 0) (v ushr 1) xor 49960 else v ushr 1 }
        }
        return v and 0xFFFF
    }

    private fun modbusResp(data: ByteArray): ByteArray {
        val f = byteArrayOf(0x01, 0x03, data.size.toByte()) + data
        val crc = modbusCrc16(f)
        return f + byteArrayOf((crc and 0xFF).toByte(), ((crc ushr 8) and 0xFF).toByte())
    }

    private fun putBE(d: ByteArray, off: Int, len: Int, v: Int) {
        for (i in 0 until len) d[off + i] = ((v shr (8 * (len - 1 - i))) and 0xFF).toByte()
    }
}
