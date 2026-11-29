package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import io.github.lswlc33.maibms.data.AppStore
import io.github.lswlc33.maibms.data.MockBms
import io.github.lswlc33.maibms.data.hasReading
import io.github.lswlc33.maibms.data.POLL_INTERVAL_PRESETS_MS
import io.github.lswlc33.maibms.data.UI_SCALE_PRESETS
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentDefaults
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults as CouiButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListGroupScope
import io.github.suqi8.coui.kmp.basic.ExpandableGroupArrow
import io.github.suqi8.coui.kmp.basic.ExpandableGroupContent
import io.github.suqi8.coui.kmp.basic.ExpandableGroupHeader
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 设置页分区：COUI 的 PreferenceCategory 标题 + Card + CardListGroup。
 * 行的内距、行高、分隔线全部交给库，本文件不再手画标题行/分隔线。
 * 页面容器统一提供 16dp 横距与 16dp 分区间距；分区自身不再叠加页边距。
 * 分组标题与行内边距保留 COUI 默认值，避免与 ScreenScaffold 重复计入。
 * @param tail 分区标题右侧的次要说明；技术细节（0x23 这类寄存器号）不放在这里
 */
@Composable
private fun SettingsCouiSection(
    title: String? = null,
    tail: String? = null,
    notice: (@Composable () -> Unit)? = null,
    cardTag: String? = null,
    content: CardListGroupScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            PreferenceCategory(
                title = title,
                endWidget = if (tail == null) null else {
                    {
                        CouiText(
                            text = tail,
                            fontSize = COUITheme.textStyles.bodyS.fontSize,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            notice?.invoke()
            Card(Modifier.fillMaxWidth().then(cardTag?.let { Modifier.testTag(it) } ?: Modifier)) {
                CardListGroup(content = content)
            }
        }
    }
}

private fun CardListGroupScope.settingsBasic(
    key: String,
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    endActions: @Composable RowScope.() -> Unit = {},
) {
    item(key = key) {
        BasicComponent(
            title = title,
            summary = summary,
            enabled = enabled,
            onClick = onClick,
            endActions = endActions,
        )
    }
}

/** 身份与诊断数值优先横排，长值可换行，不截断设备标识。 */
private fun CardListGroupScope.settingsValue(key: String, title: String, value: String) {
    item(key = key) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val valueWidth = maxWidth * 0.6f
            BasicComponent(
                title = title,
                endActions = {
                    CouiText(
                        text = value,
                        modifier = Modifier.widthIn(max = valueWidth),
                        fontSize = COUITheme.textStyles.bodyM.fontSize,
                        color = COUITheme.colorScheme.labelSecondary,
                        textAlign = TextAlign.End,
                    )
                },
            )
        }
    }
}

/** 原生展开行提供旋转箭头、展开动画及无障碍展开/收起操作。 */
private fun CardListGroupScope.settingsExpandable(
    key: String,
    title: String,
    summary: String? = null,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: CardListGroupScope.() -> Unit,
) {
    item(key = key) {
        Column(Modifier.fillMaxWidth()) {
            ExpandableGroupHeader(
                title = title,
                summary = summary,
                expanded = expanded,
                onExpandedChange = onExpandedChange,
            )
            ExpandableGroupContent(expanded = expanded) {
                CardListGroup(content = content)
            }
        }
    }
}

private fun CardListGroupScope.settingsArrow(
    key: String,
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    item(key = key) {
        ArrowPreference(title = title, summary = summary, enabled = enabled, onClick = onClick)
    }
}

/* ---------- S10 设置主页（外观/连接/关于 的设置项平铺在本页，不再进二级页） ---------- */

/** 历史设备入口的摘要：台数 + 生效中的重连目标名 */
private fun DeviceEntrySummary(): String {
    val profiles = io.github.lswlc33.maibms.data.DeviceProfiles.all()
    if (profiles.isEmpty()) return "无"
    val auto = AppStore.autoConnectAddress
    val target = auto?.takeIf { addr -> profiles.any { it.address == addr } }
        ?: AppStore.savedAddress
    val targetName = profiles.firstOrNull { it.address == target }?.displayName
    return "${profiles.size} 台 · 重连 " + (targetName ?: "上次连接")
}

