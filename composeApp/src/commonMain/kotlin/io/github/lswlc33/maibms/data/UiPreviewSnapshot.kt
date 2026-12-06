package io.github.lswlc33.maibms.data

import io.github.lswlc33.maibms.protocol.board.BoardReading
import io.github.lswlc33.maibms.protocol.board.BoardSetting
import io.github.lswlc33.maibms.transport.DeviceFamily
import kotlin.math.roundToInt

/** 可选品牌预设；快照不入库，不启动扫描或连接。 */
class UiPreviewPreset internal constructor(
    val key: String,
    val label: String,
    val family: DeviceFamily,
    private val value: BmsSnapshot,
) {
    fun snapshot(): BmsSnapshot = value
}

/**
 * UI 预览：每个有名品牌一项静态示例，保留旧截图的 snapshot()/DEVICE_NAME/ID。
 * 给「设置 → 外观 → UI 预览」用——没接保护板时也能看一整套真实排版的界面。
 *
 * 品牌示例只填相应 decoder 已实现的字段；旧样本为 21 串三元锂 114Ah。
 * 数据自洽（单体×串数≈总压、最高−最低=压差），用于检查 UI 在不同数值/长度下的表现。
 */
object UiPreview {

    const val DEVICE_NAME = "UI 预览 · 72114 锂电池"
    const val ID = -1L   // 内置快照的固定 id：永不入库（AppStore 快照 id 都是正数）


    /** 每个有名家族各一项；示例值按已实现的 decoder 字段构造，并非真机实录。 */
    val presets: List<UiPreviewPreset> by lazy {
        listOf(antPreset(), yanYangPreset(), jbdPreset(), guoxuanPreset(), jikongPreset(), yadiPreset(),
            discoveryPreset(-106, "xingheng", "星恒星蓝 · 仅品牌识别", DeviceFamily.Xingheng), mingtangPreset(),
            discoveryPreset(-108, "zhiba", "智霸锂电 · 仅品牌识别", DeviceFamily.Zhiba),
            discoveryPreset(-109, "shanchong", "闪充智行 · 仅品牌识别", DeviceFamily.Shanchong),
            xiaohaPreset(), lanBaoPreset(), luXingPreset())
    }

    private fun antPreset(): UiPreviewPreset {
        val cells = cellVoltages(21, 3800)
        val voltage = packVoltage(cells)
        val status = boardStatus(BoardReading(
            totalVoltage = voltage, current = 12.4, power = (voltage * 12.4).roundToInt(),
            soc = 67, totalCapAh = 117.0, remainCapAh = 78.39, soh = 98,
            totalCycleAh = 68, runtimeSec = 1_049_175, remainDischargeMin = 379,
            battState = "放电", chMos = true, disMos = true, balancing = false, balanceBits = 0, cells = cells,
            temps = listOf("MOS" to 38.0, "均衡" to 31.0, "T1" to 28.0, "T2" to 29.0),
            protectPairs = emptyList(), alarmPairs = emptyList(),
            statePairs = listOf(19 to "电池放电中标志", 23 to "充电MOS开", 24 to "放电MOS开"),
            identity = mapOf("hwVersion" to "MAIBMS-HW-1.2", "swVersion" to "MAIBMS-SW-1.0.0", "batteryType" to "三元锂"),
        )).copy(permissionLevel = 3, lastChargeGapSec = 5037, availableFields = null)
        // ANT 0x11 保留设备原始电流/功率方向；其他 decoder 在边界统一为充电正、放电负。
        val capacityUah = 117_000_000
        return preset(-101, "ant", "蚂蚁 · 72117 · 67%", DeviceFamily.Ant, status,
            identity = mapOf("hwVersion" to status.hwVersion, "swVersion" to status.swVersion,
                "boot" to "MAIBMS-BOOT-1.0.0", "packId" to "72117-UI-PREVIEW"),
            params = PREVIEW_PARAMS + mapOf(162 to (capacityUah and 0xFFFF), 164 to (capacityUah ushr 16)))
    }

