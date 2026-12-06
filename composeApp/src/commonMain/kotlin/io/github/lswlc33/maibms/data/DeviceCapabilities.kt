package io.github.lswlc33.maibms.data

import io.github.lswlc33.maibms.transport.DeviceFamily
import kotlinx.serialization.Serializable

/**
 * 设备能力位：某设备（家族）能提供哪些数据。
 *
 * 首页/详情按它**显隐**卡片与字段——有能力才显示真实值，没能力整块隐藏，
 * 避免出现一堆读不到的 "--" 或误导性的空卡（电量计三家都没有保护/告警位）。
 *
 * 取值依据官方小程序解包（见 [Plan/电量计兼容-开发计划.md] §6）。
 */
@Serializable
data class DeviceCapabilities(
    /** 保护/告警位域（蚂蚁实时帧才有；两家电量计都没有） */
    val protectAlarm: Boolean = true,
    /** 充电/放电 MOS 状态 */
    val mos: Boolean = true,
    /** 均衡状态/位图 */
    val balance: Boolean = true,
    /** 逐串单体电压 */
    val perCellVoltage: Boolean = true,
    /** 多路温度（MOS/均衡/多探头） */
    val multiTemp: Boolean = true,
    /** 扩展时间字段（充电/放电剩余、本次充电时长、上次充电间隔、运行时间） */
    val extTimes: Boolean = true,
    /** 权限等级（蚂蚁专有校验） */
    val permission: Boolean = true,
    val controlCharge: Boolean = true,
    val controlDischarge: Boolean = true,
    val controlBalance: Boolean = true,
    /** 逐串单体最多支持的串数（0 = 不支持逐串） */
    val maxCells: Int = 32,
    /**
     * 总电压的显示小数位。
     *
     * 跟官方走：蚂蚁保护板与蓝宝官方都按 2 位小数显示（蓝宝 `Total_Voltage` 表项
     * `decimalPlaces:2`），**陆行 EM02 官方首页是 1 位**（`(systemVoltage/1e3).toFixed(1)`）——
     * 电量计自测电压的末位本来就有几十毫伏的测量噪声，多显示一位只是让数字一直抖。
     */
    val voltageDecimals: Int = 2,
    val readOnly: Boolean = false,
    /** MOS 原因码、历史事件与身份区地址均为蚂蚁专有。 */
    val antDetails: Boolean = true,
    val runtime: Boolean = true,
    val cycleCapacity: Boolean = true,
    val cycleCount: Boolean = false,
    val capacity: Boolean = true,
    val stateOfHealth: Boolean = true,
    val settings: Boolean = true,
) {
    companion object {
        /** 蚂蚁保护板：全能力（与现状一致） */
        val Board = DeviceCapabilities()

        val YanYang = DeviceCapabilities(
            permission = false, controlCharge = false, controlDischarge = false,
            controlBalance = false, maxCells = 25, readOnly = true, antDetails = false,
            cycleCapacity = false, cycleCount = true,
        )

        /** 国轩：JBD 定制兼容假设，先保持严格只读能力边界。 */
        val Guoxuan = DeviceCapabilities(
            permission = false, controlCharge = false, controlDischarge = false,
            controlBalance = false, maxCells = 32, extTimes = false, readOnly = true,
            antDetails = false, runtime = false, cycleCapacity = false,
            cycleCount = true, stateOfHealth = false, settings = false
        )

        val Jbd = DeviceCapabilities(
            permission = false, controlCharge = false, controlDischarge = false,
            controlBalance = false, maxCells = 32, extTimes = false, readOnly = true,
            antDetails = false, runtime = false, cycleCapacity = false,
            cycleCount = true, stateOfHealth = false,
        )

        val Jikong = DeviceCapabilities(
            permission = false, controlCharge = false, controlDischarge = false,
            controlBalance = false, maxCells = 32, extTimes = false, readOnly = true,
            antDetails = false, runtime = true, cycleCapacity = false,
            cycleCount = true,
        )

        val Yadi = Jbd.copy(
            maxCells = 24, mos = false, protectAlarm = false, balance = false,
            multiTemp = false, capacity = false, stateOfHealth = false,
        )

        val Mingtang = Jbd.copy(maxCells = 32, mos = false, protectAlarm = false, cycleCount = true)

        /** 仅识别/广播读数，未确认的蓝牙协议不提供控制或参数入口。 */
        val DiscoveryOnly = DeviceCapabilities(
            protectAlarm = false, mos = false, balance = false,
            perCellVoltage = false, multiTemp = false, extTimes = false,
            permission = false, controlCharge = false, controlDischarge = false,
            controlBalance = false, maxCells = 0, readOnly = true, antDetails = false,
            runtime = false, cycleCapacity = false, capacity = false,
            stateOfHealth = false, settings = false,
        )

        /** 蓝宝电量计：无保护/告警、无 MOS/均衡、无逐串、仅 1 路温度、无扩展时间、无权限、无控制 */
        val LanBao = DeviceCapabilities(
            protectAlarm = false, mos = false, balance = false,
            perCellVoltage = false, multiTemp = false, extTimes = false,
            permission = false, controlCharge = false, controlDischarge = false,
            controlBalance = false, maxCells = 0,
            readOnly = true, antDetails = false, runtime = false, cycleCapacity = false,
            cycleCount = true, stateOfHealth = false, settings = false,
        )

        /** 陆行电量计（EM2APP）：有逐串单体(≤30)与多路温度；无保护/告警、无 MOS/均衡、无扩展时间、无权限、无控制 */
        val LuXing = DeviceCapabilities(
            protectAlarm = false, mos = false, balance = false,
            perCellVoltage = true, multiTemp = true, extTimes = false,
            permission = false, controlCharge = false, controlDischarge = false,
            controlBalance = false, maxCells = 30,
            voltageDecimals = 1,   // 官方首页 `(systemVoltage/1e3).toFixed(1)`
            readOnly = true, antDetails = false, runtime = false, cycleCapacity = false,
            cycleCount = true, stateOfHealth = false, settings = false,
        )

        fun forFamily(f: DeviceFamily): DeviceCapabilities = when (f) {
            DeviceFamily.YanYang -> YanYang
            DeviceFamily.Jbd -> Jbd
            DeviceFamily.Guoxuan -> Guoxuan
            DeviceFamily.Jikong -> Jikong
            DeviceFamily.Yadi -> Yadi
            DeviceFamily.Mingtang -> Mingtang
            DeviceFamily.Xingheng, DeviceFamily.Zhiba, DeviceFamily.Shanchong, DeviceFamily.Xiaoha -> DiscoveryOnly
            DeviceFamily.LanBao -> LanBao
            DeviceFamily.LuXing -> LuXing
            else -> Board
        }
    }
}
