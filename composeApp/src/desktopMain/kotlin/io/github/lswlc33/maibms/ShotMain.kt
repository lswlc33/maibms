// 离屏截图工具（QA 专用，不进 APK）：把真实 App 组合渲染成 PNG，不弹窗口、不需要显示器。
// 用法：./gradlew :composeApp:shot   ->  build/shots/seeded/run-*/*.png
//      SHOT_SIZE=360  -> 再按 360x640dp（MI6 窄屏）渲一套，文件名带 -360 后缀
//      SHOT_UI_SCALE=1.3 -> 按「界面大小」档位渲染（文件名带 -s130 后缀），用来复核四档排版
//      SHOT_REVIEW=1 -> 单独的 34 张滚动/弹层审阅集，输出 build/shots/review/run-*；不改变标准/合成集
//      SHOT_REVIEW=1 SHOT_SCENES=review-settings-about-light -> 仅复核指定审阅场景
//      SHOT_POPUPS=1 -> 35 张原生弹窗/长列表专项（七类 × 五档），输出 build/shots/popups/run-*
//      SHOT_POPUPS=1 SHOT_SCENES=popup-device-detail-s130 -> 仅复核指定专项场景
//      Desktop 系统/IME Insets 为 0；专项仅断言当前离屏视口，不代表 Android 手势区/键盘已验收。
// 默认用样例数据；SHOT_SEED=0 渲染无真实 BLE 的离线状态，输出到 build/shots/offline/run-*。
// 按 docs/05 的布局拼一帧协议合法的 20S 三元锂实时数据（数值取自真机实测），
// 走 FrameParser → RealtimeDecoder → MockBms 这条与真机完全相同的解码/回填路径。
package io.github.lswlc33.maibms

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import io.github.lswlc33.maibms.data.MockBms
import io.github.lswlc33.maibms.data.AppStore
import io.github.lswlc33.maibms.data.Bms
import io.github.lswlc33.maibms.data.BmsLog
import io.github.lswlc33.maibms.data.DeviceCapabilities
import io.github.lswlc33.maibms.data.DeviceProfile
import io.github.lswlc33.maibms.data.DeviceProfiles
import io.github.lswlc33.maibms.data.SnapshotCodec
import io.github.lswlc33.maibms.data.UiPreview
import io.github.lswlc33.maibms.protocol.board.BoardSetting
import io.github.lswlc33.maibms.transport.BleChannel
import io.github.lswlc33.maibms.transport.BmsTransport
import io.github.lswlc33.maibms.transport.DeviceFamily
import io.github.lswlc33.maibms.transport.LinkState
import io.github.lswlc33.maibms.transport.ScanDevice
import io.github.lswlc33.maibms.ui.App
import io.github.lswlc33.maibms.ui.DialogKind
import io.github.lswlc33.maibms.ui.Route
import io.github.lswlc33.maibms.ui.dashboardLayoutFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import io.github.lswlc33.maibms.protocol.Frame
import io.github.lswlc33.maibms.protocol.FrameParser
import io.github.lswlc33.maibms.protocol.Proto
import io.github.lswlc33.maibms.protocol.RealtimeDecoder
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pixel inputs remain exact even when their logical dp dimensions are fractional. */
internal data class ShotPixelSize(val widthPx: Int, val heightPx: Int)

internal data class ShotViewport(val pixels: ShotPixelSize, val density: Float) {
    val widthDp: Float get() = pixels.widthPx / density
    val heightDp: Float get() = pixels.heightPx / density
    val densityDpi: Int get() = (density * 160f).roundToInt()
}

internal fun parseShotPixelSizes(spec: String): List<ShotPixelSize> {
    require(spec.isNotBlank()) { "SHOT_PIXELS must contain at least one WxH size" }
    return spec.split('/').map { item ->
        val parts = item.trim().split('x', 'X')
        require(parts.size == 2) { "Invalid SHOT_PIXELS size: " + item }
        val width = parts[0].trim().toIntOrNull() ?: error("Invalid SHOT_PIXELS width: " + item)
        val height = parts[1].trim().toIntOrNull() ?: error("Invalid SHOT_PIXELS height: " + item)
        require(width > 0 && height > 0) { "SHOT_PIXELS dimensions must be positive: " + item }
        ShotPixelSize(width, height)
    }
}

internal fun viewportForPixels(pixels: ShotPixelSize, density: Float): ShotViewport {
    require(density.isFinite() && density > 0f) { "SHOT_DENSITY must be finite and positive" }
    require(pixels.widthPx > 0 && pixels.heightPx > 0) { "Pixel dimensions must be positive" }
    return ShotViewport(pixels, density)
}

internal fun coordinateClusters(values: List<Float>, tolerancePx: Float): List<List<Float>> {
    require(tolerancePx >= 0f)
    val groups = mutableListOf<MutableList<Float>>()
    values.sorted().forEach { value ->
        val current = groups.lastOrNull()
        if (current == null || value - current.last() > tolerancePx) groups.add(mutableListOf(value))
        else current.add(value)
    }
    return groups.map { it.toList() }
}

internal enum class RealDeviceRepairKind(val slug: String) {
    Dashboard("dashboard"), NearbySheet("nearby"),
    ProtectAlarmSheet("protect-alarm"), OfflineSettings("settings-offline"),
    NativeAdvanced("native-advanced"), PreviewStrip("preview-strip"),
}

internal val REAL_DEVICE_REPAIR_SCALES = listOf(0.7f, 0.85f, 1f, 1.15f, 1.3f)
internal data class RealDeviceRepairSpec(val name: String, val scale: Float, val kind: RealDeviceRepairKind)
internal val REAL_DEVICE_REPAIR_SCENES: List<RealDeviceRepairSpec> =
    REAL_DEVICE_REPAIR_SCALES.flatMap { scale ->
        RealDeviceRepairKind.values().map { kind ->
            RealDeviceRepairSpec("repair-" + kind.slug + "-s" + (scale * 100f).roundToInt(), scale, kind)
        }
    }

/** 默认 411x914 dp，density 2；尺寸环境变量仅影响离屏画布，不修改 App 布局约束。 */
private var shotW = 411f
private var shotH = 914f
private var shotDensity = 2f
private var shotPixelSize: ShotPixelSize? = null
private var shotSuffix = ""
private val DENSITY: Float get() = shotDensity
private fun sceneWidthPx(): Int = shotPixelSize?.widthPx ?: (shotW * DENSITY).toInt()
private fun sceneHeightPx(): Int = shotPixelSize?.heightPx ?: (shotH * DENSITY).toInt()

/**
 * QA 数据：按 docs/05-实时数据.md 的字节布局拼一帧 0x11 应答（真机 ANT@BLE24CBUB-3547 的实测值：
 * 20 串三元锂 113Ah、单体 ~4.26V、MOS/均衡 22℃）。只用于离屏渲染，不进 Android 包。
 * [powerW] 默认真机实测的 8W；卡3 背景进度条验收时由调用方抬到可见档位的功率。
 * [remainDisMin]/[lastGapSec] 进扩展段 88/82：真机待机帧实测 10584min / 5037s；
 * 调用方按当拍电流换算成自洽值（113Ah ÷ 电流）。
 */
private fun seedFrame(
    voltOffsetMilli: Int, currentTenth: Int, powerW: Int = 8,
    remainDisMin: Int = 0, lastGapSec: Long = 0,
    /** 充电 MOS 状态码（MosStateDict：1=开启、2=单体过压、12=开启失败…）——截图要看「关闭·原因」 */
    chMosCode: Int = 1,
    /** 均衡状态码（0=关闭、4=自动均衡…） */
    balState: Int = 0,
    /** 均衡位图（位 i = 第 i+1 串均衡中）：截图里带几串均衡，看单体网格右上角的绿点 */
    balBits: Long = 0L,
    /** 告警位域（u64 低 32 位）：用来在截图里带上运行状态位（bit19 放电中 / bit24 放电MOS开） */
    warnBits: Int = 0x0001,
): ByteArray {
    val n = 20; val m = 4
    val t0 = 28 + 2 * n + 2 * m
    val d = ByteArray(t0 + 78 + 24)
    fun u8(i: Int, v: Int) { d[i] = v.toByte() }
    fun u16(i: Int, v: Int) { d[i] = (v and 0xFF).toByte(); d[i + 1] = ((v shr 8) and 0xFF).toByte() }
    fun s16(i: Int, v: Int) = u16(i, v and 0xFFFF)
    fun u32(i: Int, v: Long) {
        for (k in 0 until 4) d[i + k] = ((v shr (8 * k)) and 0xFF).toByte()
    }
    u8(0, 2)                     // 当前权限 2 级
    u8(1, 3)                     // 待机
    u8(2, m); u8(3, n)
    u16(12, warnBits and 0xFFFF)
    u16(14, (warnBits ushr 16) and 0xFFFF)
    val cellMv = (0 until n).map { 4262 + (it % 5) + voltOffsetMilli }
    for (i in 0 until n) u16(28 + 2 * i, cellMv[i] and 0x1FFF)
    for (i in 0 until m) s16(28 + 2 * n + 2 * i, 22)
    s16(t0, 22); s16(t0 + 2, 22)                    // MOS / 均衡温度
    val totalV = (4262 * n) / 10 + voltOffsetMilli / 10 * n   // 0.01V 单位
    u16(t0 + 4, totalV)
    s16(t0 + 6, 1 + currentTenth)                   // 电流 0.1A
    u16(t0 + 8, 100); u16(t0 + 10, 100)             // SOC / SOH
    u8(t0 + 12, 1); u8(t0 + 13, chMosCode); u8(t0 + 14, balState)  // 放电MOS开 / 充电MOS / 均衡
    u8(t0 + 15, 0)
    u32(t0 + 16, 113_000_000L)                      // 物理容量 113.0Ah
    u32(t0 + 20, 112_999_861L)                      // 剩余容量
    u32(t0 + 24, 4_644_008L)                        // 累计循环容量（/1000 => 4644Ah）
    u32(t0 + 28, powerW.toLong())                   // 功率（W）
    u32(t0 + 32, 35_520_078L)                       // 运行时间 9:52
    u32(t0 + 36, balBits)                           // 均衡位图
    // 最高/最低/压差/平均按上面生成的单体算，图里高亮格才与数值自洽
    val maxIdx = cellMv.indices.maxByOrNull { cellMv[it] }!! + 1
    val minIdx = cellMv.indices.minByOrNull { cellMv[it] }!! + 1
    u16(t0 + 40, cellMv[maxIdx - 1]); u16(t0 + 42, maxIdx)
    u16(t0 + 44, cellMv[minIdx - 1]); u16(t0 + 46, minIdx)
    u16(t0 + 48, cellMv[maxIdx - 1] - cellMv[minIdx - 1]); u16(t0 + 50, cellMv.average().toInt())
    u16(t0 + 60, 0xFAF1)                            // 三元锂
    // 扩展段 78~89：本次充电时长 0 / 上次充电间隔 / 充电剩余 0 / 放电剩余（docs/05 §5.6）
    u32(t0 + 78, 0L)
    u32(t0 + 82, lastGapSec)
    u16(t0 + 86, 0)
    u16(t0 + 88, remainDisMin)
    return Frame.build(Proto.ADDR_MAIN, Proto.RSP_REALTIME, 0, d, 0)
}