@Composable
fun SettingsHomeScreen(
    onOpen: (Route) -> Unit,
    onOpenScan: () -> Unit = {},
    darkOverride: Boolean?,
    onDarkOverrideChange: (Boolean?) -> Unit,
    colorMode: String = "default",
    onColorModeChange: (String) -> Unit = {},
    keyColorArgb: Long = 0xFF4CAF50L,
    onKeyColorChange: (Long) -> Unit = {},
    bottomPadding: androidx.compose.ui.unit.Dp = 20.dp,
    /** 外观板块「UI 预览」载入内置快照后回调（App 跳到仪表盘） */
    onPreviewUi: () -> Unit = {},
) {
    // 外观
    val realBle by MockBms.usingRealBle.collectAsState()
    val scope = rememberCoroutineScope()
    val link by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
    val hint by io.github.lswlc33.maibms.data.Bms.repository.connectHint.collectAsState()
    val manual by io.github.lswlc33.maibms.data.Bms.repository.manualDisconnect.collectAsState()
    val channelActive by io.github.lswlc33.maibms.data.Bms.repository.activeChannel.collectAsState()
    val saved by MockBms.plainPasswords.collectAsState()
    // 关于（身份区）
    val status by MockBms.status.collectAsState()
    val id by MockBms.identity.collectAsState()
    val reading by MockBms.paramsReading.collectAsState()
    val bleName by MockBms.connectedDeviceName.collectAsState()
    val connected = link == io.github.lswlc33.maibms.transport.LinkState.Connected
    val family by io.github.lswlc33.maibms.data.Bms.repository.currentFamily.collectAsState()
    val caps by MockBms.caps.collectAsState()
    val readOnlyBoard = family.isReadOnlyBoard || caps.readOnly
    val meterMode = family.isMeter
    var showAdvancedInfo by remember { mutableStateOf(false) }
    val previewing by io.github.lswlc33.maibms.data.Bms.repository.previewActive.collectAsState()
    // COUI 官方骨架：设置首页形态的折叠大标题 + 顶栏辉光；页面本身录进 backdrop，
    // 之后对话框 / 下拉菜单 / 悬浮栏才能对页面内容做模糊（原先 ScreenScaffold 没有 backdrop）。
    CouiPageScaffold(
        title = "设置",
        topBarStyle = CouiTopBarStyle.SettingsHome,
        wide = isWideWindow(),
        topNotice = {
            when {
                previewing -> InfoBanner("快照预览 · 设备信息不是实时数据", kind = "info")
                hint != null -> InfoBanner(hint!!, kind = "warn", action = "连接设备", onAction = onOpenScan)
                !connected && id.isEmpty() -> InfoBanner(
                    "未连接设备 · 连接后自动读取身份区", kind = "warn",
                    action = "连接设备", onAction = onOpenScan,
                )
                !connected -> InfoBanner(
                    "未连接 · 设备信息为「${MockBms.deviceLabel}」上次成功连接的缓存",
                    kind = "info", action = "连接设备", onAction = onOpenScan,
                )
                reading -> InfoBanner("身份区读取中…", kind = "info")
                id.isEmpty() && !status.hasData -> InfoBanner("设备身份信息尚未返回", kind = "info")
            }
        },
    ) { page ->
        val layoutDirection = LocalLayoutDirection.current
        val pagePadding = page.contentPadding
        Column(
            Modifier.fillMaxSize().couiPageScroll(page).verticalScroll(rememberScrollState())
                .padding(
                    // page.contentPadding 不提供额外横距：页面 16dp + Section 0dp = 16dp。
                    start = pagePadding.calculateLeftPadding(layoutDirection) + 16.dp,
                    end = pagePadding.calculateRightPadding(layoutDirection) + 16.dp,
                    top = pagePadding.calculateTopPadding(),
                    // 悬浮底栏的高度由外层（App.kt）让出；这里保留原有尾距，最后一张卡不会被底栏压住
                    bottom = bottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val uiScale = uiScaleState.value
            SettingsCouiSection("外观") {
                item(key = "theme") {
                    val themeValues: List<Boolean?> = listOf(null, false, true)
                    OverlayDropdownPreference(
                        items = listOf("跟随系统", "浅色", "深色"),
                        selectedIndex = themeValues.indexOf(darkOverride).coerceAtLeast(0),
                        title = "外观模式",
                        onSelectedIndexChange = { onDarkOverrideChange(themeValues[it]) },
                    )
                }
                item(key = "color-mode") {
                    // 桌面端 / iOS / Android 11 及以下没有壁纸取色，系统取色这条不出现：
                    // 选了之后颜色纹丝不动，用户只会当成 bug
                    val allModes = listOf(
                        "default" to "默认",
                        "monet" to "系统取色",
                        "custom" to "自定义",
                    )
                    val colorModes = allModes.filter {
                        it.first != "monet" || platformSupportsDynamicColors()
                    }
                    OverlayDropdownPreference(
                        items = colorModes.map { it.second },
                        selectedIndex = colorModes.indexOfFirst { it.first == colorMode }.coerceAtLeast(0),
                        title = "取色方式",
                        onSelectedIndexChange = { onColorModeChange(colorModes[it].first) },
                    )
                }
                if (colorMode == "custom") {
                    item(key = "key-color") {
                        // 用户可选主题种子色，不是写死的界面文字/背景色；仍由主题生成语义色。
                        val presets = listOf(
                            "绿色" to 0xFF4CAF50L,
                            "蓝色" to 0xFF3B82F6L,
                            "紫色" to 0xFF8B6BD8L,
                            "橙色" to 0xFFD08A28L,
                            "红色" to 0xFFD23B36L,
                            "青色" to 0xFF12A594L,
                        )
                        OverlayDropdownPreference(
                            items = presets.map { it.first },
                            selectedIndex = presets.indexOfFirst { it.second == keyColorArgb }.coerceAtLeast(0),
                            title = "主题色",
                            summary = "选择一个用于界面强调色的预设",
                            onSelectedIndexChange = { index ->
                                presets.getOrNull(index)?.second?.let(onKeyColorChange)
                            },
                        )
                    }
                }
                item(key = "ui-scale") {
                    // 五档预设保持一行下拉，当前档位显示在行尾；缩放说明留在 summary。
                    val idx = UI_SCALE_PRESETS.indices.minByOrNull { abs(UI_SCALE_PRESETS[it].first - uiScale) } ?: 0
                    OverlayDropdownPreference(
                        items = UI_SCALE_PRESETS.map { it.second },
                        selectedIndex = idx,
                        title = "界面大小",
                        summary = "整体缩放：文字、间距、图标、卡片高度一起变（不是只改字号）",
                        onSelectedIndexChange = { i ->
                            val scale = UI_SCALE_PRESETS.getOrNull(i)?.first
                            if (scale != null && scale != uiScale) setUiScale(scale)
                        },
                    )
                }
                item(key = "ui-preview") {
                    val presets = io.github.lswlc33.maibms.data.UiPreview.presets
                    val activePreset = if (previewing) presets.indexOfFirst { it.label == status.deviceName } else -1
                    val savedSnapshot = previewing && activePreset < 0
                    val presetOffset = if (savedSnapshot) 2 else 1
                    var previewBusy by remember { mutableStateOf(false) }
                    val options = buildList {
                        add("关闭预览")
                        if (savedSnapshot) add("当前快照 · "+status.deviceName)
                        addAll(presets.map { it.label })
                    }
                    OverlayDropdownPreference(
                        title = "UI 预览",
                        items = options,
                        selectedIndex = when {
                            savedSnapshot -> 1
                            activePreset >= 0 -> activePreset + presetOffset
                            else -> 0
                        },
                        summary = if (connected) "已连接 · 先断开" else "按品牌实际能力展示；样例离线载入，不连接或写入设备",
                        maxHeight = 420.dp,
                        enabled = !connected && !previewBusy,
                        onSelectedIndexChange = { index ->
                            if (!connected && !previewBusy) {
                                val preset = presets.getOrNull(index - presetOffset)
                                if (index == 0 || preset != null) {
                                    previewBusy = true
                                    scope.launch {
                                        try {
                                            val repository = io.github.lswlc33.maibms.data.Bms.repository
                                            if (index == 0) repository.exitPreview()
                                            else if (preset != null) {
                                                repository.enterPreview(preset.snapshot())
                                                onPreviewUi()
                                            }
                                        } finally {
                                            previewBusy = false
                                        }
                                    }
                                }
                            }
                        },
                    )
                }
            }
            SettingsCouiSection("连接", tail = "蓝牙") {
                settingsBasic("source", "数据来源", summary = if (realBle) "设备蓝牙" else "尚未就绪")
                settingsBasic(
                    key = "link-state",
                    title = "链路状态",
                    summary = when {
                        manual -> "已手动断开"
                        connected -> "已连接"
                        link == io.github.lswlc33.maibms.transport.LinkState.Connecting -> "连接中"
                        link == io.github.lswlc33.maibms.transport.LinkState.Disconnected -> "已断开"
                        else -> "未连接"
                    },
                )
                // 通信通道只选择 BLE 模块，不修改保护板设置。
                if (!meterMode && (caps.antDetails || readOnlyBoard)) {
                    val chActive = channelActive
                    settingsArrow(
                        key = "channel",
                        title = "通信通道",
                        summary = when {
                            !io.github.lswlc33.maibms.data.Bms.repository.supportsChannelSwitch -> "需真机 BLE"
                            chActive != null -> chActive.label
                            else -> "连接后自动探测"
                        },
                        onClick = { onOpen(Route.Channels) },
                    )
                }
                settingsArrow("devices", "历史设备", summary = DeviceEntrySummary(), onClick = { onOpen(Route.Devices) })
                settingsArrow("scan", "重新扫描连接", onClick = onOpenScan)
                if (connected) {
                    item(key = "disconnect") {
                        CouiTextButton(
                            text = "断开连接",
                            modifier = Modifier.fillMaxWidth(),
                            colors = CouiButtonDefaults.textButtonColorsBorderless(textColor = COUITheme.colorScheme.error),
                            onClick = { scope.launch { io.github.lswlc33.maibms.data.Bms.repository.disconnect() } },
                        )
                    }
                }
            }
            // ---- 后台与通知 ----
            // 退到后台之后干什么，此前没有任何策略：仍按 600ms 轮询、占着 BLE 连接，
            // 却没有展示也没有通知（电耗换不回东西）。现在由这一个开关决定两种行为。
            // 只在支持通知的平台（Android）显示整卡：iOS/桌面没有注入通知实现，
            // 没有可操作的开关，整卡「本平台不支持」只是占屏的噪声。
            // 开关展示用户偏好；下方另读服务的 StateFlow，不能把偏好当成正在运行。
            // AppStore 的 KV 本身不可观察，点击后同步更新组合状态以重组开关。
            val notifySupported = io.github.lswlc33.maibms.data.Notifications.supported
            if (notifySupported) {
                var bgMonitor by remember { mutableStateOf(AppStore.backgroundMonitor) }
                var alarmNotify by remember { mutableStateOf(AppStore.alarmNotify) }
                val monitoring by io.github.lswlc33.maibms.data.Notifications.monitoring.collectAsState()
                fun setBgMonitor(v: Boolean) {
                    bgMonitor = v
                    io.github.lswlc33.maibms.data.Bms.repository.setBackgroundMonitor(v)
                }
                SettingsCouiSection("后台与通知", tail = "Android", notice = {
                    monitoring.error?.let { message -> InfoBanner("后台监控失败：$message", kind = "warn") }
                    if (!monitoring.notificationAllowed) {
                        InfoBanner("通知权限未授予 · 请到系统设置允许通知；开关偏好不代表监控服务已运行", kind = "warn")
                    }
                }) {
                    item(key = "background-monitor") {
                        SwitchPreference(title = "后台监控", checked = bgMonitor, onCheckedChange = ::setBgMonitor)
                    }
                    settingsBasic(
                        key = "monitor-state",
                        title = "监控状态",
                        summary = when {
                            monitoring.error != null -> "启动失败"
                            !monitoring.notificationAllowed -> "通知权限未授予"
                            monitoring.running -> "运行中 · 常驻通知"
                            bgMonitor && !connected -> "等待连接"
                            bgMonitor -> "已开启 · 后台生效"
                            else -> "已关闭"
                        },
                    )
                    if (bgMonitor && caps.antDetails) {
                        item(key = "alarm-notify") {
                            SwitchPreference(title = "告警通知", checked = alarmNotify, onCheckedChange = {
                                alarmNotify = it
                                AppStore.alarmNotify = it
                            })
                        }
                    }
                    settingsBasic(
                        key = "monitor-note",
                        title = "后台行为",
                        summary = (if (!caps.antDetails)
                            "退到后台继续读取仪表数据；关闭时暂停轮询省电，回到前台恢复。实时数据中断时可提醒，设备保护状态请查看仪表盘。"
                        else if (bgMonitor)
                            "有连接且通知权限允许时才会保持后台轮询并显示常驻通知，实际状态见上方。保护、告警新触发及设备失联时发通知，前台不重复提醒。"
                        else
                            "关闭时退到后台暂停轮询省电，回到前台立即恢复，连接保留。开启后显示常驻通知，保护、告警触发时可收到提醒。") +
                            "支持时使用安卓原生实时活动，否则显示普通通知；展开可查看电压、电流、功率与全部有效温度。",
                    )
                }
            }
            SettingsCouiSection {
                settingsArrow(
                    key = "snapshots",
                    title = "快照",
                    summary = if (io.github.lswlc33.maibms.data.Bms.repository.previewActive.value) "预览中" else {
                        val n = io.github.lswlc33.maibms.data.AppStore.snapshotIds().size
                        if (n > 0) "$n 张" else null
                    },
                    onClick = { onOpen(Route.Snapshots) },
                )
                // 权限与密码是蚂蚁保护板专有（多级密码校验，0x23）——电量计没有这套机制，不显示入口
                if (caps.permission && !readOnlyBoard) {
                    settingsArrow(
                        key = "password",
                        title = "权限与密码",
                        summary = if (saved.isEmpty()) "尚未记住密码" else "已记住 ${saved.size} 组密码",
                        onClick = { onOpen(Route.Password) },
                    )
                }
                settingsArrow(key = "developer", title = "开发者与诊断", summary = "连接统计、调试与日志", onClick = { onOpen(Route.Developer) })
            }
            // 设备日志（0x13/0x15 历史事件与保护计数）只有真实连接的蚂蚁保护板才有；
            // 电量计无此数据，未连接/演示模式读了也是空——入口随之隐藏
            val boardConnected = connected && family == io.github.lswlc33.maibms.transport.DeviceFamily.Ant
            if (boardConnected) {
                SettingsCouiSection {
                    settingsArrow("event-logs", "设备日志", summary = "历史事件 / 保护次数", onClick = { onOpen(Route.EventLogs) })
                }
            }
            SettingsCouiSection(
                title = "设备信息",
                tail = family.label,
                cardTag = "settings-device-info-card",
            ) {
                if (family.isReadOnlyBoard) settingsValue("mode", "接入模式", "只读")
                if (caps.runtime && status.hasReading("runtime")) settingsValue("runtime", "运行时间", value = status.runtime)
                id["swVersion"]?.takeIf { it.isNotBlank() }?.let { settingsValue("swVersion", "软件版本", value = it) }
                id["hwVersion"]?.takeIf { it.isNotBlank() }?.let { settingsValue("hwVersion", "硬件版本", value = it) }
                val batteryType = id["batteryType"] ?: status.batteryType.takeUnless { it == "--" }
                batteryType?.takeIf { it.isNotBlank() }?.let { settingsValue("batteryType", "电池类型", value = it) }
                listOf("serialNo" to "序列号", "cellCount" to "电芯串数", "model" to "设备型号",
                    "productName" to "产品型号", "packSerial" to "电池组序列号", "productionDate" to "生产日期")
                    .forEach { (key, label) -> id[key]?.takeIf { it.isNotBlank() }?.let { settingsValue(key, label, value = it) } }
                bleName?.trim()?.takeIf { it.isNotBlank() }?.let { settingsValue("ble-name", "蓝牙名称", value = it) }
                settingsExpandable(
                    key = "advanced-information",
                    title = "高级信息",
                    summary = "设备标识与连接细节，仅用于排查问题",
                    expanded = showAdvancedInfo,
                    onExpandedChange = { showAdvancedInfo = it },
                ) {
                    if (caps.antDetails && !readOnlyBoard) {
                        id["boot"]?.takeIf { it.isNotBlank() }?.let { settingsValue("boot", "启动程序版本", value = it) }
                        settingsValue("device-address", "设备协议地址", value = "A1")
                        id["packId"]?.takeIf { it.isNotBlank() }?.let { settingsValue("packId", "电池组标识", value = it) }
                        id["codeKey"]?.takeIf { it.isNotBlank() }?.let { settingsValue("codeKey", "设备校验标识（Code Key）", value = it) }
                        settingsValue("ble-address", "蓝牙地址", value = MockBms.savedAddress ?: "--")
                    }
                    channelActive?.let { channel ->
                        settingsValue("channel-id", "通信通道标识", value = "${channel.label} · ${channel.id}")
                    }
                    if (channelActive == null && (!caps.antDetails || readOnlyBoard)) {
                        settingsBasic("advanced-empty", "暂无高级信息", summary = "连接设备并完成读取后可查看")
                    }
                }
            }
            AboutAppCard()
        }
    }
}

/** 设置页结尾的「关于本软件」卡：仓库地址 / 应用版本 / 更新渠道 / 检查更新（GitHub → 国内镜像回退） */
@Composable
private fun AboutAppCard() {
    val scope = rememberCoroutineScope()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<io.github.lswlc33.maibms.data.UpdateChecker.Result?>(null) }
    var channel by remember {
        mutableStateOf(io.github.lswlc33.maibms.data.UpdateChecker.UpdateChannel.fromKey(AppStore.updateChannel))
    }

    val checks = remember { io.github.lswlc33.maibms.data.LatestRequest<io.github.lswlc33.maibms.data.UpdateChecker.UpdateChannel>() }
    DisposableEffect(checks) {
        onDispose { checks.cancel() }
    }

    fun runCheck(ch: io.github.lswlc33.maibms.data.UpdateChecker.UpdateChannel) {
        checks.launch(
            scope = scope,
            key = ch,
            onStart = { checking = true; result = null },
            request = { io.github.lswlc33.maibms.data.UpdateChecker.check(ch) },
            onResult = { if (channel == ch) result = it },
            onFinished = { if (channel == ch) checking = false },
        )
    }

    SettingsCouiSection("关于应用", tail = "MIT · 开源") {
        settingsArrow(
            key = "repository",
            title = "项目仓库",
            summary = "GitHub · lswlc33/maibms",
            onClick = { runCatching { uriHandler.openUri(io.github.lswlc33.maibms.data.UpdateChecker.REPO_URL) } },
        )
        settingsBasic("version", "当前版本", summary = io.github.lswlc33.maibms.data.AppVersion.name)
        // 两档渠道改成下拉：不在这一屏常驻两行 radio，也不再用第二个「更新」入口
        val channels = io.github.lswlc33.maibms.data.UpdateChecker.UpdateChannel.entries
        item(key = "update-channel") {
            OverlayDropdownPreference(
                items = channels.map { it.label },
                selectedIndex = channels.indexOf(channel).coerceAtLeast(0),
                title = "更新渠道",
                onSelectedIndexChange = { i ->
                    val ch = channels[i]
                    if (ch != channel) {
                        channel = ch
                        AppStore.updateChannel = ch.key
                        result = null
                        runCheck(ch)
                    }
                },
            )
        }
        settingsBasic(
            key = "check-update",
            title = "检查更新",
            summary = if (checking) "检查中…" else when (val r = result) {
                null -> null
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.UpToDate -> "已是最新"
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.Update ->
                    if (r.info.prerelease) "发现预览版 v${r.latest}" else "发现新版 v${r.latest}"
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.Ahead -> "预览版领先正式版"
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.PrereleaseSuperseded ->
                    "测试版已有正式版 v${r.official}"
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.Failed -> "检查失败"
            },
            enabled = !checking,
            onClick = { runCheck(channel) },
        )
    }
    when (val r = result) {
        is io.github.lswlc33.maibms.data.UpdateChecker.Result.Update -> InfoBanner(
            if (r.info.prerelease)
                "发现预览版 v${r.latest}（当前 v${io.github.lswlc33.maibms.data.AppVersion.name}）· 预览版可能不稳定"
            else
                "发现新版本 v${r.latest}（当前 v${io.github.lswlc33.maibms.data.AppVersion.name}）· 点这里去下载",
            kind = "info",
            action = "去下载",
            // 一律跳官网下载区（镜像直链 + 正式/测试切换），不跳 GitHub——国内直连经常打不开
            onAction = { runCatching { uriHandler.openUri(io.github.lswlc33.maibms.data.UpdateChecker.DOWNLOAD_PAGE_URL) } },
        )
        is io.github.lswlc33.maibms.data.UpdateChecker.Result.PrereleaseSuperseded -> InfoBanner(
            "当前测试版 v${io.github.lswlc33.maibms.data.AppVersion.name} 已有对应的正式版 v${r.official}" +
                "· 稳定版渠道只提示正式版，要继续收测试版请切回预览版渠道",
            kind = "info",
            action = "装正式版",
            onAction = { runCatching { uriHandler.openUri(io.github.lswlc33.maibms.data.UpdateChecker.DOWNLOAD_PAGE_URL) } },
        )
        is io.github.lswlc33.maibms.data.UpdateChecker.Result.Ahead -> InfoBanner(
            "当前预览版 v${r.local} 比最新正式版 v${r.remote} 还新 · 预览版渠道才有更新的构建",
            kind = "info", action = "去下载",
            onAction = { runCatching { uriHandler.openUri(io.github.lswlc33.maibms.data.UpdateChecker.DOWNLOAD_PAGE_URL) } },
        )
        is io.github.lswlc33.maibms.data.UpdateChecker.Result.Failed -> InfoBanner(
            "更新检查失败（网络不可达或被拦截）· 可到官网下载页直接取安装包",
            kind = "warn",
            action = "去下载",
            onAction = { runCatching { uriHandler.openUri(io.github.lswlc33.maibms.data.UpdateChecker.DOWNLOAD_PAGE_URL) } },
        )
        else -> {}
    }
    // 原先是第二条常驻横幅，和结果横幅上下叠着占屏；这类一句话说明降级成脚注
    CouiText(
        "应用只与设备通信；检查更新时仅访问 GitHub/镜像的公开接口",
        fontSize = COUITheme.textStyles.caption.fontSize,
        color = COUITheme.colorScheme.labelSecondary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
    )
}