    private fun yanYangPreset(): UiPreviewPreset {
        val cells = cellVoltages(20, 3780)
        val voltage = packVoltage(cells, 1000)
        return boardPreset(-102, "yanyang", "彦阳 · 7240 · 72%", DeviceFamily.YanYang, BoardReading(
            totalVoltage = voltage, current = -5.6, power = (voltage * -5.6).roundToInt(),
            soc = 72, totalCapAh = 40.0, remainCapAh = 28.8, soh = 97, cycles = 42,
            runtimeSec = 1_036_800, remainChargeMin = 0, remainDischargeMin = 309,
            battState = "放电", chMos = true, disMos = true, balancing = false, balanceBits = 0, cells = cells,
            temps = listOf("MOS" to 38.0, "均衡" to 34.0, "T1" to 28.0, "T2" to 29.0),
            protectPairs = emptyList(), alarmPairs = emptyList(),
            statePairs = listOf(0 to "放电回路吸合", 1 to "充电回路吸合"),
            identity = mapOf("protocol" to "YYBMS B", "model" to "YY-BCU20", "productName" to "7240",
                "hwVersion" to "1.01", "swVersion" to "1.42", "boot" to "1.09", "batteryType" to "三元锂",
                "cellCount" to "20", "temperatureCount" to "4"),
            settings = listOf(BoardSetting("yy.balanceVoltage", "均衡启动电压", "4100", "mV", "均衡参数"),
                BoardSetting("yy.balanceDifference", "均衡启动压差", "20", "mV", "均衡参数")),
        ))
    }

    private fun jbdPreset(): UiPreviewPreset {
        val cells = cellVoltages(16, 3950)
        val voltage = packVoltage(cells)
        return boardPreset(-103, "jbd", "嘉佰达 · 6040 · 78%", DeviceFamily.Jbd, BoardReading(
            totalVoltage = voltage, current = -4.8, power = (voltage * -4.8).roundToInt(),
            soc = 78, totalCapAh = 40.0, remainCapAh = 31.2, cycles = 66,
            battState = "放电", chMos = true, disMos = true, balancing = false, balanceBits = 0, cells = cells,
            temps = listOf("T1" to 29.0, "T2" to 30.0), protectPairs = emptyList(), alarmPairs = emptyList(),
            statePairs = listOf(0 to "充电 MOS 导通", 1 to "放电 MOS 导通"),
            identity = mapOf("model" to "SP16S", "swVersion" to "1.0", "cellCount" to "16", "temperatureCount" to "2",
                "productionDate" to "2025-04-18"),
            settings = listOf(BoardSetting("jbd.model", "设备型号", "SP16S"), BoardSetting("jbd.cellCount", "电芯串数", "16"),
                BoardSetting("jbd.nominalCapacity", "额定容量", "40.00", "Ah", "容量信息"),
                BoardSetting("jbd.cycles", "循环次数", "66", "次", "容量信息")),
        ))
    }

    private fun guoxuanPreset(): UiPreviewPreset {
        val cells = cellVoltages(16, 3890)
        val voltage = packVoltage(cells)
        return boardPreset(-114, "guoxuan", "国轩 · JBD 兼容 · 75%", DeviceFamily.Guoxuan, BoardReading(
            totalVoltage = voltage, current = -3.2, power = (voltage * -3.2).roundToInt(),
            soc = 75, totalCapAh = 40.0, remainCapAh = 30.0, cycles = 28,
            battState = "放电", chMos = true, disMos = true, balancing = false, balanceBits = 0, cells = cells,
            temps = listOf("T1" to 29.0, "T2" to 30.0), protectPairs = emptyList(), alarmPairs = emptyList(),
            statePairs = listOf(0 to "充电 MOS 导通", 1 to "放电 MOS 导通"),
            identity = mapOf("protocol" to "JBD-compatible DD A5", "model" to "GOTION-PREVIEW", "cellCount" to "16", "temperatureCount" to "2")
        ))
    }

