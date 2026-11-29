package io.github.lswlc33.maibms.data

import io.github.lswlc33.maibms.transport.BleChannel
import io.github.lswlc33.maibms.transport.DeviceFamily
import io.github.lswlc33.maibms.protocol.board.BoardSetting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 极简键值持久化：记住上次连接的设备与各设备密码（协议层无状态，这些必须落在本地）。
 * 平台在启动时注入实现（Android=SharedPreferences，桌面=用户目录文件），未注入时退化为内存。
 */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

private object MemoryStore : KeyValueStore {
    private val map = mutableMapOf<String, String>()
    override fun get(key: String): String? = map[key]
    override fun put(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
}

object AppStore {
    var store: KeyValueStore = MemoryStore

    fun get(key: String): String? = runCatching { store.get(key) }.getOrNull()
    fun put(key: String, value: String?) = runCatching { store.put(key, value) }.let { }

    // ---- 上次连接的设备 ----
    var savedAddress: String?
        get() = get(KEY_ADDR)
        set(v) = put(KEY_ADDR, v)

    var savedDeviceName: String?
        get() = get(KEY_NAME)
        set(v) = put(KEY_NAME, v)

    // ---- 密码库（跟随历史设备档案存储，见 DeviceProfiles；旧复合格式由迁移接管） ----

    fun loadPassword(address: String, level: Int): String? =
        DeviceProfiles.find(address)?.passwords?.get(level)

    fun savePassword(address: String, level: Int, password: String) {
        DeviceProfiles.setPassword(address, level, password)
    }

    /** 删掉该级密码（校验失败说明存的是错的） */
    fun removePassword(address: String, level: Int) {
        DeviceProfiles.removePassword(address, level)
    }

    /** 自动重连目标：null/空 = 上次连接的设备；指定设备被删除后由消费方回退默认 */
    var autoConnectAddress: String?
        get() = get(KEY_AUTOCONNECT)?.takeIf { it.isNotBlank() }
        set(v) = put(KEY_AUTOCONNECT, v?.takeIf { it.isNotBlank() })

    /** 更新渠道：stable=稳定版（正式 Release，默认）；preview=预览版（含 Prerelease） */
    var updateChannel: String
        get() = get(KEY_UPDATE_CHANNEL) ?: "stable"
        set(v) = put(KEY_UPDATE_CHANNEL, v)

    // ---- 配置缓存（≠ 快照）：自动重连设备「上次成功连接」的设置项，仅供未连接时只读展示 ----

    /**
     * 每台设备一份配置缓存（设置项 + 身份区，不含任何实时数据）。
     * 配置项不是实时数据、不常变动，缓存它让未连接时配置页/关于页仍有内容可看。
     */
    @Serializable
    data class ParamsCache(
        val savedAt: Long,
        val params: Map<Int, Int>,
        val identity: Map<String, String>,
        val family: DeviceFamily = DeviceFamily.Unknown,
        val boardSettings: List<BoardSetting> = emptyList(),
    )

    fun saveParamsCache(address: String, cache: ParamsCache) {
        put(paramsCacheKey(address), jsonForCache.encodeToString(ParamsCache.serializer(), cache))
    }

    fun loadParamsCache(address: String): ParamsCache? =
        get(paramsCacheKey(address))?.let { text ->
            runCatching { jsonForCache.decodeFromString(ParamsCache.serializer(), text) }.getOrNull()
        }

    fun deleteParamsCache(address: String) = put(paramsCacheKey(address), null)

    private val jsonForCache = Json { ignoreUnknownKeys = true }
    private fun paramsCacheKey(address: String) = "cache.params.$address"

    /** 是否允许「启动即自动重连」：用户主动断开后置 false，重新选设备后置 true */
    var autoReconnect: Boolean
        get() = get(KEY_AUTOCONN) != "0"
        set(v) = put(KEY_AUTOCONN, if (v) "1" else "0")

