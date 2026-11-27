package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import io.github.lswlc33.maibms.data.AppStore
import io.github.lswlc33.maibms.data.MockBms
import io.github.lswlc33.maibms.data.hasReading
import io.github.lswlc33.maibms.data.POLL_INTERVAL_PRESETS_MS
import io.github.lswlc33.maibms.data.UI_SCALE_PRESETS
import kotlinx.coroutines.launch
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListGroupScope
import io.github.suqi8.coui.kmp.preference.ArrowPreference

@Composable
private fun SettingsCouiSection(
    title: String? = null,
    tail: String? = null,
    content: CardListGroupScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 7.dp)) {
        if (title != null) SectionHeader(title, tail)
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            CardListGroup(content = content)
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
    ScreenScaffold(title = "设置", bottomPadding = bottomPadding) {
        // 边距与配置页一致：卡片内距 CardPadding、行距默认、卡片间隔 7dp
        SectionCard {
            SectionHeader("外观")
            listOf<Pair<String, Boolean?>>("跟随系统" to null, "浅色" to false, "深色" to true).forEach { (label, themeValue) ->
                SettingRow(
                    title = label,
                    trailing = { RadioDot(selected = darkOverride == themeValue) },
                    onClick = { onDarkOverrideChange(themeValue) },
                )
            }
            // 深色底曾恒为纯黑（AMOLED 开关已去掉），2026-11-04 按反馈改为深灰（见 Theme.kt）
            // 界面大小：整体缩放（dp 与 sp 同乘，文字/间距/图标/卡高一起变），不是只改字号——
            // 实现是覆盖 LocalDensity（ui/UiScale.kt），选完立刻全界面生效
            val uiScale = uiScaleState.value
            SettingRow(
                title = "界面大小",
                inlineValue = UI_SCALE_PRESETS.firstOrNull { it.first == uiScale }?.second,
            )
            Row(
                // 分段按钮 28dp 高（不是 38dp 行高）：它是排在一起的控件组，行高由上下两张文字行照顾，
                // 按钮自己再撑到 38dp 会让这一块比「跟随系统/UI 预览」两条都厚一圈
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                UI_SCALE_PRESETS.forEach { (scale, label) ->
                    val selected = uiScale == scale
                    Box(
                        Modifier.weight(1f).heightIn(min = 28.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = .18f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable { setUiScale(scale) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                            color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text("整体缩放：文字、间距、图标、卡片高度一起变（不是只改字号）",
                fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
            // UI 预览：内置一张 72114 锂电池的静态快照（特殊快照，不入库），没接板子也能看真实排版
            val previewing by io.github.lswlc33.maibms.data.Bms.repository.previewActive.collectAsState()
            SettingRow(
                title = "UI 预览",
                inlineValue = when {
                    previewing -> "预览中"
                    connected -> "已连接 · 先断开"
                    else -> "72V·114Ah 预设快照"
                },
                trailing = { Chevron() },
                onClick = if (connected) null else {
                    {
                        scope.launch {
                            io.github.lswlc33.maibms.data.Bms.repository.enterPreview(
                                io.github.lswlc33.maibms.data.UiPreview.snapshot()
                            )
                            onPreviewUi()
                        }
                    }
                },
            )
        }
        SectionCard {
            SectionHeader("连接", tail = "BLE")
            SettingRow(title = "数据源", inlineValue = if (realBle) "真机 BLE" else "未就绪")
            SettingRow(
                title = "链路状态",
                inlineValue = when {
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
                SettingRow(
                    title = "通信通道",
                    inlineValue = when {
                        !io.github.lswlc33.maibms.data.Bms.repository.supportsChannelSwitch -> "需真机 BLE"
                        chActive != null -> "${chActive.label}（${chActive.id}）"
                        else -> "连接后自动探测"
                    },
                    trailing = { Chevron() },
                    onClick = { onOpen(Route.Channels) },
                )
            }
            // 历史设备入口：列表/备注/密码/删除/自动重连目标都在二级页管理
            SettingRow(
                title = "历史设备",
                inlineValue = DeviceEntrySummary(),
                trailing = { Chevron() },
                onClick = { onOpen(Route.Devices) },
            )
            SettingRow(title = "重新扫描连接", trailing = { Chevron() }, onClick = onOpenScan)
            if (connected) {
                SettingRow(title = "断开连接", danger = true, trailing = { Chevron() }, onClick = {
                    scope.launch { io.github.lswlc33.maibms.data.Bms.repository.disconnect() }
                })
            }
            hint?.let { InfoBanner(it, kind = "warn") }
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
            SectionCard {
                SectionHeader("后台与通知", tail = "Android")
                SwitchSettingRow(title = "后台监控", checked = bgMonitor, onChange = ::setBgMonitor)
                SettingRow(
                    title = "监控状态",
                    inlineValue = when {
                        monitoring.error != null -> "启动失败"
                        !monitoring.notificationAllowed -> "通知权限未授予"
                        monitoring.running -> "运行中 · 常驻通知"
                        bgMonitor && !connected -> "等待连接"
                        bgMonitor -> "已开启 · 后台生效"
                        else -> "已关闭"
                    },
                )
                monitoring.error?.let { InfoBanner("后台监控失败：$it", kind = "warn") }
                if (!monitoring.notificationAllowed) {
                    InfoBanner("通知权限未授予 · 请到系统设置允许通知；开关偏好不代表监控服务已运行", kind = "warn")
                }
                if (bgMonitor && caps.antDetails) {
                    SwitchSettingRow(title = "告警通知", checked = alarmNotify, onChange = {
                        alarmNotify = it
                        AppStore.alarmNotify = it
                    })
                }
                Text(
                    (if (!caps.antDetails)
                        "退到后台继续读取仪表数据；关闭时暂停轮询省电，回到前台恢复。实时数据中断时可提醒，设备保护状态请查看仪表盘。"
                    else if (bgMonitor)
                        "开启偏好后，有连接且通知权限允许时才会保持后台轮询并显示常驻通知；实际状态见上方。保护/告警新触发及设备失联时发通知，前台不重复提醒。"
                    else
                        "关闭时退到后台暂停轮询省电，回前台立即恢复（连接保留）。打开后会常驻一条通知，保护/告警触发时能收到提醒。") +
                        "支持时使用安卓原生实时活动，否则显示普通通知；展开可查看电压、电流、功率与全部有效温度。",
                    fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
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
                    summary = if (saved.isEmpty()) "未设置" else "已记住 " + saved.keys.sorted().joinToString("/") + " 级",
                    onClick = { onOpen(Route.Password) },
                )
            }
            settingsArrow(key = "developer", title = "开发者", onClick = { onOpen(Route.Developer) })
        }
        // 设备日志（0x13/0x15 历史事件与保护计数）只有真实连接的蚂蚁保护板才有；
        // 电量计无此数据，未连接/演示模式读了也是空——入口随之隐藏
        val boardConnected = connected && family == io.github.lswlc33.maibms.transport.DeviceFamily.Ant
        if (boardConnected) {
            SectionCard {
                SettingRow(
                    title = "设备日志",
                    inlineValue = "历史事件 / 保护次数",
                    trailing = { Chevron() },
                    onClick = { onOpen(Route.EventLogs) },
                )
            }
        }
        SectionCard {
            SectionHeader("关于", tail = family.label)
            if (family.isReadOnlyBoard) SettingRow(title = "接入模式", inlineValue = "只读")
            if (reading) InfoBanner("身份区读取中…", kind = "info")
            else if (!connected && id.isEmpty()) InfoBanner("未连接设备 · 连接后自动读取身份区", kind = "warn")
            else if (!connected) InfoBanner("未连接 · 以下为「${MockBms.deviceLabel}」上次成功连接的缓存", kind = "info")
            else if (id.isEmpty() && !status.hasData) InfoBanner("设备身份信息尚未返回", kind = "info")
            if (caps.runtime && status.hasReading("runtime")) SettingRow(title = "运行时间", inlineValue = status.runtime)
            id["swVersion"]?.takeIf { it.isNotBlank() }?.let { SettingRow(title = "软件版本", inlineValue = it) }
            id["hwVersion"]?.takeIf { it.isNotBlank() }?.let { SettingRow(title = "硬件版本", inlineValue = it) }
            val batteryType = id["batteryType"] ?: status.batteryType.takeUnless { it == "--" }
            batteryType?.takeIf { it.isNotBlank() }?.let { SettingRow(title = "电池类型", inlineValue = it) }
            if (caps.antDetails && !readOnlyBoard) {
                id["boot"]?.takeIf { it.isNotBlank() }?.let { SettingRow(title = "Boot 版本", inlineValue = it) }
                if (connected || !readOnlyBoard) SettingRow(title = "设备地址", inlineValue = "A1")
                id["packId"]?.takeIf { it.isNotBlank() }?.let { SettingRow(title = "电池组 ID", inlineValue = it) }
                id["codeKey"]?.takeIf { it.isNotBlank() }?.let { SettingRow(title = "Code Key", inlineValue = it) }
            }
            listOf("serialNo" to "序列号", "cellCount" to "电芯串数", "model" to "设备型号",
                "productName" to "产品型号", "packSerial" to "电池组序列号", "productionDate" to "生产日期")
                .forEach { (key, label) -> id[key]?.takeIf { it.isNotBlank() }?.let { SettingRow(title = label, inlineValue = it) } }
            bleName?.trim()?.takeIf { it.isNotBlank() }?.let { SettingRow(title = "蓝牙名称", inlineValue = it) }
            if (caps.antDetails && !readOnlyBoard) SettingRow(title = "蓝牙地址", inlineValue = MockBms.savedAddress ?: "--")
        }
        AboutAppCard()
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

    SectionCard {
        SectionHeader("关于本软件", tail = "MIT · 开源")
        SettingRow(
            title = "项目仓库",
            inlineValue = "GitHub · lswlc33/maibms",
            trailing = { Chevron() },
            onClick = { runCatching { uriHandler.openUri(io.github.lswlc33.maibms.data.UpdateChecker.REPO_URL) } },
        )
        SettingRow(title = "当前版本", inlineValue = io.github.lswlc33.maibms.data.AppVersion.name)
        // 更新渠道：稳定版=正式 Release；预览版=含 Prerelease 的最近一次发布。
        // 分段按钮而不是下拉菜单：这页外层是纵向滚动容器，DropdownMenu 在部分平台
        //（iOS 上必现）弹不出或点行无响应——同页的轮询频率/界面大小用同款按钮没有此问题
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            io.github.lswlc33.maibms.data.UpdateChecker.UpdateChannel.entries.forEach { ch ->
                val selected = ch == channel
                Column(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = .18f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable {
                            if (ch != channel) {
                                channel = ch
                                AppStore.updateChannel = ch.key
                                result = null
                                runCheck(ch)   // 切渠道自动重查一次，省得用户再点
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                ) {
                    Text(ch.label, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                        color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface)
                    Text(
                        when (ch) {
                            io.github.lswlc33.maibms.data.UpdateChecker.UpdateChannel.STABLE -> "正式 Release"
                            io.github.lswlc33.maibms.data.UpdateChecker.UpdateChannel.PREVIEW -> "抢先体验"
                        },
                        fontSize = 8.5.sp,
                        color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        SettingRow(
            title = "检查更新",
            inlineValue = when (val r = result) {
                null -> null
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.UpToDate -> "已是最新"
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.Update ->
                    if (r.info.prerelease) "发现预览版 v${r.latest}" else "发现新版 v${r.latest}"
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.Ahead -> "预览版领先正式版"
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.PrereleaseSuperseded ->
                    "测试版已有正式版 v${r.official}"
                is io.github.lswlc33.maibms.data.UpdateChecker.Result.Failed -> "检查失败"
            },
            trailing = {
                if (checking) Text("检查中…", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Chevron()
            },
            onClick = if (checking) null else { { runCheck(channel) } },
        )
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
        InfoBanner(
            "应用只与设备通信；检查更新时仅访问 GitHub/镜像的公开接口",
            kind = "info", action = "了解", rememberKey = "about-privacy",
        )
    }
}

/* ---------- S13 权限与密码（设备密码库） ---------- */

@Composable
fun PasswordScreen(onBack: () -> Unit) {
    val passwords by MockBms.passwords.collectAsState()
    val autoLevel by MockBms.autoUpgradeLevel.collectAsState()
    val status by MockBms.status.collectAsState()
    val saved by MockBms.plainPasswords.collectAsState()
    val link by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
    val connected = link == io.github.lswlc33.maibms.transport.LinkState.Connected
    var editing by remember { mutableStateOf<Int?>(null) }
    var levelMenu by remember { mutableStateOf(false) }
    // 未连接时实时数据里没有设备名，用记住的那台；否则会显示成「设备：--」
    val label = MockBms.deviceLabel
    val online = status.hasData
    // 多级密码（0x23/0x25）是蚂蚁保护板专有：电量计没有这套机制，
    // 页面只剩一句说明（入口在设置页已隐藏，这里兜底防深链直进）
    val isMeter = !MockBms.caps.collectAsState().value.permission
    ScreenScaffold(
        title = "权限与密码",
        subtitle = if (online) "设备：$label · 当前权限 ${status.permissionLevel} 级"
                   else "设备：$label · 未连接（权限 ${status.permissionLevel} 级）",
        onBack = onBack,
    ) {
        if (isMeter) {
            SectionCard {
                Text(
                    "多级密码校验仅适用于蚂蚁保护板；当前设备的连接选项见只读参数页。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@ScreenScaffold
        }
        SectionCard {
            SectionHeader("该设备的密码库", tail = "点行设置/修改")
            passwords.forEach { pw ->
                SettingRow(
                    title = if (pw.level == 9) "9 级厂家" else "${pw.level} 级",
                    inlineValue = pw.masked ?: "未设置",
                    trailing = {
                        if (pw.isCurrent) Text("当前", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                        else Chevron()
                    },
                    onClick = { editing = pw.level },
                )
            }
        }
        SectionCard {
            SectionHeader("连接行为", tail = "0x23")
            // 不用 DropdownMenu：本页在纵向滚动容器里，DropdownMenu（Popup）在 iOS 上
            // 弹不出或点项无效。改成行内展开——点行展开等级列表，再点某级即设定并收起
            SettingRow(
                title = "连接后自动升级到",
                inlineValue = if (autoLevel > 0) "$autoLevel 级" else "自动（最高可用）",
                trailing = { Text(if (levelMenu) "⌃" else "⌄", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                onClick = { levelMenu = !levelMenu },
            )
            if (levelMenu) {
                listOf(0, 1, 2, 3, 4, 5, 9).forEach { lv ->
                    val has = saved.containsKey(lv)
                    val isSel = (lv == 0 && autoLevel == 0) || (lv > 0 && autoLevel == lv)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                io.github.lswlc33.maibms.data.Bms.repository.setAutoUpgradeTarget(lv)
                                levelMenu = false
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        RadioDot(isSel)
                        Text(
                            if (lv == 0) "自动（最高可用）" else if (lv == 9) "9 级厂家" else "$lv 级",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 9.dp).weight(1f),
                        )
                        Text(
                            when {
                                lv == 0 -> ""
                                has -> "已记住"
                                else -> "未设置"
                            },
                            fontSize = 10.sp,
                            color = if (lv != 0 && has) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (!connected) {
            InfoBanner("未连接设备 · 密码可先存本地，连上后自动校验", kind = "warn")
        } else if (saved.isEmpty()) {
            InfoBanner("尚未记住任何密码 · 点上方等级设置，保存时直接向设备校验", kind = "warn")
        } else {
            val savedLabel = saved.keys.sorted().joinToString("/") + " 级"
            InfoBanner("已记住 $savedLabel 密码 · 连接时自动升级，权限回落会自动重升", kind = "info")
        }
        InfoBanner(
            "密码为明文存储，勿共用设备",
            kind = "err", action = "了解", rememberKey = "password-plaintext",
        )
    }
    editing?.let { lv -> MockBms.savedAddress?.let { addr ->
        PasswordEditDialog(addr, lv, onDismiss = { editing = null })
    } }
}

/**
 * 某一级的密码设置弹窗：保存（连上时顺带校验，成功即升权）/ 清除。
 * @param address 密码归属的历史设备地址；当前连接/记忆设备走会话校验路径，其余设备离线写入档案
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
    var error by remember(address, level) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val slot = io.github.lswlc33.maibms.protocol.ParamTable.slotAddr(level)

    BoundedSettingsDialog(onDismiss = { if (!busy) onDismiss() }) {
        Text(
            if (level == 9) "9 级厂家密码（12 段点分十进制，如 0.0.0.…）"
            else "$level 级密码（槽 ${io.github.lswlc33.maibms.protocol.ParamTable.slotLen(level)} 字节）",
            fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            "该设备的密码库 · 寄存器 $slot" +
                if (connected && sessionDevice) " · 保存时向设备校验" else " · 离线写入设备档案",
            fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        OutlinedTextField(
            value = input, onValueChange = { input = it; error = null },
            label = { Text(if (level == 9) "点分十进制密码" else "密码") }, singleLine = true,
            enabled = !busy && !confirmingClear, isError = error != null,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
        error?.let {
            Text(it, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 5.dp))
        }
        if (confirmingClear) {
            Text("清除本机记住的 $level 级密码？不会修改设备密码，自动升权将不再使用它。",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(enabled = !busy, onClick = { confirmingClear = false }) { Text("保留") }
                TextButton(enabled = !busy, onClick = {
                    if (busy) return@TextButton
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
                }) { Text("确认清除", color = MaterialTheme.colorScheme.error) }
            }
        } else {
            // 按钮分行，窄屏/大字号也不把保存挤到窗口外。
            if (existing != null) {
                TextButton(enabled = !busy, onClick = { confirmingClear = true; error = null }) {
                    Text("清除已记住的密码", color = MaterialTheme.colorScheme.error)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
                Spacer(Modifier.width(4.dp))
                Button(
                    enabled = input.isNotBlank() && !busy,
                    onClick = {
                        if (busy) return@Button
                        val pw = input.trim()
                        val bad = io.github.lswlc33.maibms.protocol.PasswordCodec.validate(level, pw)
                        if (bad != null) { error = bad; return@Button }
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
                    },
                ) { Text(if (busy) "处理中…" else if (connected && sessionDevice) "保存并校验" else "保存") }
            }
        }
    }
}

/** 这些设置/档案弹窗共享有限视口；IME 出现后内容和末尾按钮都可滚动到达。 */
@Composable
internal fun BoundedSettingsDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth()
                    .heightIn(max = minOf(maxHeight, 560.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .verticalScroll(rememberScrollState()).padding(18.dp),
                content = content,
            )
        }
    }
}

/* ---------- S15 开发者 ---------- */

/** 级别在日志行里的着色（深底终端风） */
private fun levelColor(level: io.github.lswlc33.maibms.data.BmsLog.Level): androidx.compose.ui.graphics.Color = when (level) {
    io.github.lswlc33.maibms.data.BmsLog.Level.ERROR -> androidx.compose.ui.graphics.Color(0xFFFF7B72)
    io.github.lswlc33.maibms.data.BmsLog.Level.WARN -> androidx.compose.ui.graphics.Color(0xFFE3B341)
    io.github.lswlc33.maibms.data.BmsLog.Level.INFO -> androidx.compose.ui.graphics.Color(0xFF9BE8C4)
    io.github.lswlc33.maibms.data.BmsLog.Level.DEBUG -> androidx.compose.ui.graphics.Color(0xFF6E8A7C)
}

@Composable
fun DeveloperScreen(onBack: () -> Unit) {
    val logOn by io.github.lswlc33.maibms.data.BmsLog.frameLogOn.collectAsState()
    val entries by io.github.lswlc33.maibms.data.BmsLog.entries.collectAsState()
    val minLevel by io.github.lswlc33.maibms.data.BmsLog.minLevel.collectAsState()
    var levelMenu by remember { mutableStateOf(false) }
    var actionNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(actionNote) {
        if (actionNote != null) { kotlinx.coroutines.delay(2000); actionNote = null }
    }
    ScreenScaffold(title = "开发者", onBack = onBack) {
        // 链路统计：轮询往返耗时/成功率/丢帧数。此前整个应用没有任何性能度量，
        // 「换档位/换通道之后是好了还是坏了」只能靠感觉——这一块就是那把尺子
        val pollStats by io.github.lswlc33.maibms.data.LinkStats.poll.collectAsState()
        val dropped by io.github.lswlc33.maibms.data.LinkStats.droppedFrames.collectAsState()
        SectionCard {
            SectionHeader("链路统计", tail = "最近 60 拍")
            val st = pollStats
            if (st == null || st.samples == 0) {
                Text("还没有轮询样本（连上设备后开始统计）",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                SettingRow(
                    title = "往返耗时",
                    inlineValue = "平均 ${st.avgMs}ms · 最大 ${st.maxMs}ms",
                )
                SettingRow(
                    title = "应答成功率",
                    inlineValue = "${st.okPercent}%（${st.ok}/${st.samples} 拍）",
                )
                SettingRow(title = "累计轮询", inlineValue = "${st.totalPolls} 拍")
            }
            // 丢帧是"采集线程卡住"的唯一直接证据：非 0 就该查（此前这个返回值被直接扔掉）
            SettingRow(
                title = "丢弃的通知帧",
                inlineValue = if (dropped == 0) "0" else "$dropped（缓冲写满）",
            )
            Text(
                "往返耗时只统计收到应答的拍；每拍超时是常态（设备忙/信号抖动），持续低于一半才说明该降档或换通道。" +
                    "丢弃的通知帧非 0 说明采集跟不上（开发者页日志本身也可能拖慢它）。",
                fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        // 轮询频率三档：300 数据最跟手（弱信号下可能丢帧）/ 600 默认 / 900 更稳更省电
        SectionCard {
            SectionHeader("轮询频率", tail = "默认 600ms")
            var poll by remember { mutableStateOf(AppStore.pollIntervalMs) }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                POLL_INTERVAL_PRESETS_MS.forEach { ms ->
                    val selected = poll == ms
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = .18f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable { poll = ms; AppStore.pollIntervalMs = ms }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${ms}ms", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text("300ms 数据更跟手（弱信号下可能丢帧）；900ms 更稳更省电",
                fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp))
        }
        SectionCard {
            SwitchSettingRow(
                title = "帧级日志（TX/RX 报文）",
                checked = logOn,
                onChange = {
                    io.github.lswlc33.maibms.data.BmsLog.frameLogOn.value = it
                    AppStore.logFrameOn = it
                },
            )
            SettingRow(
                title = "显示级别",
                inlineValue = when (minLevel) {
                    io.github.lswlc33.maibms.data.BmsLog.Level.DEBUG -> "全部（含帧）"
                    io.github.lswlc33.maibms.data.BmsLog.Level.INFO -> "普通+"
                    io.github.lswlc33.maibms.data.BmsLog.Level.WARN -> "仅警告+"
                    io.github.lswlc33.maibms.data.BmsLog.Level.ERROR -> "仅错误"
                },
                trailing = { Text(if (levelMenu) "⌃" else "⌄", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                onClick = { levelMenu = !levelMenu },
            )
            // 行内展开（原先 DropdownMenu）：开发者页在滚动容器里，Popup 在 iOS 上弹不出
            if (levelMenu) {
                listOf(
                    "全部（含帧）" to io.github.lswlc33.maibms.data.BmsLog.Level.DEBUG,
                    "普通+" to io.github.lswlc33.maibms.data.BmsLog.Level.INFO,
                    "仅警告+" to io.github.lswlc33.maibms.data.BmsLog.Level.WARN,
                    "仅错误" to io.github.lswlc33.maibms.data.BmsLog.Level.ERROR,
                ).forEach { (label, lv) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                io.github.lswlc33.maibms.data.BmsLog.minLevel.value = lv
                                AppStore.logMinLevel = lv.name.first().toString()
                                levelMenu = false
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        RadioDot(minLevel == lv)
                        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 9.dp))
                    }
                }
            }
        }
        // 操作行放在日志框「上面」：日志满时日志框近六屏高，放下面够不着
        // 电量计调试：陆行寄存器探测（只读）——连上 EM2APP 后点一下，结果进日志，导出即可分析
        val debugFamily by io.github.lswlc33.maibms.data.Bms.repository.currentFamily.collectAsState()
        if (debugFamily.isMeter) SectionCard {
            SectionHeader("电量计调试", tail = "只读")
            var probing by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            SettingRow(
                title = "陆行寄存器探测",
                inlineValue = if (probing) "探测中…" else "约 22 秒",
                trailing = { Chevron() },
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
            Text("连上陆行电量计（EM2APP）后使用：依次扫描从机号与寄存器地址，结果写入日志（tag=PROBE），不会写设备。",
                fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp))
            // 蓝宝匹配码：官方默认 06 06 06 06 06 06；改过的话必须填对，否则读不到数据
            var secret by remember { mutableStateOf(io.github.lswlc33.maibms.data.Bms.repository.meterSecretFor()) }
            var secretSaved by remember { mutableStateOf(false) }
            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it; secretSaved = false },
                label = { Text("蓝宝匹配码（6 位数字 / 12 位十六进制）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                Button(onClick = {
                    val addr = MockBms.savedAddress
                    if (addr != null && secret.isNotBlank()) {
                        io.github.lswlc33.maibms.data.Bms.repository.setMeterSecret(addr, secret.trim())
                        secretSaved = true
                        actionNote = "已保存匹配码（下次连接生效）"
                    }
                }) { Text(if (secretSaved) "已保存" else "保存匹配码") }
            }
        }
        SectionCard {
            SettingRow(
                title = "清空日志",
                trailing = { Chevron() },
                onClick = {
                    io.github.lswlc33.maibms.data.BmsLog.clear()
                    actionNote = "日志已清空"
                },
            )
            val copy = rememberClipboardWriter()
            var copied by remember { mutableStateOf(false) }
            LaunchedEffect(copied) {
                if (copied) { kotlinx.coroutines.delay(1600); copied = false }
            }
            SettingRow(
                title = "复制日志",
                inlineValue = if (entries.isEmpty()) "暂无记录" else "${entries.size} 条",
                trailing = {
                    if (copied) Text("已复制", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary)
                    else Chevron()
                },
                onClick = {
                    if (entries.isNotEmpty()) {
                        copied = copy(io.github.lswlc33.maibms.data.BmsLog.exportText())
                    }
                },
            )
            val export = rememberLogExporter()
            SettingRow(
                title = "导出日志文件",
                inlineValue = "txt",
                trailing = { Chevron() },
                onClick = {
                    val path = export(io.github.lswlc33.maibms.data.BmsLog.exportText())
                    actionNote = if (path != null) "已导出：$path" else "导出失败"
                    io.github.lswlc33.maibms.data.BmsLog.i("UI", "导出日志文件 → " + (path ?: "失败"))
                },
            )
            actionNote?.let {
                Text(it, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp))
            }
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(androidx.compose.ui.graphics.Color(0xFF0C100F)).padding(11.dp)
        ) {
            val shown = entries.filter { it.level.ordinal >= minLevel.ordinal }
            if (shown.isEmpty()) {
                Text(
                    "（暂无记录：连接设备后此处显示收发帧与操作记录）",
                    fontSize = 9.5.sp, fontFamily = FontFamily.Monospace,
                    color = androidx.compose.ui.graphics.Color(0xFF6E8A7C),
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
            shown.forEach { e ->
                // 墙钟时间：日志跨会话保留（按天文件、最多 3 天），相对毫秒已无法对齐两次启动
                val clock = io.github.lswlc33.maibms.data.formatTimeOfDay(e.atMs)
                Text(
                    "$clock " + e.render(),
                    fontSize = 9.5.sp, fontFamily = FontFamily.Monospace,
                    color = levelColor(e.level),
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
        }
    }
}