    private fun jikongPreset(): UiPreviewPreset {
        val cells = cellVoltages(16, 3850)
        val voltage = packVoltage(cells, 1000)
        // JK02 没有已解析的 runtimeSec；运行时间仅由 JK04 提供。
        return boardPreset(-104, "jikong", "极空 · 6020 · 68%", DeviceFamily.Jikong, BoardReading(
            totalVoltage = voltage, current = 2.5, power = (voltage * 2.5).roundToInt(),
            soc = 68, totalCapAh = 20.0, remainCapAh = 13.6, soh = 96, cycles = 121,
            battState = "充电", chMos = true, disMos = true, balancing = false, cells = cells,
            temps = listOf("MOS" to 32.0, "T1" to 28.0, "T2" to 29.0, "MOS2" to 31.0),
            protectPairs = emptyList(), alarmPairs = emptyList(),
            statePairs = listOf(0 to "充电 MOS 导通", 1 to "放电 MOS 导通"),
            identity = mapOf("protocol" to "JK02 32S", "model" to "JK-B2A24S", "hwVersion" to "V11.0",
                "swVersion" to "V11.26", "deviceName" to "JK-PREVIEW"),
            settings = listOf(BoardSetting("jk.protocol", "协议", "JK02 32S"), BoardSetting("jk.model", "设备型号", "JK-B2A24S"),
                BoardSetting("jk.hwVersion", "硬件版本", "V11.0"), BoardSetting("jk.swVersion", "软件版本", "V11.26")),
        ))
    }

    private fun yadiPreset(): UiPreviewPreset {
        val cells = cellVoltages(16, 3980)
        // F403 只确认总压、SOC、循环、单体；容量等寄存器仍按原始值展示。
        return boardPreset(-105, "yadi", "亚迪 · 6020 · 82%", DeviceFamily.Yadi, BoardReading(
            totalVoltage = packVoltage(cells), soc = 82, cycles = 291, cells = cells,
            identity = mapOf("protocol" to "YADI-F403", "cellCount" to "16"),
            settings = listOf(BoardSetting("yadi.protection", "保护原始值", "0x00000000", group = "原始寄存器"),
                BoardSetting("yadi.fault", "故障原始值", "0x00", group = "原始寄存器"),
                BoardSetting("yadi.warning", "告警原始值", "0x000000", group = "原始寄存器"),
                BoardSetting("yadi.capacity", "容量寄存器原始值", "0x0000000000000000", group = "原始寄存器")),
        ))
    }

    private fun mingtangPreset(): UiPreviewPreset {
        val cells = cellVoltages(16, 3650)
        // TLV 13/15 同时存在才有净电流；不补造功率、MOS、循环、状态或告警。
        return boardPreset(-107, "mingtang", "明唐 · 6030 · 55%", DeviceFamily.Mingtang, BoardReading(
            totalVoltage = packVoltage(cells), current = -3.75, soc = 55, totalCapAh = 30.0, remainCapAh = 16.5,
            balancing = false, balanceBits = 0, cells = cells,
            temps = listOf("MOS" to 32.0, "BAT1" to 28.0, "BAT2" to 29.0),
            identity = mapOf("protocol" to "MINGTANG-TLV", "cellCount" to "16"),
            settings = listOf(BoardSetting("mingtang.cellCount", "电芯串数", "16", "串")),
        ))
    }

    private fun lanBaoPreset(): UiPreviewPreset = preset(-111, "lanbao", "蓝宝 · 7240 · 80%", DeviceFamily.LanBao,
        BmsStatus(hasData = true, totalVoltage = 78.0, current = -5.0, power = -390,
            soc = 80, totalCapAh = 40.0, remainCapAh = 32.0, cycles = 68, battState = "放电",
            temps = listOf("温度" to 29.0), maxCell = "3.912", minCell = "3.887", deltaCell = "0.025",
            relayBoardBrand = "彦阳保护板", relayBoardName = "YY-PREVIEW",
            availableFields = setOf("voltage", "current", "power", "soc", "capacity", "remaining", "cycles", "state")),
        // 蓝宝表2 身份只进 identity；没有逐串，也不能把中继板名当本机名。
        identity = mapOf("serialNo" to "LB-UI-PREVIEW", "hwVersion" to "1.0", "swVersion" to "2.0",
            "batteryType" to "三元锂", "cellCount" to "20"))