/**
 * QA 用「已连接但静默」的传输：桌面端没有 BLE 后端，界面会一直停在未连接态，
 * 而写权限指示（可编辑/只读/权限不足）恰恰要按连接态区分 —— 截图里必须能看出真机上会长什么样。
 * 只报告链路状态，不产生任何应答，seed 进去的数据不会被覆盖。
 */
private class ShotTransport : BmsTransport {
    override val linkState = MutableStateFlow(LinkState.Idle)
    override val incoming = MutableSharedFlow<ByteArray>()
    override val supportsScan: Boolean get() = false
    override val activeChannel = MutableStateFlow<BleChannel?>(null)
    override val availableChannels = MutableStateFlow<List<BleChannel>>(emptyList())
    override val supportsChannelSwitch: Boolean get() = true

    override suspend fun connect(address: String?) {
        // 通信通道截图：模拟备用通道可用、当前使用备用 A。
        activeChannel.value = BleChannel.BackupA
        availableChannels.value = listOf(BleChannel.Default, BleChannel.BackupA, BleChannel.BackupB)
        linkState.value = LinkState.Connected
    }

    override suspend fun disconnect() {
        activeChannel.value = null
        availableChannels.value = emptyList()
        linkState.value = LinkState.Idle
    }

    override suspend fun write(frame: ByteArray) { /* 静默：不回灌帧，也不触发自动快照 */ }
    override suspend fun scan(onFound: (ScanDevice) -> Unit) {}

    /** 等仓库的异步收集器追上当前场景，不能把 transport 已更新当作页面已更新。 */
    suspend fun awaitRepositoryState(expectedLink: LinkState) = withTimeout(3_000L) {
        val repo = Bms.repository
        repo.linkState.first { it == expectedLink }
        repo.activeChannel.first { it == activeChannel.value }
        repo.availableChannels.first { it == availableChannels.value }
    }
}

private const val SHOT_ADDRESS = "F9:99:1B:2B:1B:70"

/** 参数区/身份区取真机读回值（0x02 分块读的实测结果） */
private fun seedParamsAndIdentity() {
    MockBms.connectedDeviceName.value = "ANT@BLE24CBUB-3547"
    MockBms.connected.value = true
    MockBms.applyPermission(2)
    MockBms.identity.value = mapOf(
        "boot" to "BT24CBUB-240616A", "hwVersion" to "24ZHE6TB130A",
        "swVersion" to "24CBUB02-240623C", "packId" to "024S050AH096V000956WHMQ4K2F6J45S",
        "codeKey" to "",
    )
    MockBms.liveParams.value = mapOf(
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
        160 to 200, 162 to 15936, 164 to 1724, 174 to 4200, 176 to 4100,
        298 to 3900, 300 to 1800, 302 to 3547, 304 to 15, 306 to 0, 308 to 20,
        310 to 2998
    )
}

/** 注入两拍（略有差异）以便趋势图能成线 */
private suspend fun seedUi(transport: ShotTransport) {
    Bms.repository.connectTo(SHOT_ADDRESS, DeviceFamily.Ant)
    transport.awaitRepositoryState(LinkState.Connected)
    MockBms.usingRealBle.value = true
    seedParamsAndIdentity()
    // 第二拍把功率抬到 1.5kW（电流 17.6A 与 85.24V 自洽）：1 档满格 + 2 档半格，一屏看到已走/正在走/未走三种格子。
    // 剩余时间同样按当拍电流换算：待机拍放真机实测值（10584min），放电拍 113Ah÷17.6A≈384min。
    // 这一拍同时带上⑤的样例：充电 MOS 状态码 2（单体过压 → 卡2 显示「关闭·单体过压」）、
    // 均衡 4（自动均衡）、均衡位图 5/12 两串（单体网格绿点样例，与 UI 预览快照同款）、
    // 告警位域加 bit19/24（运行状态位的样例，详情弹窗要看得到）
    listOf(
        seedFrame(0, 0, lastGapSec = 5037, remainDisMin = 10584) to 0,
        seedFrame(
            1, 175, powerW = 1500, lastGapSec = 5037, remainDisMin = 384,
            chMosCode = 2, balState = 4, balBits = (1L shl 4) or (1L shl 11),
            warnBits = 0x0001 or 0x00080000 or 0x01000000,
        ) to 1,
    ).forEach { (bytes, _) ->
        FrameParser().feed(bytes).filter { it.func == Proto.RSP_REALTIME }
            .forEach { MockBms.updateFromRealtime(RealtimeDecoder.decode(it.data)) }
    }
    MockBms.connected.value = true
    seedLogs()
    seedEventLog()
}

/**
 * 设备日志页截图用：灌几条历史事件与一套保护计数。
 *
 * 直接走协议层（`EventLogCodec.parse`）而不是手工拼 UI 数据——这样截图顺带验证的是
 * 「真实字节 → 解析 → 界面」整条链路，格式错了截图里就能看出来。
 */
private fun seedEventLog() {
    fun record(index: Int, eventCode: Int, timeRaw: Long, items: List<Pair<Int, Int>>): io.github.lswlc33.maibms.protocol.EventLogRecord {
        val d = ByteArray(8 + items.size * 4)
        d[2] = items.size.toByte()
        d[3] = eventCode.toByte()
        for (k in 0 until 4) d[4 + k] = ((timeRaw shr (8 * k)) and 0xFF).toByte()
        items.forEachIndexed { i, (id, raw) ->
            d[8 + 4 * i] = id.toByte()
            d[9 + 4 * i] = 0
            d[10 + 4 * i] = (raw and 0xFF).toByte()
            d[11 + 4 * i] = ((raw shr 8) and 0xFF).toByte()
        }
        val segs = FrameParser().feed(Frame.build(Proto.ADDR_MAIN, Proto.RSP_LOG, index, d, 0))
        return io.github.lswlc33.maibms.protocol.EventLogCodec.parse(segs.single())!!
    }
    // 时间戳按「运行时长」给（与官方三个实现的显示口径一致），另给一条 Unix 秒的看日期形态
    MockBms.eventLog.value = listOf(
        record(0, 2, 184_323, listOf(10 to 3704, 1 to 900, 3 to 74)),
        record(1, 3, 184_410, listOf(10 to 3402, 1 to 872)),
        record(2, 47, 190_205, listOf(3 to 18, 6 to 58)),
        record(3, 16, 402_118, listOf(4 to 41, 13 to 15)),
        record(4, 65, 1_748_982_894L, listOf(2 to 253, 3 to 87, 1 to 852)),
    )
    // 计数：给几个非零值 + 循环次数（循环下标见 EventLogCodec.CYCLE_COUNTER_INDEX）
    MockBms.protectCounters.value = List(20) { 0 }.toMutableList().also {
        it[0] = 3; it[2] = 1; it[6] = 2; it[12] = 1; it[13] = 128; it[14] = 187; it[16] = 2
    }
}

/** 开发者页截图用：注入各级别示例日志（走真实 BmsLog 管线） */
private fun seedLogs() {
    val log = io.github.lswlc33.maibms.data.BmsLog
    log.i("APP", "应用启动（Android BLE）")
    log.i("APP", "记忆设备：ANT@BLE24CBUB-3547 (F9:99:1B:2B:1B:70)")
    log.i("CONN", "发起连接 → F9:99:1B:2B:1B:70（自动重连）")
    log.d("BLE", "scan 发现 ANT@BLE24CBUB-3547 F9:99:1B:2B:1B:70 rssi=-58")
    log.i("CONN", "选择设备 ANT@BLE24CBUB-3547 (F9:99:1B:2B:1B:70)")
    log.i("BLE", "连接尝试 #1")
    log.i("BLE", "链路就绪（MTU 512）")
    log.i("AUTH", "自动升权成功：2 级")
    log.d("TX", "7E A1 01 00 00 F5 58 62 AA 55")
    log.d("RX", "func=11 reg=0 len=168 02 03 04 14 00 00 00 00 …")
    log.i("PARAM", "参数区读回 208 项，身份区 5 项")
    log.i("CTRL", "控制命令成功：充电开关")
    log.w("LINK", "实时帧停流 7200ms，判定失联（链路保持，继续轮询）")
    log.e("WRITE", "参数写入失败：权限不足（0x0）")
    log.i("AUTH", "权限回落，已静默重升到 2 级")
}