    /** 连接后自动升级到的目标等级（0 = 自动取已记住的最高可用级） */
    var autoUpgradeTarget: Int
        get() = get(KEY_AUTOUP)?.toIntOrNull() ?: 0
        set(v) = put(KEY_AUTOUP, v.toString())

    // ---- BLE 通道偏好（按设备记住；docs/02-蓝牙链路.md §2.2）----

    /** 该设备上次使用的通道 id（用户手动切换后写入）；null = 按默认优先顺序探测 */
    fun loadChannel(address: String?): String? = address?.let { get("ble.channel.$it") }

    fun saveChannel(address: String?, channelId: String?) {
        if (address.isNullOrBlank()) return
        put("ble.channel.$address", channelId)
    }

    /** 该设备记忆的通道（非法/未记录返回 null） */
    fun channelFor(address: String?): BleChannel? = BleChannel.byId(loadChannel(address))

    /** 记住该设备使用的通道 */
    fun setChannelFor(address: String?, channel: BleChannel) = saveChannel(address, channel.id)

    // ---- 数据快照（JSON 全文存 KV；索引行管理列表，新在前，上限自动滚动） ----

    private val snapshotLock = PlatformLock()
    private val _snapshotRevision = MutableStateFlow(0L)

    /** 最新快照存储修订号：允许合并连续变更，收到后重读列表；同 id 覆盖也会递增。 */
    val snapshotRevision = _snapshotRevision.asStateFlow()

    /** 连接完成全量同步后是否自动记录快照（默认开） */
    var snapshotEnabled: Boolean
        get() = get(KEY_SNAP_ENABLED) != "0"
        set(v) = put(KEY_SNAP_ENABLED, if (v) "1" else "0")

    /** 已保存快照的 id 列表（epoch ms），新的在前 */
    fun snapshotIds(): List<Long> =
        get(KEY_SNAP_INDEX)?.split(',')?.mapNotNull { it.toLongOrNull() } ?: emptyList()

    fun loadSnapshotJson(id: Long): String? = get(snapKey(id))

    /** 写入一张快照并维护索引；超过 [SNAPSHOT_MAX] 张时淘汰最旧的 */
    fun saveSnapshotJson(id: Long, json: String) = withLock(snapshotLock) {
        val previous = snapshotIds()
        val merged = (listOf(id) + previous.filterNot { it == id }).take(SNAPSHOT_MAX)
        put(snapKey(id), json)
        previous.filterNot { it in merged }.forEach { put(snapKey(it), null) }
        put(KEY_SNAP_INDEX, merged.joinToString(","))
        _snapshotRevision.value += 1L
    }

    fun deleteSnapshot(id: Long) = withLock(snapshotLock) {
        put(snapKey(id), null)
        put(KEY_SNAP_INDEX, snapshotIds().filterNot { it == id }.joinToString(",").ifBlank { null })
        _snapshotRevision.value += 1L
    }

    fun clearSnapshots() = withLock(snapshotLock) {
        snapshotIds().forEach { put(snapKey(it), null) }
        put(KEY_SNAP_INDEX, null)
        _snapshotRevision.value += 1L
    }

    /** 全部已存快照（解码失败的残条跳过）；级联删除与快照列表页共用 */
    fun loadSnapshots(): List<BmsSnapshot> = withLock(snapshotLock) {
        snapshotIds().mapNotNull { id -> loadSnapshotJson(id) }
    }.mapNotNull { SnapshotCodec.decode(it) }

    /** 删除某设备名下的全部快照（历史设备删除时级联调用） */
    fun deleteSnapshotsForDevice(address: String) {
        loadSnapshots().filter { it.deviceAddress == address }.forEach { deleteSnapshot(it.id) }
    }

    private fun snapKey(id: Long) = "snapshot.$id"

    private const val SNAPSHOT_MAX = 20

    // ---- 界面偏好 ----
    /** "system" | "light" | "dark" */
    var themeMode: String
        get() = get(KEY_THEME) ?: "system"
        set(v) = put(KEY_THEME, v)