    private fun luXingPreset(): UiPreviewPreset {
        val cells = cellVoltages(16, 3985)
        val voltage = packVoltage(cells, 1000)
        val status = cellStatus(cells).copy(hasData = true, totalVoltage = voltage, current = -8.0,
            power = (voltage * -8.0).roundToInt(), soc = 85, totalCapAh = 45.0, remainCapAh = 45.0 * 85 / 100.0,
            cycles = 86, battState = "放电", temps = listOf("MOS" to 33.0, "均衡" to 29.0, "T1" to 28.0, "T2" to 29.0),
            relayBoardBrand = "明唐", relayBoardName = "MINGTANG-6045",
            availableFields = setOf("voltage", "current", "power", "soc", "capacity", "remaining", "cycles", "state"))
        // 108 帧只解析本机串数；178 帧尚未解析，版本、序列号、电池类型都留空。
        return preset(-112, "luxing", "陆行 · 6045 · 85%", DeviceFamily.LuXing, status, identity = mapOf("cellCount" to "16"))
    }

    private fun discoveryPreset(id: Long, key: String, label: String, family: DeviceFamily): UiPreviewPreset =
        preset(id, key, label, family, BmsStatus(availableFields = emptySet()))

    private fun xiaohaPreset(): UiPreviewPreset {
        val soc = requireNotNull(DeviceFamily.advertisedSoc("HBB20260001SOC073"))
        return preset(-110, "xiaoha", "小哈锂电 · 广播电量 73%", DeviceFamily.Xiaoha,
            BmsStatus(hasData = true, soc = soc, availableFields = setOf("soc")))
    }

    private fun boardPreset(id: Long, key: String, label: String, family: DeviceFamily, r: BoardReading): UiPreviewPreset =
        preset(id, key, label, family, boardStatus(r), r.identity, settings = r.settings.orEmpty())

    private fun preset(id: Long, key: String, label: String, family: DeviceFamily, status: BmsStatus,
        identity: Map<String, String> = emptyMap(), params: Map<Int, Int> = emptyMap(),
        settings: List<BoardSetting> = emptyList(),
    ): UiPreviewPreset = UiPreviewPreset(key, label, family, BmsSnapshot(
        id = id, deviceAddress = null, deviceName = label, timeLabel = "预设",
        status = status.copy(deviceName = label, connected = false), liveParams = params, identity = identity,
        family = family, capabilities = DeviceCapabilities.forFamily(family), boardSettings = settings))

    /** 与 MockBms.applyBoardReading 相同的缺项语义；纯变换，不触碰真实会话。 */
    private fun boardStatus(r: BoardReading): BmsStatus {
        val fields = buildSet {
            fun seen(name: String, value: Any?) { if (value != null) add(name) }
            seen("voltage", r.totalVoltage); seen("current", r.current); seen("power", r.power)
            seen("soc", r.soc); seen("capacity", r.totalCapAh); seen("remaining", r.remainCapAh)
            seen("soh", r.soh); seen("cycles", r.cycles); seen("cycleCapacity", r.totalCycleAh)
            seen("runtime", r.runtimeSec); seen("remainingTime", r.remainChargeMin ?: r.remainDischargeMin)
            seen("mos", r.chMos ?: r.disMos); seen("balance", r.balancing ?: r.balanceBits)
            seen("state", r.battState); seen("protection", r.protectPairs); seen("alarms", r.alarmPairs)
        }
        return cellStatus(r.cells.orEmpty(), r.balanceBits ?: 0).copy(hasData = r.hasLiveReading,
            totalVoltage = r.totalVoltage ?: 0.0, current = r.current ?: 0.0, power = r.power ?: 0, soc = r.soc ?: 0,
            totalCapAh = r.totalCapAh ?: 0.0, remainCapAh = r.remainCapAh ?: 0.0, soh = r.soh ?: 0,
            cycles = r.cycles ?: 0, totalCycleAh = r.totalCycleAh ?: 0,
            runtime = r.runtimeSec?.let(::runtimeText) ?: "--", remainChargeMin = r.remainChargeMin ?: 0,
            remainDischargeMin = r.remainDischargeMin ?: 0, battState = r.battState ?: "等待数据…",
            chMos = r.chMos?.let { if (it) "开启" else "关闭" } ?: "--",
            disMos = r.disMos?.let { if (it) "开启" else "关闭" } ?: "--",
            balance = r.balancing?.let { if (it) "均衡中" else "关闭" } ?: "--",
            chMosCode = if (r.chMos == true) 1 else 0, disMosCode = if (r.disMos == true) 1 else 0,
            balanceCode = if (r.balancing == true) 1 else 0,
            protectPairs = r.protectPairs.orEmpty(), alarmPairs = r.alarmPairs.orEmpty(),
            protectList = r.protectPairs.orEmpty().map { it.second }, alarmList = r.alarmPairs.orEmpty().map { it.second },
            statePairs = r.statePairs.orEmpty(), temps = r.temps.orEmpty(), availableFields = fields,
            hwVersion = r.identity["hwVersion"] ?: "--", swVersion = r.identity["swVersion"] ?: "--",
            batteryType = r.identity["batteryType"] ?: "--")
    }