private class Shot(
    val name: String,
    val dark: Boolean,
    val route: Route = Route.Dashboard,
    /** 弹窗要在灌数据之后才构造（参数条目里的当前值来自 liveParams），所以用 lambda 而不是直接给值 */
    val dialog: () -> DialogKind? = { null },
    val prelude: () -> Unit = {},
    val fixture: Fixture? = null,
    val review: Review? = null,
    val uiScale: Float? = null,
    val seedData: Boolean? = null,
    val repairCheck: RealDeviceRepairKind? = null,
    val previewKey: String? = null,
    val popupCheck: PopupCheck? = null,
)

private enum class Fixture { SavedSnapshot, ReadOnlyBoard, ParamEditChanged }

/** 审阅动作与合成数据相互独立；只能滚动或打开本地 UI，不提交设备操作。 */
private enum class Review {
    SettingsAppearance, SettingsAbout, DashboardCells, DashboardTrend, ConfigTail,
    PasswordTail, PasswordEdit, DeveloperLogs, ParamTail, ChannelAdvanced,
}

private val reviewShots = listOf(false, true).flatMap { dark ->
    val theme = if (dark) "dark" else "light"
    listOf(
        Shot("review-settings-appearance-$theme", dark, Route.Settings, review = Review.SettingsAppearance),
        Shot("review-settings-about-$theme", dark, Route.Settings, review = Review.SettingsAbout),
        Shot("review-dash-cells-$theme", dark, review = Review.DashboardCells),
        Shot("review-dash-trend-$theme", dark, review = Review.DashboardTrend),
        Shot("review-config-tail-$theme", dark, Route.Config, review = Review.ConfigTail),
        Shot("review-password-tail-$theme", dark, Route.Password, review = Review.PasswordTail),
        Shot("review-password-edit-$theme", dark, Route.Password, review = Review.PasswordEdit),
        Shot("review-developer-logs-$theme", dark, Route.Developer,
            prelude = { BmsLog.minLevel.value = BmsLog.Level.DEBUG }, review = Review.DeveloperLogs),
        Shot("review-channels-advanced-$theme", dark, Route.Channels, review = Review.ChannelAdvanced),
    ) + io.github.lswlc33.maibms.protocol.ParamTable.groups.indices.map { index ->
        Shot("review-param-group-${index + 1}-tail-$theme", dark, Route.ParamGroup(index), review = Review.ParamTail)
    }
}

/** 只通过真实页面入口打开弹层，不点击保存、连接或最终删除确认。 */
private enum class PopupCheck(val slug: String, val route: Route) {
    DeviceDetail("device-detail", Route.Devices),
    DeviceDelete("device-delete", Route.Devices),
    SnapshotsTail("snapshots-tail", Route.Snapshots),
    SnapshotDelete("snapshot-delete", Route.Snapshots),
    SnapshotsClear("snapshots-clear", Route.Snapshots),
    PasswordInput("password-input", Route.Devices),
    Scan("scan", Route.Dashboard),
}

private val popupShots = REAL_DEVICE_REPAIR_SCALES.flatMap { scale ->
    PopupCheck.values().map { kind ->
        Shot("popup-" + kind.slug + "-s" + (scale * 100f).roundToInt(), dark = false,
            route = kind.route, uiScale = scale, seedData = false, popupCheck = kind)
    }
}

private const val QA_POPUP_ADDRESS = "AA:BB:CC:00:11:22"
// 名称/备注取自 ConnectNameBackfillTest 与 DeviceProfilesTest，组合成长名称以复核换行。
private const val QA_POPUP_NAME = "QA 长设备名 · ANT@BACKFILL-TEST · 阳台电池"
private val QA_POPUP_SNAPSHOT_IDS = (0 until 20).map { 1_800_000_100_000L + it }

private fun installPopupFixture(kind: PopupCheck) {
    check(DeviceProfiles.find(QA_POPUP_ADDRESS) == null) { "Popup QA profile already exists" }
    check(AppStore.snapshotIds().isEmpty()) { "Popup QA requires an empty in-memory snapshot store" }
    DeviceProfiles.upsert(DeviceProfile(address = QA_POPUP_ADDRESS, name = QA_POPUP_NAME,
        lastConnectedAt = QA_POPUP_SNAPSHOT_IDS.last(), family = DeviceFamily.Ant))
    if (kind.route == Route.Snapshots) {
        QA_POPUP_SNAPSHOT_IDS.forEachIndexed { index, id ->
            val snapshot = UiPreview.snapshot().copy(id = id, deviceAddress = QA_POPUP_ADDRESS,
                deviceName = QA_POPUP_NAME + " · " + (index + 1),
                timeLabel = "11-29 10:" + index.toString().padStart(2, '0'))
            AppStore.saveSnapshotJson(id, SnapshotCodec.encode(snapshot))
            check(AppStore.loadSnapshotJson(id)?.let { SnapshotCodec.decode(it) } == snapshot) {
                "Popup QA snapshot failed its codec round trip: " + id
            }
        }
        check(AppStore.snapshotIds() == QA_POPUP_SNAPSHOT_IDS.reversed() && AppStore.loadSnapshots().size == 20) {
            "Popup QA must contain exactly 20 ordered, decodable snapshots"
        }
    }
}

private fun removePopupFixture() {
    QA_POPUP_SNAPSHOT_IDS.forEach { AppStore.deleteSnapshot(it) }
    DeviceProfiles.remove(QA_POPUP_ADDRESS)
    check(DeviceProfiles.find(QA_POPUP_ADDRESS) == null && AppStore.snapshotIds().none { it in QA_POPUP_SNAPSHOT_IDS }) {
        "Popup QA fixtures leaked into the next scene"
    }
}

private const val QA_SNAPSHOT_ID = 1_800_000_000_001L

private suspend fun installFixture(fixture: Fixture) = when (fixture) {
    Fixture.SavedSnapshot -> {
        val snapshot = UiPreview.snapshot().copy(
            id = QA_SNAPSHOT_ID,
            deviceAddress = null,
            deviceName = "QA 合成快照（非实测）",
            timeLabel = "11-28 12:00",
        )
        AppStore.saveSnapshotJson(snapshot.id, SnapshotCodec.encode(snapshot))
        check(AppStore.loadSnapshots().any { it == snapshot }) { "合成快照未进入快照存储" }
    }
    Fixture.ReadOnlyBoard -> {
        val snapshot = UiPreview.snapshot().copy(
            deviceAddress = null,
            deviceName = "QA 合成只读板（非实测）",
            family = DeviceFamily.Jbd,
            capabilities = DeviceCapabilities.Jbd,
            liveParams = emptyMap(),
            identity = emptyMap(),
            boardSettings = listOf(
                BoardSetting("qa_source", "数据来源", "QA 合成样例（非实测）"),
                BoardSetting("qa_version", "固件版本", "QA-1.0"),
                BoardSetting("qa_cells", "电池串数", "20", "串", "电池参数"),
                BoardSetting("qa_capacity", "标称容量", "114.0", "Ah", "电池参数"),
                BoardSetting("qa_voltage", "总电压", "75.52", "V", "实时状态"),
                BoardSetting("qa_soc", "剩余电量", "76", "%", "实时状态"),
            ),
        )
        Bms.repository.enterPreview(snapshot)
        check(MockBms.boardSettings.value == snapshot.boardSettings && Bms.repository.previewActive.value) {
            "合成只读板未进入快照预览"
        }
    }
    Fixture.ParamEditChanged -> Unit
}

private val withData = System.getenv("SHOT_SEED") != "0"   // 默认带数据（QA 看布局用）
private val parameterGroupShots = io.github.lswlc33.maibms.protocol.ParamTable.groups.indices
    .filter { it != 0 && it != 4 }
    .map { index -> Shot("param-group-${index + 1}", dark = false, route = Route.ParamGroup(index)) } +
    Shot("param-group-5", dark = false, route = Route.ParamGroup(4))

