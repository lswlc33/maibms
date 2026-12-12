package io.github.lswlc33.maibms.protocol.meter

import io.github.lswlc33.maibms.data.DeviceCapabilities
import io.github.lswlc33.maibms.transport.DeviceFamily

/**
 * 蓝宝电量计（`BlueBabe`）：自定义 `FA 50` 帧 + 私有 CRC（`utils/modbus/modebusRtu.js` `_execute`）。
 *
 * 读帧：`FA 50 <dst=0x28> <src=0xA0> <cmd=0x15> 00 09 <匹配码6> <数据号> <起始> <长度> <CRC2> E5`
 * （匹配码默认 `06 06 06 06 06 06`，6 位数字密码）。应答：`<16 字节头> <数据区> <CRC2> E5`，
 * 字段按 `pages/index/createParamNew.js` 的 `startAddress/readLength/decimalPlaces` 在数据区里取。
 *
 * 表1（dataNumber=1）给：总压/总流/SOC/温度/剩余容量/功率/最高·最低单串/压差/绑定保护板名称·MAC·类型。
 * 表2（dataNumber=2）给：设备序列号/版本/电池类型/串数/容量/循环次数。
 *
 * ⚠️ 字段的量纲（decimalPlaces）取自反编译常量；多字节字段按**大端**解析（`hexToDecimalism` 未反转）。
 * 上线前需真机核对（见 Plan §11）。
 */
class LanBaoProtocol(secret: String? = null) : MeterProtocol {
    override val family = DeviceFamily.LanBao
    override val caps = DeviceCapabilities.LanBao

    /** 6 字节匹配码；默认全 6（官方 `globalData.matchCode`） */
    private var match = byteArrayOf(6, 6, 6, 6, 6, 6)
    private var index = 0
    private val notificationBuffer = MeterNotificationBuffer(153, ::notificationFrameLength)
    private var receivedTable1 = false
    private var receivedTable2 = false

    /**
     * 两条读帧**只与匹配码有关**，预先建好复用。
     *
     * 原先每拍现建：`ArrayList<Int>`（每字节装箱）+ 逐位算 CRC，而内容一个字都不变。
     * 返回的是共享数组：调用方（传输层）只读它并自行分片复制，不修改。
     * 字段必须声明在 `init` 之前——Kotlin 按声明顺序初始化，放后面会被初始值覆盖。
     */
    private var table1Frame: ByteArray = ByteArray(0)
    private var table2Frame: ByteArray = ByteArray(0)

    private fun rebuildFrames() {
        table1Frame = readFrame(dataNumber = 1, start = 0, len = 111)
        table2Frame = readFrame(dataNumber = 2, start = 0, len = 134)
    }

    override val snapshotReady: Boolean
        get() = receivedTable1 && receivedTable2

    override fun reset() {
        notificationBuffer.clear()
        receivedTable1 = false
        receivedTable2 = false
    }

    override fun onNotification(bytes: ByteArray): List<MeterReading> =
        notificationBuffer.append(bytes).mapNotNull { onData(it) }

    private fun notificationFrameLength(bytes: ByteArray, size: Int): Int {
        if ((bytes[0].toInt() and 0xFF) != 0xFA) return -1
        if (size < 2) return 0
        if ((bytes[1].toInt() and 0xFF) != 0x50) return -1
        if (size < 5) return 0
        if ((bytes[4].toInt() and 0xFF) != 0x15) return -1
        if (size < 130) return 0

        // 回显数据号只决定尝试顺序；长度和 CRC 成立时允许另一张完整表。
        val preferred = if ((bytes[13].toInt() and 0xFF) == 2) 153 else 130
        val fallback = if (preferred == 130) 153 else 130
        if (size >= preferred && isReadResponse(bytes, preferred)) return preferred
        if (size >= fallback && isReadResponse(bytes, fallback)) return fallback
        return if (size < 153) 0 else -1
    }

    init {
        setSecret(secret)
    }