    private fun cellStatus(voltages: List<Double?>, balanceBits: Long = 0): BmsStatus {
        val valid = voltages.mapIndexedNotNull { index, value -> value?.let { index to it } }
        val maxIndex = valid.maxWithOrNull(compareBy({ it.second }, { -it.first }))?.first
        val minIndex = valid.minWithOrNull(compareBy({ it.second }, { it.first }))?.first
        val values = valid.map { it.second }
        return BmsStatus(cells = voltages.mapIndexed { index, value -> CellV(index + 1, value ?: 0.0,
                index == maxIndex, index == minIndex, (balanceBits ushr index) and 1L != 0L, value == null) },
            maxCell = values.maxOrNull()?.let { "%.3f".fmt(it) } ?: "--",
            minCell = values.minOrNull()?.let { "%.3f".fmt(it) } ?: "--",
            avgCell = values.takeIf { it.isNotEmpty() }?.average()?.let { "%.3f".fmt(it) } ?: "--",
            deltaCell = values.takeIf { it.isNotEmpty() }?.let { "%.3f".fmt(it.max() - it.min()) } ?: "--",
            cellBalanceBits = balanceBits)
    }

    private fun cellVoltages(count: Int, baseMv: Int): List<Double> {
        val offsets = listOf(-4, -2, -1, 0, 1, 2, 4)
        return List(count) { (baseMv + offsets[it % offsets.size]) / 1000.0 }
    }

    private fun packVoltage(cells: List<Double>, scale: Int = 100): Double =
        (cells.sum() * scale).roundToInt().toDouble() / scale

    private fun runtimeText(sec: Long): String {
        val hms = listOf(sec % 86400 / 3600, sec % 3600 / 60, sec % 60).joinToString(":") { it.toString().padStart(2, '0') }
        return if (sec >= 86400) (sec / 86400).toString() + "天 " + hms else hms
    }