    /** "default" | "monet" | "custom" */
    var colorMode: String
        get() = get(KEY_COLOR_MODE) ?: "default"
        set(v) = put(KEY_COLOR_MODE, v)

    /** 自定义主题色的 ARGB 值，默认使用项目主色。 */
    var keyColorArgb: Long
        get() = get(KEY_KEY_COLOR)?.toLongOrNull() ?: 0xFF4CAF50L
        set(v) = put(KEY_KEY_COLOR, v.toString())

    /**
     * 中继信息卡（仅电量计模式）是否已收起，默认**展开**。
     *
     * 这张卡说的是"本机这台电量计正在中继哪块保护板"，属于连上后看一眼就够的信息，
     * 却常驻在卡1 下方、跟着固定头部不随列表滚动，一直白占着几行。收起后卡1 右上角留一枚
     * 「中继信息」小标（点卡1 或点小标都重新展开）。
     * 落盘理由：用户既然嫌它占地方，这份表态就该跨重启有效——不落盘的话每次冷启动
     * （Android 退后台被回收也算）都会自己弹回来，等于每天要重新收一次。
     */
    var relayCardCollapsed: Boolean
        get() = get(KEY_RELAY_COLLAPSED) == "1"
        set(v) = put(KEY_RELAY_COLLAPSED, if (v) "1" else "0")

    private const val KEY_RELAY_COLLAPSED = "ui.relayCardCollapsed"

    // ---- 开发者日志偏好（BmsLog 启动时读回，设置页修改即落盘） ----

    /** 帧级日志（TX/RX 报文）开关 */
    var logFrameOn: Boolean
        get() = get(KEY_LOG_FRAME) == "1"
        set(v) = put(KEY_LOG_FRAME, if (v) "1" else "0")

    /** 最低显示级别："D" / "I" / "W" / "E"（非法值回退 INFO） */
    var logMinLevel: String
        get() = get(KEY_LOG_LEVEL) ?: "I"
        set(v) = put(KEY_LOG_LEVEL, v)

    private const val KEY_LOG_FRAME = "log.frameOn"
    private const val KEY_LOG_LEVEL = "log.minLevel"

    // ---- 后台策略（退到后台之后干什么） ----

    /**
     * 后台监控开关（默认**关**）。
     *
     * - 关：退到后台暂停轮询（省电，回前台立即恢复）——这是默认档，也是"什么都不做"的反面：
     *   此前退到后台仍按 600ms 轮询、占着 BLE 连接，却没有任何展示或通知，电耗换不回东西；
     * - 开：Android 起前台服务保活 + 持续轮询，保护/告警触发与失联会发系统通知。
     *
     * 需要平台支持（见 [io.github.lswlc33.maibms.ui.Notifications] 是否被注入实现）。
     */
    var backgroundMonitor: Boolean
        get() = get(KEY_BG_MONITOR) == "1"
        set(v) = put(KEY_BG_MONITOR, if (v) "1" else "0")

    /** 告警通知开关（默认开，但受 [backgroundMonitor] 约束：不保活就收不到） */
    var alarmNotify: Boolean
        get() = get(KEY_ALARM_NOTIFY) != "0"
        set(v) = put(KEY_ALARM_NOTIFY, if (v) "1" else "0")

    private const val KEY_BG_MONITOR = "notify.backgroundMonitor"
    private const val KEY_ALARM_NOTIFY = "notify.alarm"

    // ---- 功率换挡进度条（仪表盘卡3，纯展示的情绪价值） ----

    /** 换挡进度条开关（点击卡3切换，默认开） */
    var powerGaugeEnabled: Boolean
        get() = get(KEY_POWER_GAUGE) != "0"
        set(v) = put(KEY_POWER_GAUGE, if (v) "1" else "0")