    override fun setSecret(secret: String?) {
        val s = secret?.trim()?.replace(" ", "")?.replace(":", "")?.replace("-", "")
        when {
            s == null -> Unit
            s.isEmpty() -> match = byteArrayOf(6, 6, 6, 6, 6, 6)
            // 12 位十六进制 = 6 字节（官方"固定匹配码"就是这种形态，如 18 21 A3 3B 45 56）
            s.length == 12 && s.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' } ->
                match = ByteArray(6) { i -> s.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
            // 6 位数字 = 逐位字节（官方默认 06 06 06 06 06 06）
            s.length == 6 && s.all { it.isDigit() } ->
                match = ByteArray(6) { i -> s[i].digitToInt().toByte() }
        }
        rebuildFrames()
    }

    override fun initialFrames(): List<ByteArray> = emptyList()

    /**
     * 官方每轮读**两张表**（`getInfo()` = getTableInfoOne → getTableInfoTwo，逐条等应答）。
     * 这里做分频：表1（总压/电流/SOC/温度/单体，仪表盘主数据）**每拍**读；
     * 表2（容量/循环/设备信息）**每 5 拍**读一次——既保证主数据跟手，又避免一拍照发两帧。
     */
    override fun nextPollFrames(): List<ByteArray> {
        index++
        return if (index % 5 == 0) listOf(table2Frame) else listOf(table1Frame)
    }

    override fun onData(bytes: ByteArray): MeterReading? {
        if (!isReadResponse(bytes, bytes.size)) return null
        val data = bytes.copyOfRange(16, bytes.size - 3)
        // 完整支持长度决定表类型，不强制要求回显数据号一致。
        return when (data.size) {
            111 -> decodeTable1(data).also { receivedTable1 = true }
            134 -> decodeTable2(data).also { receivedTable2 = true }
            else -> null
        }
    }

    private fun isReadResponse(bytes: ByteArray, size: Int): Boolean {
        if (size != 130 && size != 153) return false
        if ((bytes[0].toInt() and 0xFF) != 0xFA || (bytes[1].toInt() and 0xFF) != 0x50) return false
        if ((bytes[4].toInt() and 0xFF) != 0x15) return false
        if ((bytes[size - 1].toInt() and 0xFF) != 0xE5) return false
        // CRC 覆盖除「CRC 2 字节 + E5」外的全部字节；不推测 plen/地址或增强 CRC。
        val calc = crcCheck(bytes, 0, size - 3)
        val stored = ((bytes[size - 3].toInt() and 0xFF) shl 8) or (bytes[size - 2].toInt() and 0xFF)
        return calc == stored
    }

    /** 表1：见 createParamNew.js createTableOne */
    private fun decodeTable1(d: ByteArray): MeterReading {
        val voltage = raw(d, 0, 2) / 100.0                 // Total_Voltage (dec 2)
        // 蓝宝原始电流/功率方向与本项目相反；边界统一为充电正、放电负。
        val current = -raw(d, 2, 4, signed = true).toDouble() / 100.0 // Total_Current (dec 2, signed)
        val soc = raw(d, 6, 2) / 10                        // SOC_Estimate (dec 1)
        val temp = raw(d, 14, 1, signed = true)            // Current_Temperature
        // 官方主界面直接把这个值当 Ah 显示（`Remaining_Capacity.value.toFixed(2) + "Ah"`），
        // decimalPlaces=5 只除一次 1e5。字段元数据里的 "mAh" 与官方自己的显示矛盾；从量程看
        // u32/1e5 上限是 42949，若单位是 mAh 最大只有 42.9 Ah，放不下大电池包——它实际就是 Ah。
        val remainCap = raw(d, 15, 4) / 100000.0
        val power = -raw(d, 19, 4, signed = true)          // Realtime_Power (W), 与统一电流方向同向
        val hiCell = raw(d, 82, 2) / 1000.0                // highestVoltage (dec 3)
        val loCell = raw(d, 84, 2) / 1000.0                // lowestVoltage
        val diff = raw(d, 86, 2) / 1000.0                  // voltageDifference
        val boundName = ascii(d, 57, 25)                   // 被中继保护板的蓝牙名（官方字段名「名称」）
        val boardBrand = boardBrandName(raw(d, 50, 1))     // 电池保护板类型
        val boardMac = macString(d, 51, 6)                 // 被中继保护板的 MAC
        return MeterReading(
            totalVoltage = voltage,
            current = current,
            power = power,
            soc = soc,
            remainCapAh = remainCap,
            temps = listOf("温度" to temp.toDouble()),
            maxCell = hiCell.takeIf { hiCell > 0 },
            minCell = loCell.takeIf { loCell > 0 },
            deltaCell = diff,   // 0.000 V 是均衡良好的合法读数，不能当“无值”
            battState = when {
                current > 0.3 -> "充电"
                current < -0.3 -> "放电"
                else -> "静置"
            },
            relayBoardBrand = boardBrand,
            // 「名称」是中继那块板的名字，不是本机设备名（官方视图层不引用这个字段）→ 只进中继卡
            relayBoardName = boundName.takeIf { it.isNotBlank() },
            relayBoardMac = boardMac,
        )
    }

    /** 表1 `communicationMethod`：1=蚂蚁保护板 2=彦阳保护板 3=极空保护板 4=嘉佰达保护板 */
    private fun boardBrandName(code: Int): String? = when (code) {
        1 -> "蚂蚁保护板"
        2 -> "彦阳保护板"
        3 -> "极空保护板"
        4 -> "嘉佰达保护板"
        else -> null
    }

    private fun macString(d: ByteArray, off: Int, n: Int): String? {
        val parts = (0 until n).map { i ->
            val b = if (off + i < d.size) d[off + i].toInt() and 0xFF else 0
            b.toString(16).padStart(2, '0').uppercase()
        }
        return if (parts.all { it == "00" }) null else parts.joinToString(":")
    }

    /**
     * 表2（`createParamNew.js createTableTwo`，startAddress/readLength 照抄）：
     * 设备序列号(0,16 ascii)｜硬件版本(16,8 ascii)｜软件版本(24,8 ascii)｜设备编码(32,8)｜
     * 电池类型(46,1)｜电池串数(47,1)｜电池容量(48,4 dec3)｜循环次数(57,2)。
     *
     * 此前只取容量与循环，序列号/版本/电池类型/串数虽在同一帧里却没解析——现在一并取出，
     * 写进身份区（见 [MeterReading] 的设备信息字段）。
     */
    private fun decodeTable2(d: ByteArray): MeterReading {
        val cap = raw(d, 48, 4) / 1000.0
        val cycles = raw(d, 57, 2)
        val cells = raw(d, 47, 1)
        return MeterReading(
            totalCapAh = cap.takeIf { cap > 0 },
            cycles = cycles,
            serialNo = ascii(d, 0, 16).takeIf { it.isNotBlank() },
            hwVersion = ascii(d, 16, 8).takeIf { it.isNotBlank() },
            swVersion = ascii(d, 24, 8).takeIf { it.isNotBlank() },
            batteryType = batteryTypeName(raw(d, 46, 1)),
            cellCount = cells.takeIf { it in 1..64 },
        )
    }

    /**
     * 表2 `Battery_Type`（偏移 46，1 字节）：官方 `SelectParam.options` 只定义了三项。
     * 未定义码返回 null（显示 "--"），不猜——它与保护板实时帧的 `0xFAFx` 编码是两套码表，
     * 不能互相套用（docs/13 §13.5 的 64241 系是保护板的口径）。
     */
    private fun batteryTypeName(code: Int): String? = when (code) {
        1 -> "三元锂"
        2 -> "磷酸铁锂"
        3 -> "铅酸电池"
        else -> null
    }

    // ---- 组帧 ----
    private fun readFrame(dataNumber: Int, start: Int, len: Int): ByteArray {
        val f = ArrayList<Int>(22)
        f += 0xFA; f += 0x50; f += 0x28; f += 0xA0; f += 0x15; f += 0x00; f += 0x09
        match.forEach { f += (it.toInt() and 0xFF) }
        f += (dataNumber and 0xFF); f += (start and 0xFF); f += (len and 0xFF)
        val crc = crcCheck(f)
        f += ((crc ushr 8) and 0xFF); f += (crc and 0xFF)
        f += 0xE5
        return ByteArray(f.size) { (f[it] and 0xFF).toByte() }
    }

    /**
     * 私有 CRC：`crc.js crcCheck`（init 0xFFFF，多项式 0xC328 的反射形式 / 0x49960）。
     */
    private fun crcCheck(bytes: List<Int>): Int {
        var v = 0xFFFF
        for (b in bytes) {
            v = v xor (b and 0xFF)
            repeat(8) {
                v = if (v and 1 != 0) (v ushr 1) xor 49960 else v ushr 1
            }
        }
        return v and 0xFFFF
    }

    /** 对 ByteArray 的 [from, to) 段做同样的 CRC（应答校验用） */
    private fun crcCheck(bytes: ByteArray, from: Int, to: Int): Int {
        var v = 0xFFFF
        for (i in from until to) {
            v = v xor (bytes[i].toInt() and 0xFF)
            repeat(8) {
                v = if (v and 1 != 0) (v ushr 1) xor 49960 else v ushr 1
            }
        }
        return v and 0xFFFF
    }

    // ---- 数据区取值（大端，按 startAddress/readLength） ----
    private fun raw(d: ByteArray, off: Int, len: Int, signed: Boolean = false): Int {
        var v = 0
        for (i in 0 until len) {
            v = (v shl 8) or (if (off + i < d.size) d[off + i].toInt() and 0xFF else 0)
        }
        // 4 字节累积到 Int 时已经有符号；1 shl 32 会回绕成 1，不能再减。
        if (signed && len in 1..3) {
            val bits = len * 8
            val signBit = 1 shl (bits - 1)
            if (v and signBit != 0) v -= (1 shl bits)
        }
        return v
    }

    private fun ascii(d: ByteArray, off: Int, n: Int): String {
        val sb = StringBuilder()
        for (i in 0 until n) {
            val c = if (off + i < d.size) d[off + i].toInt() and 0xFF else 0
            if (c == 0) break
            if (c in 32..126) sb.append(c.toChar())
        }
        return sb.toString().trim()
    }
}