private val shots = listOf(
    Shot("01-dash-light", dark = false),
    Shot("02-dash-dark", dark = true),
    Shot("03-config", dark = true, route = Route.Config),
    Shot("04-param-group", dark = true, route = Route.ParamGroup(0)),
    // 参数编辑弹窗（此前没有场景，改了排版也看不见）；3 级权限下弹窗与顶栏都应是「可编辑」
    Shot("04b-param-edit", dark = true, route = Route.ParamGroup(0), prelude = { MockBms.applyPermission(3) },
        dialog = { DialogKind.ParamEdit(paramItem("单体过压保护电压")) }),
    // 只读预览：2 级权限 / 设备状态量参数
    Shot("04c-param-preview-readonly", dark = true, route = Route.ParamGroup(0), prelude = { MockBms.applyPermission(2) },
        dialog = {
            DialogKind.ParamEdit(paramItem("单体过压保护电压"), readOnly = true,
                readOnlyNote = "当前运行权限 2 级只读：写入需 3 级及以上，点「去校验」升权")
        }),
    Shot("04d-param-enum", dark = true, route = Route.ParamGroup(4), prelude = { MockBms.applyPermission(3) },
        dialog = { DialogKind.ParamEdit(paramItem("电池类型选择")) }),
    // 3 级（可写）与控制页只读态对照
    Shot("05b-control-tools-level3", dark = true, route = Route.ControlTools, prelude = { MockBms.applyPermission(3) }),
    Shot("05-control-tools", dark = true, route = Route.ControlTools),
    Shot("06-settings", dark = true, route = Route.Settings),
    Shot("09-password", dark = true, route = Route.Password),
    Shot("11-developer", dark = true, route = Route.Developer),
    Shot("12-dialog-scan", dark = true, dialog = { DialogKind.Scan }),
    Shot("13-dialog-protect", dark = true, dialog = { DialogKind.ProtectDetail }),
    Shot("14-dialog-confirm", dark = true, dialog = { DialogKind.ControlConfirm(io.github.lswlc33.maibms.protocol.ControlCmd.FORCE_CHARGE) }),
    // 高危确认：需输入「确认」才可执行（恢复出厂/关机/蓝牙关闭这一类）
    Shot("14b-dialog-danger", dark = true, dialog = { DialogKind.ControlConfirm(io.github.lswlc33.maibms.protocol.ControlCmd.FACTORY_RESET) }),
    Shot("14c-dialog-danger-light", dark = false, dialog = { DialogKind.ControlConfirm(io.github.lswlc33.maibms.protocol.ControlCmd.FACTORY_RESET) }),
    Shot("15-dialog-perm", dark = true, dialog = { DialogKind.PermLevels }),
    Shot("17-config-light", dark = false, route = Route.Config),
    Shot("18-settings-light", dark = false, route = Route.Settings),
    Shot("settings-device-info-disconnected", dark = false, route = Route.Settings, seedData = false),
    Shot("19-channels", dark = true, route = Route.Channels),
    Shot("20-channels-light", dark = false, route = Route.Channels),
    // 设备日志页（0x13 / 0x15）：事件列表 + 保护动作计数
    Shot("21-eventlog", dark = true, route = Route.EventLogs, prelude = { MockBms.applyPermission(3) }),
    Shot("22-eventlog-light", dark = false, route = Route.EventLogs, prelude = { MockBms.applyPermission(3) }),
    Shot("23-devices", dark = false, route = Route.Devices),
    Shot("24-devices-dark", dark = true, route = Route.Devices),
    Shot("25-snapshots", dark = false, route = Route.Snapshots),
    Shot("26-snapshots-dark", dark = true, route = Route.Snapshots),
    Shot("27-readonly-board", dark = false, route = Route.ReadOnlyBoardSettings),
    Shot("28-readonly-board-dark", dark = true, route = Route.ReadOnlyBoardSettings),
) + parameterGroupShots + listOf(.7f, .85f, 1f, 1.15f, 1.3f).map { scale ->
    Shot("notice-settings-s${(scale * 100).toInt()}", dark = false, route = Route.Settings, seedData = false, uiScale = scale)
} + listOf(
    Shot("notice-config", dark = false, route = Route.Config, seedData = false, uiScale = .85f),
    Shot("notice-config-dark-largest", dark = true, route = Route.Config, seedData = false, uiScale = 1.3f),
    Shot("notice-params", dark = false, route = Route.ParamGroup(0), seedData = false, uiScale = .85f),
    Shot("notice-tools", dark = false, route = Route.ControlTools, seedData = false, uiScale = .85f),
    Shot("notice-password", dark = false, route = Route.Password, seedData = false, uiScale = .85f),
    Shot("notice-eventlog", dark = false, route = Route.EventLogs, seedData = false, uiScale = .85f),
    Shot("notice-readonly", dark = false, route = Route.ReadOnlyBoardSettings, seedData = false, uiScale = .85f),
)

private val fixtureShots = listOf(
    Shot("qa-synthetic-snapshot-light", dark = false, route = Route.Snapshots, fixture = Fixture.SavedSnapshot),
    Shot("qa-synthetic-snapshot-dark", dark = true, route = Route.Snapshots, fixture = Fixture.SavedSnapshot),
    Shot("qa-synthetic-readonly-light", dark = false, route = Route.ReadOnlyBoardSettings, fixture = Fixture.ReadOnlyBoard),
    Shot("qa-synthetic-readonly-dark", dark = true, route = Route.ReadOnlyBoardSettings, fixture = Fixture.ReadOnlyBoard),
    Shot("qa-param-edit-enabled-dark", dark = true, route = Route.ParamGroup(0),
        prelude = { MockBms.applyPermission(3) },
        dialog = { DialogKind.ParamEdit(paramItem("单体过压保护电压")) }, fixture = Fixture.ParamEditChanged),
    Shot("qa-param-edit-enabled-light", dark = false, route = Route.ParamGroup(0),
        prelude = { MockBms.applyPermission(3) },
        dialog = { DialogKind.ParamEdit(paramItem("单体过压保护电压")) }, fixture = Fixture.ParamEditChanged),
)

private val repairShots = REAL_DEVICE_REPAIR_SCENES.map { spec ->
    val route = if (spec.kind in listOf(RealDeviceRepairKind.OfflineSettings, RealDeviceRepairKind.NativeAdvanced)) Route.Settings else Route.Dashboard
    Shot(spec.name, dark = false, route = route, uiScale = spec.scale,
        seedData = spec.kind !in listOf(RealDeviceRepairKind.OfflineSettings, RealDeviceRepairKind.NativeAdvanced, RealDeviceRepairKind.PreviewStrip),
        repairCheck = spec.kind,
        dialog = { when (spec.kind) {
            RealDeviceRepairKind.NearbySheet -> DialogKind.Scan
            RealDeviceRepairKind.ProtectAlarmSheet -> DialogKind.ProtectDetail
            else -> null
        } })
}

private val brandShots = UiPreview.presets.map { preset ->
    Shot("brand-" + preset.key, dark = false, seedData = false, previewKey = preset.key)
}

/** 截图里用的参数条目：直接按 ParamTable 的定义与当前 seed 数据构造（与界面同一条路径） */
private fun paramItem(name: String): io.github.lswlc33.maibms.data.ParamItem {
    val d = io.github.lswlc33.maibms.protocol.ParamTable.defs.first { it.name == name }
    return io.github.lswlc33.maibms.data.ParamItem(
        name = d.name,
        value = io.github.lswlc33.maibms.protocol.ParamTable.format(MockBms.liveParams.value, d),
        unit = d.unit,
        addr = "0x%X".format(d.addr),
        scale = if (d.scale >= 1000) "1e${d.scale.toLong().toString().length - 1}" else d.scale.toLong().toString(),
        range = io.github.lswlc33.maibms.protocol.ParamTable.rangeText(d),
    )
}

/**
 * 卡3 换挡表盘：固定配一套默认四档（副档位 -1500 + 一/二/三档 1/3/5kW）并确保开启——
 * 否则卡面看不到换挡形态；空态截图（SHOT_SEED=0）也要能看出未连接时的中性灰轨道。
 * 只在截图进程内存里改（ShotMain 不注入落盘 store），不影响桌面端真实偏好。
 */
private fun seedGaugePrefs() {
    io.github.lswlc33.maibms.data.AppStore.powerStagesW = listOf(-1500, 1000, 3000, 5000)
    io.github.lswlc33.maibms.data.AppStore.powerGaugeEnabled = true
}

private suspend fun resetScene(transport: ShotTransport) {
    val repo = Bms.repository
    // 先停仓库任务，再清数据。样例帧只走本地解码，断开不会触发自动记录。
    repo.disconnect()
    transport.awaitRepositoryState(LinkState.Idle)
    repo.exitPreview()
    MockBms.clearForRealDevice()
    MockBms.applyPermission(0)
    MockBms.usingRealBle.value = false
    if (MockBms.savedAddress == SHOT_ADDRESS) MockBms.savedAddress = null
    if (AppStore.savedAddress == SHOT_ADDRESS) {
        AppStore.savedAddress = null
        AppStore.savedDeviceName = null
        DeviceProfiles.remove(SHOT_ADDRESS)
    }
    BmsLog.clear()
}