    /**
     * 功率阶梯（W）：第 1 个是**副档位上限**（负数，充电/动能回收共用，固定量程），
     * 后三个是放电一/二/三档上限（正数升序）。默认 -1500/1000/3000/5000——开箱即有表，
     * 「不设阶梯」不再是合法状态（双击才是关表的唯一开关）。
     * 读取时规范化（见 [normalizePowerStages]）：老数据（如只有 1000/2000/3000 三个正档）
     * 也能平滑升级——补上默认副档位，正档不足三个用默认值补足。
     */
    var powerStagesW: List<Int>
        get() = normalizePowerStages(
            get(KEY_POWER_STAGES)?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()
        )
        set(v) = put(KEY_POWER_STAGES, normalizePowerStages(v).joinToString(","))

    private const val KEY_POWER_GAUGE = "ui.powerGauge"
    private const val KEY_POWER_STAGES = "ui.powerStagesW"

    // ---- 横屏表盘 ----

    /** 表盘功率盘显示单位：true=kW，false=W（默认，即「瓦」） */
    var clusterPowerKw: Boolean
        get() = get(KEY_CLUSTER_POWER_KW) == "1"
        set(v) = put(KEY_CLUSTER_POWER_KW, if (v) "1" else "0")

    private const val KEY_CLUSTER_POWER_KW = "cluster.powerKw"

    /**
     * 手动进入仪表视图（横屏表盘）：三端都有入口，不依赖屏幕方向/宽度。
     *
     * 落盘：用户明确要的表盘视图属于"长期偏好"（与主题、kW/W、界面大小同类），
     * 重启后仍按上次的进入；表盘内「退出仪表」会清掉它。
     * 与之相对，"退出后本段宽窗口不再自动进"那个表态不落盘（见 ui/ClusterMode.kt）。
     */
    var clusterForced: Boolean
        get() = get(KEY_CLUSTER_FORCED) == "1"
        set(v) = put(KEY_CLUSTER_FORCED, if (v) "1" else "0")

    private const val KEY_CLUSTER_FORCED = "ui.clusterForced"

    // ---- 界面大小（整体缩放） ----

    /**
     * 界面大小：五档预设 [UI_SCALE_PRESETS]（小 / 标准 / 大 / 特大 / 超大），默认 0.85。
     *
     * 这是**整体缩放**：文字、间距、图标、卡高一起按比例变（不是只改字号），
     * 由 `BmsTheme` 覆盖 `LocalDensity` 落地（dp 与 sp 同乘，系统字号缩放仍然生效）。
     * 读写都吸附到最近档位，非法值兜底回标准档。
     */
    var uiScale: Float
        get() = get(KEY_UI_SCALE)?.toFloatOrNull()?.let { nearestUiScale(it) } ?: UI_SCALE_DEFAULT
        set(v) = put(KEY_UI_SCALE, nearestUiScale(v).toString())

    private const val KEY_UI_SCALE = "ui.scale"

    /**
     * 轮询间隔（ms）：三档预设 [POLL_INTERVAL_PRESETS_MS]（300 / 600 / 900），默认 600。
     * 900 = 更稳更省电（弱信号场景）；300 = 数据最跟手（弱信号下可能丢帧）。
     * 读写都吸附到最近档位；老版本开发者页存过任意值（旧键 `test.pollIntervalMs`），
     * 读取时同样吸附迁移，无需手动清理。
     */
    var pollIntervalMs: Int
        get() {
            val raw = get(KEY_POLL_INTERVAL)?.toIntOrNull()
                ?: get(KEY_POLL_INTERVAL_LEGACY)?.toIntOrNull()
            return raw?.let { nearestPollPreset(it) } ?: POLL_INTERVAL_DEFAULT_MS
        }
        set(v) = put(KEY_POLL_INTERVAL, nearestPollPreset(v).toString())

    private const val KEY_POLL_INTERVAL = "device.pollIntervalMs"
    private const val KEY_POLL_INTERVAL_LEGACY = "test.pollIntervalMs"   // 旧测试项的键：只读迁移