    /** 旧截图的 114Ah 样本；品牌下拉默认样本见 presets 首项。 */
    fun snapshot(): BmsSnapshot {
        val cells = listOf(
            4.178, 4.186, 4.212, 4.181, 4.190, 4.188, 4.175, 4.153, 4.184, 4.190, 4.187,
            4.182, 4.176, 4.189, 4.191, 4.185, 4.180, 4.186, 4.183, 4.188, 4.185,
        )
        val status = BmsStatus(
            deviceName = DEVICE_NAME,
            runtime = "12天 03:26:15",
            swVersion = "MAIBMS-SW-1.0.0",
            hwVersion = "MAIBMS-HW-1.2",
            batteryType = "三元锂",
            connected = false,
            hasData = true,
            permissionLevel = 3,
            soc = 76,
            totalCapAh = 114.0,
            remainCapAh = 86.6,
            soh = 98,
            cycles = 96,
            totalVoltage = 87.87,
            // 卡3 的口径：正=放电（进度条按放电功率推进）、负=充电（待机）。
            // 预设是「放电中」，功率取正才能把换挡条画出来；早先配 -1090 会让进度条恒为 0，
            // 与「放电」状态自相矛盾
            current = 12.4,
            power = 1090,
            // 卡3 小灰字：放电剩余与电流/容量自洽（86.6Ah ÷ 12.4A ≈ 6时59分）；
            // 充电侧未报 → "--"；上次充电间隔取真机样例值（ANT@BLE24CBUB 实测 5037s）
            thisChargeSec = 0,
            lastChargeGapSec = 5037,
            remainChargeMin = 0,
            remainDischargeMin = 419,
            maxCell = "4.212", minCell = "4.153", avgCell = "4.184", deltaCell = "0.059",
            totalCycleAh = 68,
            battState = "放电",
            // 充电 MOS 给一个「已断开且有原因」的状态码（2=单体过压），预置里就能看到
            // 卡2 的「关闭·单体过压」与详情弹窗的运行状态段；放电 MOS 正常开启、均衡走自动均衡
            chMos = "关闭", disMos = "开启", balance = "均衡中",
            chMosCode = 2, disMosCode = 1, balanceCode = 4,
            protectList = emptyList(),
            alarmList = listOf("放电过流告警"),
            protectPairs = emptyList(),
            alarmPairs = listOf(11 to "放电过流告警"),
            // 运行状态位：与上面的「放电中 + 放电 MOS 开」自洽
            statePairs = listOf(19 to "电池放电中", 24 to "放电MOS开"),
            temps = listOf("MOS" to 41.0, "均衡" to 33.0, "T1" to 28.5, "T2" to 31.2, "T3" to 29.8, "T4" to 27.6),
            cells = cells.mapIndexed { i, v ->
                CellV(
                    index = i + 1, volt = v,
                    isMax = v == cells.max(), isMin = v == cells.min(),
                    balancing = i + 1 == 5 || i + 1 == 12,
                )
            },
            // 预设的归一化趋势形状：放电电流的锯齿 + 缓慢爬升的电压
            trendCurrent = (0 until 40).map { i -> (0.58f + 0.30f * kotlin.math.sin(i / 5.5f)).coerceIn(0f, 1f) },
            trendVolt = (0 until 40).map { i -> 0.72f + 0.22f * (i / 39f) },
        )
        return BmsSnapshot(
            id = ID,
            deviceAddress = null,
            deviceName = DEVICE_NAME,
            timeLabel = "预设",
            status = status,
            liveParams = PREVIEW_PARAMS,
            identity = mapOf(
                "boot" to "MAIBMS-BOOT-1.0.0",
                "codeKey" to "PREVIEW",
                "hwVersion" to "MAIBMS-HW-1.2",
                "swVersion" to "MAIBMS-SW-1.0.0",
                "packId" to "72114-UI-PREVIEW-0001",
            ),
            family = DeviceFamily.Ant,
            capabilities = DeviceCapabilities.Board,
        )
    }

    /** 参数区：沿用真机读回的一组实测值，容量改成 114Ah（162/164 是 u32 低/高字） */
    private val PREVIEW_PARAMS = mapOf(
        0 to 4300, 2 to 4250, 4 to 4400, 6 to 4300, 8 to 870, 10 to 860,
        12 to 2900, 14 to 3200, 16 to 2000, 18 to 2200, 20 to 10, 22 to 10,
        24 to 10, 26 to 10, 32 to 4250, 34 to 4200, 36 to 1008, 38 to 996,
        40 to 3200, 42 to 3300, 44 to 10, 46 to 10, 48 to 800, 50 to 700,
        56 to 60, 58 to 55, 60 to 60, 62 to 55, 64 to 80, 66 to 65,
        68 to 65534, 70 to 2, 72 to 65526, 74 to 65531,
        104 to 500, 106 to 5, 108 to 2000, 110 to 5, 112 to 3000, 114 to 1000,
        116 to 3000, 118 to 200, 124 to 45, 126 to 40, 128 to 150, 130 to 120,
        132 to 20, 134 to 10, 140 to 4300, 142 to 3900, 144 to 10, 146 to 2,
        148 to 180, 150 to 100, 152 to 0xFAF1, 154 to 20, 156 to 10, 158 to 3100,
        160 to 200, 162 to 10752, 164 to 1739,   // 114.0Ah = 114000000µAh 的低/高字
        174 to 4200, 176 to 4100,
        298 to 3900, 300 to 1800, 302 to 3547, 304 to 15, 306 to 0, 308 to 20,
        310 to 2998,
    )
}