private suspend fun shoot(shot: Shot, outDir: File, transport: ShotTransport) {
    resetScene(transport)
    var popupFixtureInstalled = false
    try {
        shot.uiScale?.let { io.github.lswlc33.maibms.ui.setUiScale(it) }
        if ((shot.seedData ?: (withData && shot.fixture == null)) || shot.fixture == Fixture.ParamEditChanged) {
            seedUi(transport)
            check(MockBms.status.value.hasData) { "样例实时数据未进入 UI" }
        }
        seedGaugePrefs()
        shot.prelude()
        if (shot.fixture == Fixture.ReadOnlyBoard) installFixture(Fixture.ReadOnlyBoard)
        shot.popupCheck?.let { installPopupFixture(it); popupFixtureInstalled = true }
        if (shot.repairCheck == RealDeviceRepairKind.PreviewStrip) Bms.repository.enterPreview(UiPreview.snapshot())
        shot.previewKey?.let { key -> Bms.repository.enterPreview(UiPreview.presets.first { it.key == key }.snapshot()) }
        renderShot(shot, outDir)
    } finally {
        if (shot.fixture == Fixture.SavedSnapshot) AppStore.deleteSnapshot(QA_SNAPSHOT_ID)
        if (popupFixtureInstalled) removePopupFixture()
        resetScene(transport)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private suspend fun renderShot(shot: Shot, outDir: File) {
    var presentedRoute: Route? = null
    val scene = ImageComposeScene(
        width = sceneWidthPx(),
        height = sceneHeightPx(),
        density = Density(DENSITY),
        coroutineContext = Dispatchers.Unconfined,
    ) {
        App(deepLink = shot.route, deepDialog = shot.dialog(), forceDark = shot.dark,
            onRoutePresented = { presentedRoute = it })
    }
    try {
        var t = 0L
        fun settle(frames: Int = 24) {
            repeat(frames) {
                t += 16_000_000L
                scene.render(t).close()
                Thread.sleep(16)
            }
        }
        fun SemanticsNode.descendants(): Sequence<SemanticsNode> = sequenceOf(this) + children.asSequence().flatMap { it.descendants() }
        fun nodes() = scene.semanticsOwners.asSequence().flatMap { it.unmergedRootSemanticsNode.descendants() }
        fun hasText(text: String) = nodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { text in it.text } == true
        }
        fun saveButtonDisabled(): Boolean {
            val actions = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "parameter-actions" }
            val label = actions.descendants().firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "保存修改" } == true
            } ?: error("Parameter save label is missing from the native action bar")
            // COUI DialogButtonBarAction 没有 modifier；文本节点未必承载 Disabled，向上取最近按钮语义。
            val button = generateSequence(label) { it.parent }.firstOrNull {
                SemanticsActions.OnClick in it.config || SemanticsProperties.Disabled in it.config
            } ?: error("Parameter save button semantics are missing")
            return SemanticsProperties.Disabled in button.config
        }
        settle()
        if (shot.name == "settings-device-info-disconnected" || shot.name.startsWith("notice-")) {
            val notice = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "page-top-notice" }
                ?: error("Fixed top notice host is missing")
            val viewport = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "page-scroll-viewport" }
                ?: error("Separate page scroll viewport is missing")
            check(notice.size.height > 0 && notice.boundsInWindow.top >= 0 &&
                notice.boundsInWindow.bottom <= viewport.boundsInWindow.top + 1f) {
                "Connection notice must be above the scroll viewport: notice=${notice.boundsInWindow} viewport=${viewport.boundsInWindow}"
            }
            check(notice.id !in viewport.descendants().map { it.id }.toSet()) { "Connection notice was inserted into scroll content" }
            val scrollNodes = viewport.descendants().filter { SemanticsProperties.VerticalScrollAxisRange in it.config }.toList()
            check(scrollNodes.isNotEmpty()) { "Original page scroll container is missing" }
            check(scrollNodes.all { it.config[SemanticsProperties.VerticalScrollAxisRange].value() <= 1f }) { "Page opened partway down after top-notice insertion" }
            println("fixed-connection-notice: ${shot.name} notice=${notice.boundsInWindow} viewport=${viewport.boundsInWindow} scrollAtTop=true")
        }
        when (shot.fixture) {
            Fixture.SavedSnapshot -> {
                check(!hasText("QA 合成快照")) { "写入前已有合成快照" }
                // 保持页面打开，验证新记录无需重新进入页面即可出现。
                installFixture(Fixture.SavedSnapshot)
                settle(8)
                check(hasText("QA 合成快照")) { "已打开的快照页未接收新记录" }
            }
            Fixture.ParamEditChanged -> {
                check(saveButtonDisabled()) { "未改值时保存按钮应禁用" }
                val edit = nodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.SetText)?.action }
                check(edit(AnnotatedString("4.290"))) { "QA 无法填写参数输入" }
                settle(8)
                check(!saveButtonDisabled() && hasText("实际写入 4.290")) { "合法改值后保存按钮未启用" }
                // 不点击保存；此场景仅复核预览值和按钮文字。
            }
            else -> Unit
        }
        if (withData && shot.name == "04b-param-edit") check(saveButtonDisabled())
        // The native panel springs into position; capture its resting geometry, not the entrance.
        if (nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == "parameter-actions" }) {
            settle(48)
            check(nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == "app-modal-dialog" } &&
                nodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == "app-bottom-sheet" }) {
                "Parameter editor must use a native dialog rather than a sheet"
            }
            val actions = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "parameter-actions" }
            val bottom = actions.positionInWindow.y + actions.size.height
            check(actions.size.height > 0 && actions.positionInWindow.y >= 0f && bottom <= sceneHeightPx() + 1f &&
                actions.boundsInWindow.height >= actions.size.height - 1f) {
                "Parameter actions clipped: top=" + actions.positionInWindow.y + " height=" + actions.size.height + " viewport=" + sceneHeightPx()
            }
            println("parameter-actions-visible: " + shot.name + " bottom=" + bottom + " viewport=" + sceneHeightPx())
        }
        // 旧场景的断言和首屏保持不变；下面只为 SHOT_REVIEW 的场景执行。
        shot.review?.let { review ->
            val paramsBefore = MockBms.liveParams.value
            val passwordsBefore = MockBms.plainPasswords.value
            fun SemanticsNode.matches(text: String) =
                config.getOrNull(SemanticsProperties.Text)?.any { text in it.text } == true ||
                    config.getOrNull(SemanticsProperties.ContentDescription)?.any { text in it } == true
            fun ancestors(node: SemanticsNode) = generateSequence(node.parent) { it.parent }
            fun scrollNode(text: String): SemanticsNode {
                val target = nodes().firstOrNull { it.matches(text) }
                return target?.let { ancestors(it).firstOrNull { parent ->
                    parent.config.getOrNull(SemanticsActions.ScrollBy)?.action != null
                } } ?: nodes().filter {
                    it.config.getOrNull(SemanticsActions.ScrollBy)?.action != null &&
                        it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null
                }.maxByOrNull { it.boundsInWindow.width * it.boundsInWindow.height }
                ?: error("审阅页无语义滚动容器：$text")
            }
            fun viewport(node: SemanticsNode): Rect {
                // 避开固定小标题；外层 App 已为悬浮导航让出空间，再与每层滚动裁剪区相交。
                var visible = Rect(0f, 56f * DENSITY, shotW * DENSITY, shotH * DENSITY - 8f * DENSITY)
                ancestors(node).filter {
                    it.config.getOrNull(SemanticsActions.ScrollBy)?.action != null
                }.forEach { visible = visible.intersect(it.boundsInWindow) }
                return visible
            }
            fun fullyVisible(node: SemanticsNode): Boolean {
                val visible = node.boundsInWindow.intersect(viewport(node))
                // boundsInWindow 是裁剪后边界，size 是完整布局大小；禁止仅露出半行或屏外语义假通过。
                return node.size.width > 0 && node.size.height > 0 &&
                    visible.width >= node.size.width - 1f && visible.height >= node.size.height - 1f
            }
            fun requireVisible(vararg texts: String) {
                texts.forEach { text ->
                    val visible = nodes().filter { it.matches(text) }.firstOrNull { fullyVisible(it) }
                    check(visible != null) { "审阅内容未完整进入视口：$text" }
                    println("review-visible: ${shot.name} | $text | ${visible.boundsInWindow}")
                }
            }
            fun scrollBy(text: String, pixels: Float) {
                val scroll = scrollNode(text).config.getOrNull(SemanticsActions.ScrollBy)?.action
                    ?: error("缺少 ScrollBy：$text")
                check(scroll(0f, pixels)) { "语义滚动被拒绝：$text" }
                settle(8)
            }
            fun reveal(text: String) {
                repeat(80) {
                    val targets = nodes().filter { it.matches(text) }.toList()
                    if (targets.any { fullyVisible(it) }) return
                    val scroll = scrollNode(text)
                    val area = scroll.boundsInWindow
                    val target = targets.firstOrNull()
                    val y = target?.positionInWindow?.y
                    val direction = if (y != null && y < maxOf(area.top, 56f * DENSITY)) -1f else 1f
                    scrollBy(text, direction * maxOf(48f * DENSITY, area.height * .45f))
                }
                error("80 次滚动后仍不可见：$text")
            }
            fun toEnd(text: String) {
                repeat(80) {
                    val scroll = scrollNode(text)
                    val axis = scroll.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
                        ?: error("缺少垂直滚动范围：$text")
                    if (axis.maxValue() - axis.value() <= 1f) {
                        requireVisible(text)
                        println("review-scroll-end: ${shot.name} | ${axis.value()}/${axis.maxValue()}")
                        return
                    }
                    val before = axis.value()
                    scrollBy(text, maxOf(48f * DENSITY, scroll.boundsInWindow.height * .7f))
                    val after = scrollNode(text).config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!
                    check(after.value() > before || after.maxValue() - after.value() <= 1f) {
                        "滚动未前进且未到尾部：$text"
                    }
                }
                error("80 次滚动后仍未到底：$text")
            }
            fun clickLocal(text: String) {
                // 白名单防止文案误匹配到保存、校验、通道切换或危险执行。
                check(text in setOf("第三组密码", "查看详情")) { "非审阅白名单点击：$text" }
                reveal(text)
                val label = nodes().first { it.matches(text) && fullyVisible(it) }
                val button = (sequenceOf(label) + ancestors(label)).firstOrNull {
                    it.config.getOrNull(SemanticsActions.OnClick)?.action != null
                } ?: error("找不到可点击语义祖先：$text")
                check(SemanticsProperties.Disabled !in button.config) { "审阅入口被禁用：$text" }
                check(button.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true) {
                    "审阅入口未打开：$text"
                }
                settle()
            }
            when (review) {
                Review.SettingsAppearance -> {
                    scrollBy("界面大小", 96f * DENSITY)
                    reveal("UI 预览")
                    requireVisible("界面大小", "UI 预览")
                }
                Review.SettingsAbout -> {
                    toEnd("检查更新")
                    requireVisible("关于应用", "当前版本", "更新渠道", "检查更新")
                }
                Review.DashboardCells -> {
                    reveal("最高/最低以颜色区分")
                    requireVisible("单体电压 × 20", "第 20 节", "最高/最低以颜色区分")
                }
                Review.DashboardTrend -> {
                    toEnd("趋势 · 近 1 分钟")
                    requireVisible("趋势 · 近 1 分钟", "━ 电流  ┄ 电压")
                }
                Review.ConfigTail -> {
                    val lastGroup = io.github.lswlc33.maibms.protocol.ParamTable.groups.last().first
                    toEnd(lastGroup)
                    requireVisible("其他与厂家参数", lastGroup)
                }
                Review.PasswordTail -> {
                    toEnd("密码为明文存储")
                    requireVisible("连接后自动校验", "高级信息", "密码为明文存储")
                }
                Review.PasswordEdit -> {
                    check(MockBms.savedAddress == SHOT_ADDRESS) { "密码审阅未绑定 QA 设备" }
                    clickLocal("第三组密码")
                    requireVisible("保存时向当前设备校验，通过后记住密码。", "输入设备提供的密码", "取消")
                    check(nodes().any { it.config.getOrNull(SemanticsActions.SetText)?.action != null && fullyVisible(it) }) {
                        "密码编辑输入框未进入视口"
                    }
                    // 只打开并查看，绝不填写、保存、清除或发起密码校验。
                }
                Review.DeveloperLogs -> {
                    toEnd("权限回落，已静默重升到 2 级")
                    requireVisible("参数写入失败：权限不足", "权限回落，已静默重升到 2 级")
                }
                Review.ParamTail -> {
                    val index = (shot.route as Route.ParamGroup).index
                    val range = io.github.lswlc33.maibms.protocol.ParamTable.groups[index].second
                    val last = io.github.lswlc33.maibms.protocol.ParamTable.defs.last { it.addr in range }
                    toEnd(last.name)
                    requireVisible(last.name)
                }
                Review.ChannelAdvanced -> {
                    clickLocal("查看详情")
                    val lastId = "通道 ID：${BleChannel.BackupB.id}"
                    toEnd(lastId)
                    requireVisible(lastId, "服务 UUID：${BleChannel.BackupB.serviceUuid}", "通知 UUID：")
                }
            }
            check(MockBms.liveParams.value == paramsBefore) { "审阅动作改变了设备参数" }
            check(MockBms.plainPasswords.value == passwordsBefore) { "审阅动作改变了密码库" }
        }
        shot.repairCheck?.let { kind ->
            fun tagged(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
                ?: error("Missing repair tag: " + tag)
            fun matches(node: SemanticsNode, text: String) = node.config.getOrNull(SemanticsProperties.Text)?.any { text in it.text } == true
            fun ancestors(node: SemanticsNode) = generateSequence(node.parent) { it.parent }
            fun reveal(text: String): SemanticsNode {
                repeat(70) {
                    val target = nodes().firstOrNull { matches(it, text) }
                    val scroll = target?.let { ancestors(it).firstOrNull { n -> n.config.getOrNull(SemanticsActions.ScrollBy)?.action != null } }
                        ?: nodes().filter { it.config.getOrNull(SemanticsActions.ScrollBy)?.action != null }.maxByOrNull { it.boundsInWindow.width * it.boundsInWindow.height }
                        ?: error("No repair scroll container: " + text)
                    if (target != null && target.boundsInWindow.height >= target.size.height - 1f && target.boundsInWindow.top >= 48f * DENSITY && target.boundsInWindow.bottom <= sceneHeightPx() - 64f * DENSITY) return target
                    val dir = if (target != null && target.positionInWindow.y < scroll.boundsInWindow.top) -1f else 1f
                    check(scroll.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, dir * scroll.boundsInWindow.height * .4f) == true)
                    settle(8)
                }
                error("Repair content not visible: " + text)
            }
            when (kind) {
                RealDeviceRepairKind.Dashboard -> {
                    val permission = tagged("battery-permission")
                    val soc = tagged("battery-soc")
                    check(permission.positionInWindow.y < soc.positionInWindow.y) { "Permission must remain above SOC" }
                    val permissionRight = permission.positionInWindow.x + permission.size.width
                    val socRight = soc.positionInWindow.x + soc.size.width
                    check(abs(permissionRight - socRight) <= 2f * DENSITY) { "SOC and permission right anchors diverged" }
                    val battery = tagged("battery-card")
                    val inset = 16f * DENSITY * (shot.uiScale ?: 1f)
                    check(abs(socRight - (battery.positionInWindow.x + battery.size.width - inset)) <= 2f * DENSITY) { "Battery end slots left the right edge" }
                    check(abs(permission.positionInWindow.y - battery.positionInWindow.y - inset) <= 2f * DENSITY) { "Permission left the upper corner" }
                    check(abs(soc.positionInWindow.y + soc.size.height - (battery.positionInWindow.y + battery.size.height - inset)) <= 2f * DENSITY) { "SOC left the lower corner" }
                    listOf("充电 MOS", "电池状态", "放电 MOS", "剩余容量", "均衡状态", "总容量").forEach { label ->
                        val name = tagged("status-label-" + label)
                        val value = tagged("status-value-" + label)
                        check(abs(name.positionInWindow.y + name.size.height / 2f - value.positionInWindow.y - value.size.height / 2f) <= 2f * DENSITY) { "Status value wrapped below label: " + label }
                        check(name.positionInWindow.x + name.size.width <= value.positionInWindow.x + 1f) { "Status label overlaps value: " + label }
                    }
                    val temps = (0..5).map { tagged("temp-cell-" + it) }
                    val xs = coordinateClusters(temps.map { it.positionInWindow.x }, 6f * DENSITY)
                    val ys = coordinateClusters(temps.map { it.positionInWindow.y }, 6f * DENSITY)
                    check(xs.size == 3 && ys.size == 2) { "Six temperatures must use a 3 by 2 grid" }
                    val protect = tagged("protect-card")
                    val alarm = tagged("alarm-card")
                    check(protect.size.height > 0 && abs(protect.size.height - alarm.size.height) <= 1) { "Protection/alarm cards differ in height" }
                    println("repair-layout: " + shot.name + " anchors, temperatures 3x2, equal card heights passed")
                }
                RealDeviceRepairKind.NearbySheet -> { check(hasText("附近的设备")); check(tagged("app-bottom-sheet").size.height > 0) }
                RealDeviceRepairKind.ProtectAlarmSheet -> { check(hasText("告警与保护详情") || hasText("保护与运行状态")); check(tagged("app-bottom-sheet").size.height > 0) }
                RealDeviceRepairKind.OfflineSettings -> reveal("未连接设备 · 连接后自动读取身份区")
                RealDeviceRepairKind.NativeAdvanced -> {
                    val label = reveal("高级信息")
                    val button = (sequenceOf(label) + ancestors(label)).first { it.config.getOrNull(SemanticsActions.OnClick)?.action != null }
                    check(button.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
                    settle()
                    check(hasText("设备协议地址") || hasText("暂无高级信息")) { "Native expander did not reveal details" }
                    reveal(if (hasText("设备协议地址")) "设备协议地址" else "暂无高级信息")
                }
                RealDeviceRepairKind.PreviewStrip -> {
                    val strip = tagged("preview-status-strip")
                    check(strip.size.height > 0 && strip.size.height < 72f * DENSITY * (shot.uiScale ?: 1f)) { "Preview strip must remain compact" }
                }
            }
        }
        shot.popupCheck?.let { kind ->
            val profilesBefore = DeviceProfiles.all()
            val snapshotsBefore = AppStore.loadSnapshots()
            val paramsBefore = MockBms.liveParams.value
            val passwordsBefore = MockBms.plainPasswords.value
            val dp = DENSITY * (shot.uiScale ?: 1f)
            fun taggedOrNull(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
            fun tagged(tag: String) = taggedOrNull(tag) ?: error("Missing popup tag: " + tag)
            fun ancestors(node: SemanticsNode) = generateSequence(node.parent) { it.parent }
            fun matches(node: SemanticsNode, text: String, exact: Boolean = false) =
                node.config.getOrNull(SemanticsProperties.Text)?.any { if (exact) it.text == text else text in it.text } == true ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { if (exact) it == text else text in it } == true
            fun viewport(node: SemanticsNode): Rect {
                val overlay = taggedOrNull("app-modal-dialog") ?: taggedOrNull("app-bottom-sheet")
                val underPageBar = overlay == null && ancestors(node).any { SemanticsActions.ScrollBy in it.config }
                var area = Rect(0f, if (underPageBar) 56f * dp else 0f, sceneWidthPx().toFloat(), sceneHeightPx().toFloat())
                if (overlay != null) area = area.intersect(overlay.boundsInWindow)
                ancestors(node).filter { SemanticsActions.ScrollBy in it.config }.forEach {
                    area = area.intersect(it.boundsInWindow)
                }
                return area
            }
            fun fullyVisible(node: SemanticsNode): Boolean {
                val visible = node.boundsInWindow.intersect(viewport(node))
                return node.size.width > 0 && node.size.height > 0 &&
                    visible.width >= node.size.width - 1f && visible.height >= node.size.height - 1f
            }
            fun requireVisible(node: SemanticsNode, label: String) {
                check(fullyVisible(node)) { "Popup content clipped: " + label + " bounds=" + node.boundsInWindow + " size=" + node.size }
            }
            fun action(node: SemanticsNode): SemanticsNode = (sequenceOf(node) + ancestors(node)).firstOrNull {
                SemanticsActions.OnClick in it.config || SemanticsProperties.Disabled in it.config
            } ?: error("Popup entry has no button semantics")
            fun textNode(text: String, within: SemanticsNode? = null, exact: Boolean = false): SemanticsNode =
                (within?.descendants() ?: nodes()).firstOrNull { matches(it, text, exact) && fullyVisible(it) }
                    ?: error("Popup text is not fully visible: " + text)
            fun click(node: SemanticsNode, entry: String) {
                check(entry in setOf("history-detail", "device-delete-entry", "snapshot-delete-entry", "snapshot-clear-entry", "password-input-entry", "scan-entry"))
                val button = action(node)
                requireVisible(node, entry)
                requireVisible(button, entry + " button")
                check(SemanticsProperties.Disabled !in button.config) { "Popup entry disabled: " + entry }
                check(button.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true) { "Popup entry rejected: " + entry }
                settle(48)
            }
            fun requireType(dialog: Boolean): SemanticsNode {
                val expected = if (dialog) "app-modal-dialog" else "app-bottom-sheet"
                val rejected = if (dialog) "app-bottom-sheet" else "app-modal-dialog"
                val panel = tagged(expected)
                check(taggedOrNull(rejected) == null) { "Wrong overlay type remains visible: " + rejected }
                requireVisible(panel, expected)
                return panel
            }
            fun scrollContainer(target: SemanticsNode): SemanticsNode = (sequenceOf(target) + ancestors(target)).firstOrNull {
                it.config.getOrNull(SemanticsActions.ScrollBy)?.action != null && SemanticsProperties.VerticalScrollAxisRange in it.config
            } ?: error("Popup content has no vertical scroll semantics")
            fun scrollToEdge(target: SemanticsNode, end: Boolean) {
                val id = scrollContainer(target).id
                repeat(80) {
                    val scroll = nodes().first { it.id == id }
                    val axis = scroll.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!
                    val remaining = if (end) axis.maxValue() - axis.value() else axis.value()
                    if (remaining <= 1f) return
                    val before = axis.value()
                    // Semantics ScrollBy has no pointer-up/fling; do not turn a list-edge query into a sheet drag.
                    val distance = minOf(remaining, maxOf(48f * dp, scroll.boundsInWindow.height * .7f)) * if (end) 1f else -1f
                    check(scroll.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, distance) == true)
                    settle(8)
                    val after = nodes().first { it.id == id }.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!
                    check(if (end) after.value() > before || after.maxValue() - after.value() <= 1f else after.value() < before || after.value() <= 1f) {
                        "Popup scroll did not progress toward its edge"
                    }
                }
                error("Popup content did not reach its scroll edge")
            }
            fun reveal(target: () -> SemanticsNode): SemanticsNode {
                repeat(80) {
                    val node = target()
                    if (fullyVisible(node)) return node
                    val scroll = scrollContainer(node)
                    val area = viewport(node).intersect(scroll.boundsInWindow)
                    check(node.size.height <= area.height + 1f) { "Popup entry is taller than its scroll viewport" }
                    val delta = if (node.positionInWindow.y < area.top) node.positionInWindow.y - area.top
                        else node.positionInWindow.y + node.size.height - area.bottom
                    check(scroll.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, delta) == true)
                    settle(8)
                }
                error("Popup entry could not be revealed")
            }
            fun assertActions(tag: String, vararg labels: String): SemanticsNode {
                val bar = tagged(tag)
                requireVisible(bar, tag)
                labels.forEach { label -> requireVisible(action(textNode(label, bar, exact = true)), tag + " / " + label) }
                return bar
            }
            fun openDeviceDetail() {
                // 同名自动重连单选行也在页面中，只有历史详情行含“密码 0 级”摘要。
                val history = reveal {
                    nodes().filter { matches(it, QA_POPUP_NAME, exact = true) }.map { action(it) }.firstOrNull { button ->
                        button.descendants().any { matches(it, "密码 0 级") }
                    } ?: error("History device detail entry is missing")
                }
                click(history, "history-detail")
                val sheet = requireType(dialog = false)
                val body = tagged("device-detail-content")
                val input = tagged("device-alias-input")
                requireVisible(input, "device-alias-input")
                val left = input.positionInWindow.x - body.positionInWindow.x
                val right = body.positionInWindow.x + body.size.width - input.positionInWindow.x - input.size.width
                check(abs(left - 24f * dp) <= 2f * DENSITY && abs(right - 24f * dp) <= 2f * DENSITY) {
                    "Device alias input must have 24dp body insets: left=" + left / dp + " right=" + right / dp
                }
                val summary = textNode(QA_POPUP_ADDRESS, sheet)
                check(summary.positionInWindow.x >= sheet.positionInWindow.x + 24f * dp - 2f * DENSITY) { "Device summary touches the sheet edge" }
                val bar = assertActions("device-detail-actions", "关闭", "保存备注", "删除设备")
                val barTop = bar.positionInWindow.y
                check(body.positionInWindow.y + body.size.height <= barTop + 1f) { "Device actions overlap the scrolling body" }
                scrollToEdge(body, end = true)
                val after = assertActions("device-detail-actions", "关闭", "保存备注", "删除设备")
                check(abs(after.positionInWindow.y - barTop) <= 1f) { "Device actions moved with the scrolling body" }
                textNode("9 级厂家", tagged("device-detail-content"), exact = true)
                scrollToEdge(tagged("device-detail-content"), end = false)
                settle(24)
                requireVisible(tagged("device-alias-input"), "device-alias-input after scroll")
                val returned = assertActions("device-detail-actions", "关闭", "保存备注", "删除设备")
                check(abs(returned.positionInWindow.y - barTop) <= 1f) { "Device actions moved after returning to the top" }
                println("popup-detail: " + shot.name + " insetDp=" + left / dp + "/" + right / dp + " fixedActionsTop=" + barTop)
            }
            fun snapshotTail() {
                check(snapshotsBefore.size == 20 && AppStore.snapshotIds() == QA_POPUP_SNAPSHOT_IDS.reversed())
                val clear = tagged("snapshot-clear-all")
                scrollToEdge(clear, end = true)
                val row = tagged("snapshot-row-" + QA_POPUP_SNAPSHOT_IDS.first())
                val delete = tagged("snapshot-delete-" + QA_POPUP_SNAPSHOT_IDS.first())
                requireVisible(row, "20th snapshot row")
                requireVisible(delete, "20th snapshot independent delete")
                requireVisible(tagged("snapshot-clear-all"), "snapshot-clear-all")
                val scroll = scrollContainer(tagged("snapshot-clear-all"))
                val axis = scroll.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!
                check(axis.maxValue() > 0f && axis.maxValue() - axis.value() <= 1f) { "Twenty snapshots did not reach the actual scroll end" }
                val clearBottom = tagged("snapshot-clear-all").positionInWindow.y + tagged("snapshot-clear-all").size.height
                val gap = minOf(scroll.boundsInWindow.bottom, sceneHeightPx().toFloat()) - clearBottom
                // CouiPage owns its 16dp tail gap; Desktop has no system navigation/IME inset.
                check(gap >= 16f * dp - 2f * DENSITY) { "Snapshot clear action lacks its desktop tail clearance: " + gap / dp }
                println("popup-snapshot-tail: " + shot.name + " count=20 scroll=" + axis.value() + "/" + axis.maxValue() + " desktopTailDp=" + gap / dp)
            }
            check(Bms.repository.linkState.value == LinkState.Idle && !Bms.repository.previewActive.value) { "Popup suite must stay offline" }
            when (kind) {
                PopupCheck.DeviceDetail -> openDeviceDetail()
                PopupCheck.DeviceDelete -> {
                    openDeviceDetail()
                    click(textNode("删除设备", tagged("device-detail-actions"), exact = true), "device-delete-entry")
                    val dialog = requireType(dialog = true)
                    textNode("删除设备", dialog, exact = true)
                    textNode("保存的密码与全部数据快照将一并删除", dialog)
                    requireVisible(action(textNode("取消", dialog, exact = true)), "device delete cancel")
                    requireVisible(action(textNode("删除", dialog, exact = true)), "device delete confirmation")
                }
                PopupCheck.SnapshotsTail -> snapshotTail()
                PopupCheck.SnapshotDelete -> {
                    snapshotTail()
                    click(tagged("snapshot-delete-" + QA_POPUP_SNAPSHOT_IDS.first()), "snapshot-delete-entry")
                    val dialog = requireType(dialog = true)
                    textNode("删除快照", dialog, exact = true)
                    textNode("11-29 10:00", dialog)
                    requireVisible(action(textNode("取消", dialog, exact = true)), "snapshot delete cancel")
                    requireVisible(action(textNode("删除", dialog, exact = true)), "snapshot delete confirmation")
                }
                PopupCheck.SnapshotsClear -> {
                    snapshotTail()
                    click(tagged("snapshot-clear-all"), "snapshot-clear-entry")
                    val dialog = requireType(dialog = true)
                    textNode("将删除全部 20 张快照", dialog)
                    requireVisible(action(textNode("取消", dialog, exact = true)), "snapshot clear cancel")
                    requireVisible(action(textNode("全部删除", dialog, exact = true)), "snapshot clear confirmation")
                }
                PopupCheck.PasswordInput -> {
                    openDeviceDetail()
                    val passwordEntry = reveal {
                        tagged("device-detail-content").descendants().first { matches(it, "3 级", exact = true) }
                    }
                    click(passwordEntry, "password-input-entry")
                    val dialog = requireType(dialog = true)
                    textNode("第三组密码", dialog, exact = true)
                    textNode("离线保存到此设备的本地档案，连接后再校验。", dialog)
                    val input = dialog.descendants().firstOrNull { it.config.getOrNull(SemanticsActions.SetText)?.action != null }
                        ?: error("Password input semantics are missing")
                    requireVisible(input, "password input")
                    val saveBefore = action(textNode("保存", dialog, exact = true))
                    check(SemanticsProperties.Disabled in saveBefore.config) { "Empty password must disable saving" }
                    check(input.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("12345678")) == true)
                    settle(8)
                    val saveAfter = action(textNode("保存", requireType(dialog = true), exact = true))
                    check(SemanticsProperties.Disabled !in saveAfter.config) { "Nonempty local password input did not enable saving" }
                    requireVisible(saveAfter, "password save")
                    requireVisible(action(textNode("取消", tagged("app-modal-dialog"), exact = true)), "password cancel")
                    // 不点击保存；输入只存在当前组合的 remember 状态。
                }
                PopupCheck.Scan -> {
                    click(textNode("＋", exact = true), "scan-entry")
                    val sheet = requireType(dialog = false)
                    textNode("附近的设备", sheet, exact = true)
                    textNode("当前平台未启用蓝牙扫描", sheet)
                    val bar = assertActions("scan-actions", "关闭", "连接")
                    val top = bar.positionInWindow.y
                    check(SemanticsProperties.Disabled in action(textNode("连接", bar, exact = true)).config) { "Unselected scan connect must stay disabled" }
                    val history = sheet.descendants().firstOrNull { matches(it, QA_POPUP_NAME, exact = true) }
                        ?: error("Scan history fixture missing")
                    scrollToEdge(history, end = true)
                    textNode(QA_POPUP_NAME, tagged("app-bottom-sheet"), exact = true)
                    val after = assertActions("scan-actions", "关闭", "连接")
                    check(abs(after.positionInWindow.y - top) <= 1f) { "Scan actions moved with the scrolling history" }
                    // 不点历史设备/连接，ShotTransport.supportsScan=false，不发起真实 BLE 操作。
                }
            }
            check(DeviceProfiles.all() == profilesBefore && AppStore.loadSnapshots() == snapshotsBefore) { "Popup review changed saved profiles or snapshots" }
            check(MockBms.liveParams.value == paramsBefore && MockBms.plainPasswords.value == passwordsBefore) { "Popup review changed device parameters or passwords" }
            check(Bms.repository.linkState.value == LinkState.Idle && !Bms.repository.previewActive.value) { "Popup review started a connection or snapshot preview" }
            println("popup-assertions: " + shot.name + " type/visibility and read-only state passed; desktopInsets=0")
        }
        check(presentedRoute == shot.route) { "Expected ${shot.route}, presented $presentedRoute" }
        val file = File(outDir, "${shot.name}$shotSuffix.png")
        scene.render(t).use { img ->
            val data = img.encodeToData(EncodedImageFormat.PNG, 100) ?: error("PNG encode failed")
            data.use { file.writeBytes(it.bytes) }
        }
        val decoded = ImageIO.read(file) ?: error("PNG decode failed: $file")
        check(decoded.width == sceneWidthPx() && decoded.height == sceneHeightPx()) {
            "PNG dimensions do not match the requested viewport: $file"
        }
        println("shot: ${shot.name}$shotSuffix.png")
    } catch (e: Throwable) {
        throw IllegalStateException("shot FAILED ${shot.name}", e)
    } finally {
        scene.close()
    }
}