    private const val KEY_AUTOCONN = "device.autoReconnect"
    private const val KEY_AUTOUP = "device.autoUpgradeTarget"
    internal const val KEY_PROFILES_V1 = "device.profiles.v1"   // 历史设备档案 JSON（DeviceProfiles 读写）
    internal const val KEY_PW = "device.passwords"              // 旧格式密码串：仅供 DeviceProfiles 迁移读取
    private const val KEY_AUTOCONNECT = "device.autoConnect"    // 自动重连显式目标（空=上次连接）
    private const val KEY_UPDATE_CHANNEL = "ui.updateChannel"   // 更新渠道：stable / preview
    private const val KEY_SNAP_ENABLED = "snapshot.enabled"
    private const val KEY_SNAP_INDEX = "snapshot.index"
    private const val KEY_THEME = "ui.theme"
    private const val KEY_COLOR_MODE = "ui.color.mode"
    private const val KEY_KEY_COLOR = "ui.key.color"
    private const val KEY_ADDR = "device.address"
    private const val KEY_NAME = "device.name"
}

/* ---------- 功率阶梯（换挡进度条）的默认值与规范化 ---------- */

/** 功率阶梯默认值：副档位（充电/动能回收共用，负值）+ 放电一/二/三档上限（正数升序） */
val DEFAULT_POWER_STAGES = listOf(-1500, 1000, 3000, 5000)

/**
 * 把任意输入规范化为 `[副档位(负), 一档, 二档, 三档]`：
 * - 副档位取第一个负值，没有则用默认 -1500（老数据平滑升级）；
 * - 正档去重升序取前 3 个，不足三个用默认 1000/3000/5000 补足（不与已有值重复）。
 * 幂等：对规范化结果再跑一次不变。
 */
fun normalizePowerStages(raw: List<Int>): List<Int> {
    val sub = raw.firstOrNull { it < 0 } ?: DEFAULT_POWER_STAGES.first()
    val positives = raw.filter { it > 0 }.distinct().sorted().take(3).toMutableList()
    for (d in DEFAULT_POWER_STAGES.drop(1)) {
        if (positives.size >= 3) break
        if (d !in positives) positives.add(d)
    }
    positives.sort()
    return listOf(sub) + positives
}

/* ---------- 轮询间隔的三档预设 ---------- */

/** 轮询间隔预设（ms）：顺序即界面展示顺序（300 最跟手 / 600 默认 / 900 更稳），从低到高 */
val POLL_INTERVAL_PRESETS_MS = listOf(300, 600, 900)

/** 默认轮询间隔（ms）：600——数据跟手与链路稳定的平衡点 */
const val POLL_INTERVAL_DEFAULT_MS = 600

/** 任意值吸附到最近的预设档位（并列取列表靠前的，即更低档，如 450 → 300）；空列表兜底回默认 */
internal fun nearestPollPreset(v: Int): Int =
    POLL_INTERVAL_PRESETS_MS.minByOrNull { kotlin.math.abs(it - v) } ?: POLL_INTERVAL_DEFAULT_MS

/* ---------- 界面大小的五档预设 ---------- */

/**
 * 界面缩放预设：比例 → 档位名；顺序即界面展示顺序。
 * 旧档位的存储比例保持不变，仅重命名；新增 0.7 小档，0.85 为新默认标准档。
 * 作用于**整体**（dp 与 sp 同乘），系统字号缩放仍然生效。
 */
val UI_SCALE_PRESETS = listOf(
    0.7f to "小",
    0.85f to "标准",
    1.0f to "大",
    1.15f to "特大",
    1.3f to "超大",
)

/** 默认界面缩放：0.85 = 标准；已保存的比例不迁移，继续保持原大小。 */
const val UI_SCALE_DEFAULT = 0.85f

/** 任意值吸附到最近的预设档位（并列取靠前的）；非法值/空列表兜底回默认 */
internal fun nearestUiScale(v: Float): Float =
    if (v.isFinite()) {
        UI_SCALE_PRESETS.minByOrNull { kotlin.math.abs(it.first - v) }?.first ?: UI_SCALE_DEFAULT
    } else {
        UI_SCALE_DEFAULT
    }