/* ---------- S13 权限与密码（设备密码库） ---------- */

/** 展示名仅标识密码分组，不推断各权限等级的能力；准确等级统一收在高级信息。 */
private fun passwordGroupTitle(level: Int): String = when (level) {
    1 -> "第一组密码"
    2 -> "第二组密码"
    3 -> "第三组密码"
    4 -> "第四组密码"
    5 -> "第五组密码"
    9 -> "厂家密码"
    else -> "其他密码组"
}

@Composable
fun PasswordScreen(onBack: () -> Unit) {
    val passwords by MockBms.passwords.collectAsState()
    val autoLevel by MockBms.autoUpgradeLevel.collectAsState()
    val status by MockBms.status.collectAsState()
    val saved by MockBms.plainPasswords.collectAsState()
    val link by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
    val connected = link == io.github.lswlc33.maibms.transport.LinkState.Connected
    var editing by remember { mutableStateOf<Int?>(null) }
    var showAdvancedInfo by remember { mutableStateOf(false) }
    val label = MockBms.deviceLabel
    val online = status.hasData
    // 电量计没有多级密码机制；入口虽已隐藏，仍保留深链兜底。
    val isMeter = !MockBms.caps.collectAsState().value.permission
    val previewing by io.github.lswlc33.maibms.data.Bms.repository.previewActive.collectAsState()
    ScreenScaffold(
        title = "权限与密码", onBack = onBack,
        topNotice = {
            if (!isMeter) {
                if (previewing) InfoBanner("快照预览 · 仅管理本地记住的密码", kind = "info")
                else if (!connected) InfoBanner(
                    "未连接设备 · 密码可先存本地，连接后自动校验", kind = "warn",
                )
            }
        },
    ) {
        if (isMeter) {
            SettingsCouiSection {
                settingsBasic(
                    "password-unavailable", "当前设备不支持多级密码",
                    summary = "多级密码校验仅适用于蚂蚁保护板；当前设备的连接选项见只读参数页。",
                )
            }
            return@ScreenScaffold
        }
        SettingsCouiSection {
            settingsBasic("password-device", "当前设备", summary = label)
            settingsBasic(
                "authentication-state", "密码校验状态",
                summary = when {
                    !connected -> "未连接 · 可管理本地记住的密码"
                    !online -> "已连接 · 等待设备返回状态"
                    status.permissionLevel > 0 -> "已通过密码校验"
                    else -> "尚未通过密码校验"
                },
            )
        }
        SettingsCouiSection("设备密码库", tail = "点按编辑") {
            passwords.forEach { pw ->
                val masked = pw.masked ?: "尚未记住"
                settingsBasic(
                    key = "password-${pw.level}",
                    title = passwordGroupTitle(pw.level),
                    summary = if (pw.isCurrent) "$masked · 当前使用" else masked,
                    onClick = { editing = pw.level },
                )
            }
        }
        SettingsCouiSection("连接行为") {
            // 保留所有目标等级，包括自动与厂家密码；只改变面向用户的展示名。
            val levels = listOf(0, 1, 2, 3, 4, 5, 9)
            item(key = "auto-upgrade") {
                OverlayDropdownPreference(
                    items = levels.map { if (it == 0) "自动（最高可用）" else passwordGroupTitle(it) },
                    selectedIndex = levels.indexOf(autoLevel).coerceAtLeast(0),
                    title = "连接后自动校验",
                    summary = "使用已记住的密码；设备权限回落时会再次校验",
                    onSelectedIndexChange = { i ->
                        io.github.lswlc33.maibms.data.Bms.repository.setAutoUpgradeTarget(levels[i])
                    },
                )
            }
            settingsExpandable(
                key = "password-advanced",
                title = "高级信息",
                summary = "查看设备权限等级与密码分组的对应关系",
                expanded = showAdvancedInfo,
                onExpandedChange = { showAdvancedInfo = it },
            ) {
                settingsValue(
                    "current-permission", "设备权限等级",
                    value = when {
                        connected && online -> "${status.permissionLevel} 级"
                        connected -> "等待设备返回"
                        else -> "未连接 · 上次读取为 ${status.permissionLevel} 级"
                    },
                )
                settingsValue(
                    "saved-levels", "本地已记住的等级",
                    value = if (saved.isEmpty()) "无" else saved.keys.sorted().joinToString(" / ") + " 级",
                )
                settingsValue(
                    "auto-level", "自动校验目标",
                    value = if (autoLevel == 0) "自动选择最高可用等级" else "${passwordGroupTitle(autoLevel)} · $autoLevel 级",
                )
                passwords.forEach { pw ->
                    settingsValue("level-map-${pw.level}", passwordGroupTitle(pw.level), value = "对应设备 ${pw.level} 级权限")
                }
            }
        }
        InfoBanner(
            text = when {
                !connected -> "密码为明文存储，勿共用设备；仅管理本机记住的密码"
                saved.isEmpty() -> "尚未记住密码 · 点按密码组进行设置，保存时向设备校验；密码为明文存储，勿共用设备"
                else -> "已记住 ${saved.size} 组密码 · 连接时自动校验，权限回落会再次校验；密码为明文存储"
            },
            kind = if (connected && saved.isNotEmpty()) "info" else "warn",
            action = "了解", rememberKey = "password-plaintext",
        )
        // 位于页面内容作用域（不是 lazy item），继承本页的 COUI 弹层宿主与 backdrop。
        editing?.let { lv -> MockBms.savedAddress?.let { addr ->
            PasswordEditDialog(addr, lv, onDismiss = { editing = null })
        } }
    }
}