fun main(args: Array<String>) {
    shotDensity = System.getenv("SHOT_DENSITY")?.toFloatOrNull() ?: 2f
    require(shotDensity.isFinite() && shotDensity > 0f) { "SHOT_DENSITY must be finite and positive" }
    val sizeSpec = System.getenv("SHOT_SIZE")
    if (sizeSpec != null) {
        // 两种口径：纯数字 = 窄屏档（宽 size、高按 640/360 比例）；"WxH" = 任意画布（横屏表盘 914x411 用这个）
        val wxh = sizeSpec.split('x', 'X').mapNotNull { it.trim().toIntOrNull() }
        if (wxh.size == 2) {
            shotW = wxh[0].toFloat(); shotH = wxh[1].toFloat()
            shotSuffix = "-${wxh[0]}x${wxh[1]}"
        } else {
            val size = sizeSpec.toIntOrNull()
            if (size != null) {
                shotW = size.toFloat()
                shotH = (size * 640 / 360).toFloat()
                shotSuffix = "-${size}"
            }
        }
    }
    System.getenv("SHOT_PIXELS")?.let { spec ->
        val sizes = parseShotPixelSizes(spec)
        require(sizes.size == 1) { "Use one exact WxH per SHOT_PIXELS run" }
        shotPixelSize = sizes.single()
        shotW = shotPixelSize!!.widthPx / DENSITY
        shotH = shotPixelSize!!.heightPx / DENSITY
        shotSuffix += "-px" + shotPixelSize!!.widthPx + "x" + shotPixelSize!!.heightPx + "-d" + (DENSITY * 160f).roundToInt()
    }
    val fixturesOnly = System.getenv("SHOT_FIXTURES") == "1"
    val reviewOnly = System.getenv("SHOT_REVIEW") == "1"
    val repairOnly = System.getenv("SHOT_REPAIR") == "1"
    val brandsOnly = System.getenv("SHOT_BRANDS") == "1"
    val popupsOnly = System.getenv("SHOT_POPUPS") == "1"
    require(listOf(fixturesOnly, reviewOnly, repairOnly, brandsOnly, popupsOnly).count { it } <= 1) { "Select one screenshot suite per run" }
    require(!reviewOnly || withData) { "SHOT_REVIEW requires seeded QA data (do not set SHOT_SEED=0)" }
    val baseDir = File(args.firstOrNull() ?: "build/shots", when {
        reviewOnly -> "review"
        fixturesOnly -> "synthetic-fixtures"
        repairOnly -> "repair"
        brandsOnly -> "brands"
        popupsOnly -> "popups"
        withData -> "seeded"
        else -> "offline"
    })
    // 界面大小档位（可选）：复核「小/标准/大/特大」四档排版用；文件名带 -s<百分比>，
    // 不设则标准档——不设时绝不覆盖带档位后缀的图，避免把放大后的排版当成标准档
    System.getenv("SHOT_UI_SCALE")?.toFloatOrNull()?.takeIf { it != 1f }?.let { s ->
        io.github.lswlc33.maibms.ui.setUiScale(s)
        shotSuffix += "-s" + (s * 100).toInt()
    }
    // 取色方式档位（可选）：验收莫奈/自定义主题色时用。桌面端 AppStore 默认是内存实现，
    // 这里在开拍前设值即可，不会污染用户本机落盘的外观设置。
    // SHOT_COLOR_MODE=default|monet|custom，SHOT_COLOR_KEY=ARGB 十六进制（custom 时生效）
    System.getenv("SHOT_COLOR_MODE")?.trim()?.takeIf { it.isNotEmpty() }?.let { mode ->
        io.github.lswlc33.maibms.data.AppStore.colorMode = mode
        shotSuffix += "-$mode"
        System.getenv("SHOT_COLOR_KEY")?.trim()?.takeIf { it.isNotEmpty() }?.toLongOrNull(16)?.let { argb ->
            io.github.lswlc33.maibms.data.AppStore.keyColorArgb = argb
            shotSuffix += "-" + argb.toString(16).padStart(8, '0').takeLast(6)
        }
    }
    val only = args.drop(1) + System.getenv("SHOT_SCENES").orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
    val suite = when {
        reviewOnly -> reviewShots
        fixturesOnly -> fixtureShots
        repairOnly -> repairShots
        brandsOnly -> brandShots
        popupsOnly -> popupShots
        else -> shots
    }
    val unknown = only.toSet() - suite.map { it.name }.toSet()
    require(unknown.isEmpty()) { "Unknown screenshot scenarios: $unknown" }
    val selected = suite.filter { only.isEmpty() || it.name in only }
    check(baseDir.isDirectory || baseDir.mkdirs()) { "Cannot create $baseDir" }
    val outDir = Files.createTempDirectory(baseDir.toPath(), "run-").toFile()
    println("expected PNGs: ${selected.size} -> ${outDir.absolutePath}")
    // start() 只装配一次收集器，整个 runner 使用同一份传输；App() 内重复 start() 无副作用。
    val transport = ShotTransport()
    AppStore.autoReconnect = false
    Bms.repository.setRealTransport(transport)
    Bms.repository.start()
    runBlocking { selected.forEach { shoot(it, outDir, transport) } }
    val expectedNames = selected.map { "${it.name}$shotSuffix.png" }.toSet()
    check(outDir.list()?.toSet() == expectedNames) { "Screenshot set does not match the expected scenarios" }
    println("done: ${expectedNames.size}/${selected.size} PNGs -> ${outDir.absolutePath}")
}