/**
 * 保存时对当前连接设备校验，其他设备离线写入档案；清除只影响本机记住的密码。
 * @param address 密码归属的历史设备地址
 */
@Composable
internal fun PasswordEditDialog(address: String, level: Int, onDismiss: () -> Unit) {
    val saved by MockBms.plainPasswords.collectAsState()
    val link by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
    val connected = link == io.github.lswlc33.maibms.transport.LinkState.Connected
    val sessionDevice = address == MockBms.savedAddress
    val existing = if (sessionDevice) saved[level] else AppStore.loadPassword(address, level)
    var input by remember(address, level) { mutableStateOf(existing ?: "") }
    var busy by remember(address, level) { mutableStateOf(false) }
    var confirmingClear by remember(address, level) { mutableStateOf(false) }
    var showAdvancedInfo by remember(address, level) { mutableStateOf(false) }
    var error by remember(address, level) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun clearRememberedPassword() {
        if (busy) return
        busy = true
        try {
            if (address == MockBms.savedAddress) io.github.lswlc33.maibms.data.Bms.repository.forgetPassword(level)
            else AppStore.removePassword(address, level)
            onDismiss()
        } catch (e: Exception) {
            error = "清除失败 · 请重试"
            confirmingClear = false
        } finally {
            busy = false
        }
    }

    fun savePassword() {
        if (busy) return
        val pw = input.trim()
        val bad = io.github.lswlc33.maibms.protocol.PasswordCodec.validate(level, pw)
        if (bad != null) { error = bad; return }
        // 在 launch 前置 busy，连续点击不能发出两次校验。
        busy = true
        error = null
        scope.launch {
            try {
                val repo = io.github.lswlc33.maibms.data.Bms.repository
                val stillSessionDevice = address == MockBms.savedAddress
                val stillConnected = repo.linkState.value == io.github.lswlc33.maibms.transport.LinkState.Connected
                if (stillConnected && stillSessionDevice) {
                    val lv = repo.auth(level, pw)
                    if (lv >= level && lv > 0) onDismiss()
                    else error = "校验未通过或设备未应答 · 未保存，请检查连接与密码后重试"
                } else {
                    if (stillSessionDevice) repo.savePassword(level, pw)
                    else AppStore.savePassword(address, level, pw)
                    onDismiss()
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                error = "设备校验超时 · 未保存，请检查连接后重试"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "校验或保存失败（连接/设备异常）· 请重试，不代表密码错误"
            } finally {
                busy = false
            }
        }
    }

    AppModalDialog(
        onDismiss = { if (!busy) onDismiss() },
        title = if (confirmingClear) "清除已记住的密码？" else passwordGroupTitle(level),
        summary = when {
            confirmingClear -> "只移除此设备档案中的${passwordGroupTitle(level)}，不会修改设备密码。自动校验将不再使用它。"
            connected && sessionDevice -> "保存时向当前设备校验，通过后记住密码。"
            else -> "离线保存到此设备的本地档案，连接后再校验。"
        },
        actions = {
            if (confirmingClear) {
                DialogButtonBar(
                    negative = DialogButtonBarAction("保留", enabled = !busy, onClick = { confirmingClear = false }),
                    positive = null,
                    neutral = DialogButtonBarAction("确认清除", enabled = !busy, onClick = ::clearRememberedPassword),
                )
            } else {
                DialogButtonBar(
                    negative = DialogButtonBarAction("取消", enabled = !busy, onClick = onDismiss),
                    positive = DialogButtonBarAction(
                        if (busy) "处理中…" else if (connected && sessionDevice) "保存并校验" else "保存",
                        enabled = input.isNotBlank() && !busy,
                        recommended = true,
                        onClick = ::savePassword,
                    ),
                    neutral = if (existing == null) null else DialogButtonBarAction(
                        "清除",
                        enabled = !busy,
                        onClick = { confirmingClear = true; error = null },
                    ),
                )
            }
        },
    ) {
        if (!confirmingClear) {
            CouiText(
                if (level == 9) "输入 12 段数字，以英文句点分隔，每段为 0–255。" else "输入设备提供的密码，最多 ${io.github.lswlc33.maibms.protocol.ParamTable.slotLen(level)} 个字符。",
                fontSize = COUITheme.textStyles.bodyS.fontSize,
                color = COUITheme.colorScheme.labelSecondary,
                modifier = Modifier.padding(top = 8.dp),
            )
            CouiTextField(
                value = input, onValueChange = { input = it; error = null },
                label = if (level == 9) "点分十进制密码" else "密码", singleLine = true,
                enabled = !busy, isError = error != null,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            BasicComponent(
                title = "高级信息",
                insideMargin = PaddingValues(
                    top = BasicComponentDefaults.InsideMargin.calculateTopPadding(),
                    bottom = BasicComponentDefaults.InsideMargin.calculateBottomPadding(),
                ),
                modifier = Modifier.semantics {
                    if (!busy) {
                        if (showAdvancedInfo) collapse { showAdvancedInfo = false; true }
                        else expand { showAdvancedInfo = true; true }
                    }
                },
                onClick = { showAdvancedInfo = !showAdvancedInfo },
                endActions = { ExpandableGroupArrow(expanded = showAdvancedInfo) },
                enabled = !busy,
            )
            ExpandableGroupContent(expanded = showAdvancedInfo) {
                CouiText(
                    "对应设备 $level 级权限 · 密码长度 ${io.github.lswlc33.maibms.protocol.ParamTable.slotLen(level)} 字节",
                    fontSize = COUITheme.textStyles.bodyS.fontSize,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }
        }
        error?.let {
            CouiText(it, fontSize = COUITheme.textStyles.bodyS.fontSize, color = COUITheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** 共享 COUI 材质面板；正文有界滚动，操作栏固定可达，既有档案弹窗调用保持兼容。 */
@Composable
internal fun BoundedSettingsDialog(
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    AppBottomSheet(
        show = true,
        onDismissRequest = onDismiss,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Column(Modifier.fillMaxWidth().heightIn(max = minOf(maxHeight, 560.dp))) {
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    content = content,
                )
                actions()
            }
        }
    }
}

/* ---------- S15 开发者 ---------- */

/**
 * 级别在日志行里的着色。
 * 原来四个级别各写死一个 hex（在深色底上调过的手感色），浅色主题下完全不跟主题走；
 * 现在全部取自 COUI 语义色：错误/警告/普通对应 error/orange/green，调试降到次要文字色。
 */
@Composable
private fun levelColor(level: io.github.lswlc33.maibms.data.BmsLog.Level): androidx.compose.ui.graphics.Color = when (level) {
    io.github.lswlc33.maibms.data.BmsLog.Level.ERROR -> COUITheme.colorScheme.error
    io.github.lswlc33.maibms.data.BmsLog.Level.WARN -> COUITheme.colorScheme.orange
    io.github.lswlc33.maibms.data.BmsLog.Level.INFO -> COUITheme.colorScheme.green
    io.github.lswlc33.maibms.data.BmsLog.Level.DEBUG -> COUITheme.colorScheme.labelSecondary
}

@Composable
fun DeveloperScreen(onBack: () -> Unit) {
    val logOn by io.github.lswlc33.maibms.data.BmsLog.frameLogOn.collectAsState()
    val entries by io.github.lswlc33.maibms.data.BmsLog.entries.collectAsState()
    val minLevel by io.github.lswlc33.maibms.data.BmsLog.minLevel.collectAsState()
    var actionNote by remember { mutableStateOf<String?>(null) }
    var confirmClearLog by remember { mutableStateOf(false) }
    LaunchedEffect(actionNote) {
        if (actionNote != null) { kotlinx.coroutines.delay(2000); actionNote = null }
    }
    ScreenScaffold(title = "开发者与诊断", onBack = onBack) {
        SettingsCouiSection("诊断说明") {
            settingsBasic(
                "diagnostic-intro", "连接与日志诊断",
                summary = "此页面用于排查连接问题，保留原始报文、寄存器和技术标识。更改选项前请确认用途；只读探测不会修改设备。",
            )
        }
        // 链路统计：轮询往返耗时/成功率/丢帧数。此前整个应用没有任何性能度量，
        // 「换档位/换通道之后是好了还是坏了」只能靠感觉——这一块就是那把尺子
        val pollStats by io.github.lswlc33.maibms.data.LinkStats.poll.collectAsState()
        val dropped by io.github.lswlc33.maibms.data.LinkStats.droppedFrames.collectAsState()
        // 之前这一块是旧组件 SectionCard + SectionHeader + 手写 SettingRow，与下面的 COUI 分区两种写法并存；
        // 统一成 SettingsCouiSection + CardListGroup 里的 BasicComponent 行，行高/内距/分隔线交给库
        SettingsCouiSection("链路统计", tail = "最近 60 次轮询") {
            val st = pollStats
            if (st == null || st.samples == 0) {
                settingsBasic("linkstats-empty", "暂无轮询样本", summary = "连接设备后开始统计")
            } else {
                settingsBasic("roundtrip", "往返耗时", summary = "平均 ${st.avgMs} ms · 最大 ${st.maxMs} ms")
                settingsBasic("okrate", "应答成功率", summary = "${st.okPercent}%（${st.ok}/${st.samples} 次）")
                settingsBasic("totalpolls", "累计轮询", summary = "${st.totalPolls} 次")
            }
            // 丢帧是"采集线程卡住"的唯一直接证据：非 0 就该查（此前这个返回值被直接扔掉）
            settingsBasic(
                "dropped", "丢弃的通知帧",
                summary = if (dropped == 0) "0" else "$dropped（缓冲写满）",
            )
            settingsBasic(
                "linkstats-note", "如何读这些数据",
                summary = "耗时只统计已收到应答的轮询。设备忙或信号波动可能导致超时；成功率持续低于一半时，可尝试增大轮询间隔或切换通道。" +
                    "丢弃帧非 0 表示采集未及时处理，帧级日志也可能增加负担。",
            )
        }
        // 轮询频率三档：300 数据最跟手（弱信号下可能丢帧）/ 600 默认 / 900 更稳更省电
        var poll by remember { mutableStateOf(AppStore.pollIntervalMs) }
        SettingsCouiSection("轮询频率", tail = "默认 600 ms") {
            // 三档铺成三行 radio 太占屏，改成一档一步的滑杆；档位说明并进 summary
            item(key = "poll-interval") {
                val idx = POLL_INTERVAL_PRESETS_MS.indices.minByOrNull { abs(POLL_INTERVAL_PRESETS_MS[it] - poll) } ?: 1
                SliderPreference(
                    value = idx.toFloat(),
                    onValueChange = { v ->
                        val ms = POLL_INTERVAL_PRESETS_MS[v.roundToInt().coerceIn(0, POLL_INTERVAL_PRESETS_MS.lastIndex)]
                        if (ms != poll) { poll = ms; AppStore.pollIntervalMs = ms }
                    },
                    title = "轮询间隔",
                    summary = "300 ms 更新更及时，弱信号下可能丢帧；900 ms 更稳定、更省电",
                    valueText = "${POLL_INTERVAL_PRESETS_MS[idx]} ms",
                    valueRange = 0f..POLL_INTERVAL_PRESETS_MS.lastIndex.toFloat(),
                    steps = POLL_INTERVAL_PRESETS_MS.size - 2,
                )
            }
        }
        SettingsCouiSection("日志选项") {
            item(key = "frame-log") {
                SwitchPreference(
                    title = "记录收发报文",
                    summary = "保存 TX/RX 原始帧用于诊断，可能增加处理开销",
                    checked = logOn,
                    onCheckedChange = {
                        io.github.lswlc33.maibms.data.BmsLog.frameLogOn.value = it
                        AppStore.logFrameOn = it
                    },
                )
            }
            // 原来是自绘「⌃/⌄」箭头 + 行内展开 4 条 radio；改成库里的下拉，行尾自动显示当前值
            val displayLevels = listOf(
                "全部（含调试）" to io.github.lswlc33.maibms.data.BmsLog.Level.DEBUG,
                "信息及以上" to io.github.lswlc33.maibms.data.BmsLog.Level.INFO,
                "警告及以上" to io.github.lswlc33.maibms.data.BmsLog.Level.WARN,
                "仅错误" to io.github.lswlc33.maibms.data.BmsLog.Level.ERROR,
            )
            item(key = "display-level") {
                OverlayDropdownPreference(
                    items = displayLevels.map { it.first },
                    selectedIndex = displayLevels.indexOfFirst { it.second == minLevel }.coerceAtLeast(0),
                    title = "日志显示级别",
                    onSelectedIndexChange = { i ->
                        val lv = displayLevels[i].second
                        io.github.lswlc33.maibms.data.BmsLog.minLevel.value = lv
                        AppStore.logMinLevel = lv.name.first().toString()
                    },
                )
            }
        }
        // 电量计调试：陆行寄存器探测（只读）——连上 EM2APP 后点一下，结果进日志，导出即可分析
        val debugFamily by io.github.lswlc33.maibms.data.Bms.repository.currentFamily.collectAsState()
        if (debugFamily.isMeter) {
            var probing by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            SettingsCouiSection("电量计调试", tail = "只读") {
                settingsBasic(
                    key = "meter-register-probe",
                    title = "探测陆行寄存器",
                    summary = if (probing) "正在只读扫描…" else "只读扫描约 22 秒，结果写入日志",
                    enabled = !probing,
                    onClick = {
                        if (!probing) {
                            probing = true
                            actionNote = "开始探测（只读），完成后导出日志"
                            scope.launch {
                                io.github.lswlc33.maibms.data.Bms.repository.probeMeterRegisters()
                                probing = false
                                actionNote = "探测完成，请导出日志"
                            }
                        }
                    },
                )
                item(key = "meter-probe-details") {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        CouiText("连上陆行电量计（EM2APP）后使用：依次扫描从机号与寄存器地址，结果写入日志（tag=PROBE），不会写设备。",
                            fontSize = COUITheme.textStyles.bodyS.fontSize, color = COUITheme.colorScheme.labelSecondary,
                            modifier = Modifier.padding(top = 6.dp))
                        // 蓝宝匹配码：官方默认 06 06 06 06 06 06；改过的话必须填对，否则读不到数据
                        var secret by remember { mutableStateOf(io.github.lswlc33.maibms.data.Bms.repository.meterSecretFor()) }
                        var secretSaved by remember { mutableStateOf(false) }
                        CouiTextField(
                            value = secret,
                            onValueChange = { secret = it; secretSaved = false },
                            label = "蓝宝匹配码",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                        CouiText(
                            "支持 6 位数字或 12 位十六进制数；仅保存到当前设备档案，下次连接生效。",
                            fontSize = COUITheme.textStyles.bodyS.fontSize,
                            color = COUITheme.colorScheme.labelSecondary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                            CouiButton(
                                colors = CouiButtonDefaults.buttonColorsPrimary(),
                                onClick = {
                                    val addr = MockBms.savedAddress
                                    if (addr != null && secret.isNotBlank()) {
                                        io.github.lswlc33.maibms.data.Bms.repository.setMeterSecret(addr, secret.trim())
                                        secretSaved = true
                                        actionNote = "已保存匹配码（下次连接生效）"
                                    }
                                },
                            ) { CouiText(if (secretSaved) "已保存" else "保存匹配码") }
                        }
                    }
                }
            }
        }
        val copy = rememberClipboardWriter()
        var copied by remember { mutableStateOf(false) }
        LaunchedEffect(copied) {
            if (copied) { kotlinx.coroutines.delay(1600); copied = false }
        }
        val export = rememberLogExporter()
        SettingsCouiSection("日志操作") {
            settingsBasic(
                key = "clear-log",
                title = "清空日志",
                summary = "删除本机保存的全部日志",
                onClick = { confirmClearLog = true },
            )
            settingsBasic(
                key = "copy-log",
                title = "复制日志",
                summary = when {
                    copied -> "已复制"
                    entries.isEmpty() -> "暂无记录"
                    else -> "${entries.size} 条"
                },
                enabled = entries.isNotEmpty(),
                onClick = {
                    if (entries.isNotEmpty()) {
                        copied = copy(io.github.lswlc33.maibms.data.BmsLog.exportText())
                    }
                },
            )
            settingsBasic(
                key = "export-log",
                title = "导出日志文件",
                summary = "导出完整文本记录",
                onClick = {
                    val path = export(io.github.lswlc33.maibms.data.BmsLog.exportText())
                    actionNote = if (path != null) "已导出：$path" else "导出失败"
                    io.github.lswlc33.maibms.data.BmsLog.i("UI", "导出日志文件 → " + (path ?: "失败"))
                },
            )
            actionNote?.let { message ->
                item(key = "log-action-note") {
                    CouiText(message, fontSize = COUITheme.textStyles.bodyS.fontSize, fontFamily = FontFamily.Monospace,
                        color = COUITheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }
        SettingsCouiSection("诊断日志") {
            item(key = "diagnostic-log") {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    val shown = entries.filter { it.level.ordinal >= minLevel.ordinal }
                    if (shown.isEmpty()) {
                        CouiText(
                            if (entries.isEmpty()) "暂无记录，连接设备后显示收发帧与操作记录。" else "当前显示级别没有记录，可切换日志显示级别查看。",
                            fontSize = COUITheme.textStyles.bodyS.fontSize,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                    shown.forEach { e ->
                        // 日志跨会话保留，继续显示墙钟时间和完整诊断原文。
                        val clock = io.github.lswlc33.maibms.data.formatTimeOfDay(e.atMs)
                        CouiText(
                            "$clock " + e.render(),
                            fontSize = COUITheme.textStyles.caption.fontSize, fontFamily = FontFamily.Monospace,
                            color = levelColor(e.level),
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }
        if (confirmClearLog) {
            AppModalDialog(
                onDismiss = { confirmClearLog = false },
                title = "清空全部日志？",
                summary = "将删除本机保存的日志文件和当前记录，无法撤销。需要保留时，请先复制或导出；不会修改设备。",
                actions = {
                    DialogButtonBar(
                        negative = DialogButtonBarAction("取消", onClick = { confirmClearLog = false }),
                        positive = null,
                        neutral = DialogButtonBarAction("清空日志", onClick = {
                            io.github.lswlc33.maibms.data.BmsLog.clear()
                            confirmClearLog = false
                            actionNote = "日志已清空"
                        }),
                    )
                },
            )
        }
    }
}
