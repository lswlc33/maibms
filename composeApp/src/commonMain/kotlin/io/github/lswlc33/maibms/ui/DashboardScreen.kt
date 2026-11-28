package io.github.lswlc33.maibms.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.Chip
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.lswlc33.maibms.data.AppStore
import io.github.lswlc33.maibms.data.BmsLog
import io.github.lswlc33.maibms.data.MockBms
import io.github.lswlc33.maibms.data.StartupTrace
import io.github.lswlc33.maibms.data.fmt
import io.github.lswlc33.maibms.data.hasReading
import io.github.lswlc33.maibms.data.hasRelayInfo
import io.github.lswlc33.maibms.transport.DeviceFamily
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.basic.ButtonDefaults as CouiButtonDefaults
import androidx.compose.ui.platform.testTag
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.launch
import io.github.suqi8.coui.kmp.basic.Text as CouiText

/**
 * 首屏耗时 Toast 的上限：只有 20s 内出数才弹。
 * 设备长时间不在时，几分钟后突然冒出一个「首屏 300s」会莫名其妙——那种数字留在日志里就够了。
 */
private const val FIRST_SCREEN_TOAST_LIMIT_MS = 20_000L

@Composable
fun DashboardScreen(
    showScanEntry: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp = 78.dp,
    onOpenScan: () -> Unit,
    onOpenProtect: () -> Unit,
    onOpenPerm: () -> Unit = {},
    /** 运行权限是否够执行控制命令（≥3 级且已连接）：不够时只提示、不发帧 */
    canWrite: Boolean = true,
    permissionLevel: Int = 0,
    onControlConfirm: (Int) -> Unit,
    onForceCharge: () -> Unit,
) {
    val liveStatus by MockBms.status.collectAsState()
    val status = liveStatus
    val caps by MockBms.caps.collectAsState()
    // 当前设备家族（电量计品牌名，用于"中继信息卡"标题）
    val family by io.github.lswlc33.maibms.data.Bms.repository.currentFamily.collectAsState()
    // 冷启动首屏耗时：第一次带着实时数据完成组合时上报一次（此刻数值已经画上屏），
    // 20s 内出数再弹个系统 Toast 把秒数直接摆出来。每进程只会上报一次，重连反复不影响。
    LaunchedEffect(status.hasData) {
        if (status.hasData) {
            StartupTrace.elapsedToFirstScreenMs()?.let { ms ->
                BmsLog.i("APP", "启动→上屏 ${ms}ms" + if (StartupTrace.usedProcessStart) "" else "（无进程起点，从发起连接算起）")
                if (ms <= FIRST_SCREEN_TOAST_LIMIT_MS) showSystemToast("首屏 %.1fs".fmt(ms / 1000.0))
            }
        }
    }
    val repo = io.github.lswlc33.maibms.data.Bms.repository
    val link by repo.linkState.collectAsState()
    val connectHint by repo.connectHint.collectAsState()
    val stalled by repo.stalled.collectAsState()
    val manual by repo.manualDisconnect.collectAsState()
    val connectionIntentActive by repo.connectionIntentActive.collectAsState()
    val ctrlResult by MockBms.lastControlResult.collectAsState()
    val chargeOn by MockBms.chargeSwitch.collectAsState()
    val dischargeOn by MockBms.dischargeSwitch.collectAsState()
    val previewing by repo.previewActive.collectAsState()
    val busy by MockBms.modifying.collectAsState()
    val previewLabel by repo.previewLabel.collectAsState()
    val readError by MockBms.readError.collectAsState()
    val scope = rememberCoroutineScope()
    /** 权限不够时点控制按钮的一次性说明（点掉即清） */
    var permDenied by remember { mutableStateOf<String?>(null) }
    // 中继信息卡（电量计模式）收起/展开：内存态管本次显示，AppStore 落盘管下次启动
    var relayCollapsed by remember { mutableStateOf(AppStore.relayCardCollapsed) }
    fun setRelayCollapsed(v: Boolean) {
        relayCollapsed = v
        AppStore.relayCardCollapsed = v
    }
    val expandRelayCard: () -> Unit = { setRelayCollapsed(false) }

    /** 链路三态：正常 / 失联（GATT 在但数据停流）/ 断开（含未连接、连接中失败） */
    val linkLost = link == io.github.lswlc33.maibms.transport.LinkState.Connected && stalled
    val linkDown = link != io.github.lswlc33.maibms.transport.LinkState.Connected
    val showGuide = showScanEntry && shouldShowConnectionGuide(link, status.hasData, previewing)
    val layout = dashboardLayoutFor(uiScaleState.value)

    // 仪表视图（横屏表盘）：**只按宽高比自动进入**（宽 ≥ 高 × 1.2，见 ClusterMode）——
    // 手机/平板横屏、拉宽的桌面窗口自动进；正方形屏与大竖屏不进（表盘在那种窗口里只能压成
    // 一条 2.4:1 的横带）。三端都可以手动进出：顶栏「仪表视图」进、表盘内「退出仪表」出。
    BoxWithConstraints(Modifier.fillMaxSize().background(COUITheme.colorScheme.backgroundWithCard)) {
        if (useClusterLayout(maxWidth, maxHeight) && !showGuide) {
            ClusterDashboard(status, onExit = { exitCluster() })
        } else {
        CouiPageScaffold(
            title = "麻衣 BMS",
            topBarStyle = CouiTopBarStyle.Small,
            actions = {
                    if (!showGuide) {
                        CouiTextButton(
                            text = "仪表视图",
                            colors = CouiButtonDefaults.textButtonColorsBorderless(textColor = COUITheme.colorScheme.labelSecondary),
                            onClick = {
                                enterCluster()
                                if (supportsOrientationLock) showSystemToast("已进入仪表视图 · 转到横屏更完整")
                            },
                        )
                    }
                    if (showScanEntry) {
                        CouiIconButton(onClick = onOpenScan) {
                            CouiText("＋", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        }
                    }
            },
        ) { page ->
        Column(Modifier.fillMaxSize().padding(page.contentPadding)) {
            if (showGuide) {
                DashboardConnectionGuide(
                    reconnecting = connectionIntentActive && !manual,
                    manuallyDisconnected = manual,
                    deviceName = status.deviceName,
                    connectHint = connectHint,
                    bottomPadding = bottomPadding,
                    modifier = Modifier.weight(1f).couiPageScroll(page),
                )
            } else {
            // 中继信息卡（电量计模式）的两态都从这一条判据出：品牌/名称/MAC 任一报到才算有这张卡；
            // 收起时它不在场，改由卡1 右上角的小标代表它
            val hasRelay = status.hasRelayInfo
            val relayVisible = hasRelay && !relayCollapsed
            val relayFolded = hasRelay && relayCollapsed
            // 卡1：电池大卡置顶固定（用户要求：始终显示，不随列表滚动）
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(layout.cardGap)
            ) {
                BatteryCard(
                    status = status,
                    connLabel = when {
                        previewing -> "快照预览"
                        manual -> "未连接"
                        status.connected -> "已连接"
                        status.deviceName != "--" -> "重连中"
                        else -> "未连接"
                    },
                    onPermClick = onOpenPerm,
                    // 中继信息卡收起后，卡1 右上角留一枚小标说明"信息在这儿"，点整张卡重新展开。
                    // 非收起态不挂点击：不然随手点一下卡1 就把信息收掉了，反而像点坏了
                    collapsedRelayHint = "中继信息".takeIf { relayFolded },
                    onClick = if (relayFolded) expandRelayCard else null,
                )
                readError?.takeIf { family.isReadOnlyBoard && !previewing }?.let { InfoBanner(it, kind = "warn") }
                if (link == io.github.lswlc33.maibms.transport.LinkState.Connected && !status.hasData && readError == null) {
                    InfoBanner("蓝牙已连接 · 等待设备返回仪表数据…", kind = "info")
                }
                // 链路状态横幅也跟着固定：它是卡1状态的直接延续，不该滚走
                when {
                    previewing -> PreviewStatusStrip(
                        previewLabel = previewLabel,
                        onExit = { scope.launch { repo.exitPreview() } },
                    )
                    manual && !status.connected ->
                        InfoBanner("已断开连接 · 点右上角「＋」重新选择设备", kind = "info")
                    linkDown && connectHint != null -> InfoBanner(connectHint!!, kind = "warn")
                    linkDown && link == io.github.lswlc33.maibms.transport.LinkState.Idle ->
                        InfoBanner("未连接 · 点右上角「＋」扫描设备", kind = "warn")
                    linkDown ->
                        InfoBanner("连接已断开，正在自动重连…（以下为断开前最后数据）", kind = "warn")
                    linkLost ->
                        InfoBanner("设备失联：链路仍在但收不到数据，请靠近电池或检查干扰（以下为最后数据）", kind = "err")
                }
            }
            // 电量计模式：这台中继器正在中继哪块保护板（品牌/名称/MAC）。
            // **单独一块、不再塞进上面的固定头部**：收起动画要连它上方的 16dp 间距一起收掉，
            // 否则动画结束时（高度归零那一帧）剩下的那段空隙会突然消失，下面整片内容会跳一下。
            // 展开时它仍在固定头部下方、不随列表滚动——连带间距与原先完全一致。
            AnimatedVisibility(
                visible = relayVisible,
                enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
                exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(120)),
            ) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 16.dp)) {
                    RelayBoardCard(
                        family.label, status.relayBoardBrand, status.relayBoardName, status.relayBoardMac,
                        onCollapse = { setRelayCollapsed(true) },
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).couiPageScroll(page).verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(top = layout.cardGap, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(layout.cardGap)
            ) {
                // 卡2：状态与容量
                StatusCapacityCard(status)
                // 卡3：电流 / 功率（换挡进度条）+ 下方剩余时间小灰字
                // 断开时保留最后已知值（整屏一致），时效性由固定的横幅声明；
                // 从未收到数据时 metrics 自身会返回 "--"
                MetricGridCard(status)
                // 保护/告警双卡
                ProtectAlarmCards(status, onSeeAll = onOpenProtect)
                // 温度
                if (caps.antDetails || presentTemperatures(status.temps).isNotEmpty()) TempCard(status.temps)
                // 单体电压
                if (caps.antDetails || status.cells.isNotEmpty() || status.maxCell != "--") CellGridCard(
                    status.cells, avgCell = status.avgCell, deltaCell = status.deltaCell,
                    maxCell = status.maxCell, minCell = status.minCell,
                )
                // 趋势 + 控制
                if (caps.antDetails || status.trendCurrent.size >= 2 || status.trendVolt.size >= 2) SectionCard {
                    DashboardCardHeader("趋势 · 近 1 分钟", tail = "━ 电流  ┄ 电压")
                    if (status.trendCurrent.size < 2 && status.trendVolt.size < 2) {
                        Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
                            CouiText(
                                if (!status.hasData) "未连接 · 无数据"
                                else "采集中…（轮询回填，约 1 分钟成线）",
                                fontSize = 10.5.sp, color = COUITheme.colorScheme.labelSecondary,
                            )
                        }
                    } else {
                        TrendLines(status.trendCurrent, status.trendVolt)
                    }
                    Spacer(Modifier.height(6.dp))
                    if (caps.controlCharge || caps.controlDischarge) ControlButtonsRow(
                        chargeOn = chargeOn,
                        dischargeOn = dischargeOn,
                        unknown = !status.hasData,
                        onCharge = {
                            if (canWrite) onControlConfirm(
                                if (chargeOn) io.github.lswlc33.maibms.protocol.ControlCmd.CHARGE_OFF
                                else io.github.lswlc33.maibms.protocol.ControlCmd.CHARGE_ON
                            ) else permDenied = "充电开关：需 ${io.github.lswlc33.maibms.protocol.Perm.WRITE_MIN_LEVEL} 级及以上权限（当前 $permissionLevel 级）"
                        },
                        onDischarge = {
                            if (canWrite) onControlConfirm(
                                if (dischargeOn) io.github.lswlc33.maibms.protocol.ControlCmd.DISCHARGE_OFF
                                else io.github.lswlc33.maibms.protocol.ControlCmd.DISCHARGE_ON
                            ) else permDenied = "放电开关：需 ${io.github.lswlc33.maibms.protocol.Perm.WRITE_MIN_LEVEL} 级及以上权限（当前 $permissionLevel 级）"
                        },
                        onForce = {
                            if (canWrite) onForceCharge()
                            else permDenied = "强制充电：需 ${io.github.lswlc33.maibms.protocol.Perm.WRITE_MIN_LEVEL} 级及以上权限（当前 $permissionLevel 级）"
                        },
                        enabled = link == io.github.lswlc33.maibms.transport.LinkState.Connected && status.hasData && !busy,
                    )
                    if (busy) InfoBanner("正在提交修改，请等待设备确认…", kind = "info")
                    else if (!linkDown && !status.hasData && !caps.readOnly) InfoBanner("尚未收到实时数据 · 开关状态未知", kind = "info")
                    // 权限不够时点了不是没反应，而是当场说明原因（点横幅右侧可直接去校验）
                    permDenied?.let {
                        Spacer(Modifier.height(6.dp))
                        InfoBanner(it, kind = "warn", action = "去校验", onAction = { permDenied = null; onOpenPerm() })
                    }
                    // 命令结果就地回显（0x61 码表），否则按了开关看不出成没成
                    ctrlResult?.let { (cmd, code) ->
                        Spacer(Modifier.height(6.dp))
                        InfoBanner(
                            "${io.github.lswlc33.maibms.protocol.ControlCmd.name(cmd)}：${io.github.lswlc33.maibms.protocol.ResultCodes.controlResult(code)}",
                            kind = if (code == 1) "info" else "err",
                        )
                    }
                }
            }
            }
        }
        }
        }
    }
}

@Composable
fun TrendLines(current: List<Float>, volt: List<Float>) {
    // 电流/电压用语义色并辅以实线/虚线，切换蓝色主题后仍可区分。
    val currentColor = COUITheme.colorScheme.green
    val voltColor = COUITheme.colorScheme.blue
    val grid = COUITheme.colorScheme.divider
    val cutout = COUITheme.colorScheme.cardBackground   // draw lambda 不是 @Composable，颜色先取出来
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(56.dp)) {
        val w = size.width; val h = size.height
        val padY = 6.dp.toPx()          // 上下留白：否则电池静置时曲线会贴在边框上，像渲染坏了
        val innerH = (h - 2 * padY).coerceAtLeast(1f)
        fun pts(data: List<Float>): List<androidx.compose.ui.geometry.Offset> =
            data.mapIndexed { i, v ->
                androidx.compose.ui.geometry.Offset(w * i / (data.size - 1), padY + innerH * (1f - v))
            }
        fun area(data: List<Float>, color: Color) {
            if (data.size < 2) return
            val path = androidx.compose.ui.graphics.Path()
            pts(data).forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
            path.lineTo(w, h); path.lineTo(0f, h); path.close()
            drawPath(
                path,
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(color.copy(alpha = .20f), color.copy(alpha = 0f)), startY = padY, endY = h,
                )
            )
        }
        fun line(data: List<Float>, color: Color, dashed: Boolean = false) {
            if (data.size < 2) return
            val path = androidx.compose.ui.graphics.Path()
            val ps = pts(data)
            ps.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
            drawPath(
                path, color,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 3.5f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                    pathEffect = if (dashed) androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                        floatArrayOf(8.dp.toPx(), 5.dp.toPx()),
                    ) else null,
                )
            )
            // 线尾圆点（截图里的那个空心圆点）
            drawCircle(color, radius = 4.5f, center = ps.last())
            drawCircle(cutout, radius = 2f, center = ps.last())
        }
        // 淡网格：三条基线，让空白区域看起来是有意留白
        for (k in 0..2) {
            val y = padY + innerH * k / 2f
            drawLine(grid.copy(alpha = .5f), androidx.compose.ui.geometry.Offset(0f, y),
                androidx.compose.ui.geometry.Offset(w, y), strokeWidth = 1f)
        }
        area(volt, voltColor)
        area(current, currentColor)
        line(volt, voltColor, dashed = true)
        line(current, currentColor)
    }
}

@Composable
private fun PreviewStatusStrip(previewLabel: String?, onExit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().testTag("preview-status-strip")
            .clip(RoundedCornerShape(12.dp))
            .background(COUITheme.colorScheme.primary.copy(alpha = .08f))
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            CouiText(previewLabel?.takeIf { it.isNotBlank() }?.let { "正在预览 · $it" } ?: "正在预览快照",
                fontSize = 12.sp, fontWeight = FontWeight.Medium,
                color = COUITheme.colorScheme.labelPrimary, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            CouiText("自动连接已停用 · 重启后恢复", fontSize = 10.sp,
                color = COUITheme.colorScheme.labelSecondary, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        CouiTextButton(text = "退出", onClick = onExit,
            colors = CouiButtonDefaults.textButtonColorsBorderless())
    }
}

/* ---------- S01 扫描弹窗（真机 BLE 扫描 / 桌面端降级提示） ---------- */

@Composable
fun ScanDialog(onDismiss: () -> Unit, onConnect: (String, io.github.lswlc33.maibms.transport.DeviceFamily?) -> Unit) {
    val results by io.github.lswlc33.maibms.data.Bms.repository.scanResults.collectAsState()
    val scanning by io.github.lswlc33.maibms.data.Bms.repository.scanning.collectAsState()
    val scanError by io.github.lswlc33.maibms.data.Bms.repository.scanError.collectAsState()
    val canScan = io.github.lswlc33.maibms.data.Bms.repository.canScan
    var selected by remember { mutableStateOf<String?>(null) }
    var selectedFamily by remember { mutableStateOf<io.github.lswlc33.maibms.transport.DeviceFamily?>(null) }
    var needsFamily by remember { mutableStateOf(false) }
    var supportHint by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun connectSelected(address: String, known: io.github.lswlc33.maibms.transport.DeviceFamily?) {
        val family = selectedFamily ?: known?.takeIf { it != io.github.lswlc33.maibms.transport.DeviceFamily.Unknown }
        if (family == null) {
            selected = address
            needsFamily = true
        } else if (!family.supportsDirectConnection) {
            supportHint = family.connectionSupportHint
        } else onConnect(address, family)
    }
    LaunchedEffect(selectedFamily) {
        selected = null
        supportHint = null
        io.github.lswlc33.maibms.data.Bms.repository.startScan(selectedFamily)
    }
    val dialogBlur = panelBlur(io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults::bottomSheet)
    AppBottomSheet(
        show = true,
        showInMaxHeight = true,
        onDismissRequest = onDismiss,
        backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
        backgroundColor = dialogBlur?.backgroundColor ?: COUITheme.colorScheme.cardBackground,
        content = {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = maxHeight)
                        .padding(18.dp),
                ) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        CouiText("附近的设备", fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold, color = COUITheme.colorScheme.labelPrimary)
                        val families = listOf(null) + io.github.lswlc33.maibms.transport.DeviceFamily.values()
                            .filter { it != io.github.lswlc33.maibms.transport.DeviceFamily.Unknown }
                        FlowRow(Modifier.fillMaxWidth().selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            families.forEach { family ->
                                val title = family?.label?.removeSuffix("保护板")?.removeSuffix("电量计") ?: "自动"
                                val checked = selectedFamily == family
                                Chip(selected = checked, label = title, onClick = { selectedFamily = family })
                            }
                        }
                        CouiText("广播名被改过时可手选板型；小哈仅广播电量，星恒/智霸/闪充直连协议待确认。", fontSize = 10.sp,
                            color = COUITheme.colorScheme.labelSecondary)
                        (supportHint ?: selectedFamily?.connectionSupportHint)?.let {
                            CouiText(it, fontSize = 11.sp, color = BmsColors.WarnAmber, modifier = Modifier.padding(vertical = 4.dp))
                        }
                        CouiText(
                            when {
                                !canScan -> "当前平台没有蓝牙扫描（桌面端）"
                                scanError != null -> scanError!!
                                scanning -> "扫描中… 保护板 / 电量计 · 信号强度排序"
                                results.isEmpty() -> "扫描结束 · 未发现保护板/电量计"
                                else -> "已发现 ${results.size} 台设备"
                            },
                            fontSize = 11.5.sp,
                            color = if (scanError != null) BmsColors.WarnAmber else COUITheme.colorScheme.labelSecondary,
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                        )
                        if (canScan && scanError == null && !scanning && results.isEmpty()) {
                            CouiText("未发现保护板/电量计。确认设备已上电、手机蓝牙已打开且在附近。",
                                fontSize = 11.sp, color = COUITheme.colorScheme.labelSecondary,
                                modifier = Modifier.padding(bottom = 6.dp))
                        }
                        val history = remember { io.github.lswlc33.maibms.data.DeviceProfiles.all()
                            .sortedByDescending { it.lastConnectedAt } }
                        if (history.isNotEmpty()) {
                            PreferenceCategory(title = "历史设备")
                            Card {
                                CardListGroup {
                                    history.forEach { profile ->
                                        item(key = "history-${profile.address}") {
                                            ArrowPreference(
                                                title = profile.displayName,
                                                summary = profile.address.takeUnless { profile.displayName == it },
                                                onClick = {
                                                    connectSelected(profile.address,
                                                        profile.family.takeIf { it != io.github.lswlc33.maibms.transport.DeviceFamily.Unknown }
                                                            ?: io.github.lswlc33.maibms.transport.DeviceFamily.matchName(profile.name))
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (results.isNotEmpty()) {
                            PreferenceCategory(title = "附近设备")
                            Card {
                                CardListGroup {
                                    results.forEach { device ->
                                        item(key = "scan-${device.address}") {
                                            RadioButtonPreference(
                                                title = device.name,
                                                summary = listOfNotNull(
                                                    device.address.takeUnless { device.name == it },
                                                    device.family.label.takeUnless { device.family == io.github.lswlc33.maibms.transport.DeviceFamily.Unknown },
                                                    device.advertisedSoc?.let { "广播电量 $it%" },
                                                    "信号 ${device.rssi} dBm",
                                                ).joinToString(" · "),
                                                selected = selected == device.address,
                                                onClick = { selected = device.address },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (scanning) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                            StatusDot(BmsColors.OffGray, 6.dp)
                            CouiText("正在搜索…", fontSize = 12.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.padding(start = 9.dp))
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        if (canScan && !scanning) {
                            CouiTextButton(
                                text = "重新扫描",
                                onClick = { scope.launch { io.github.lswlc33.maibms.data.Bms.repository.startScan(selectedFamily) } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        val fullName = results.firstOrNull { it.address == selected }?.name
                        val selName = fullName?.let { if (it.length > 12) it.take(12) + "…" else it }
                        DialogButtonBar(
                            negative = DialogButtonBarAction("关闭", onClick = onDismiss),
                            positive = DialogButtonBarAction(
                                text = if (selName != null) "连接 $selName" else "连接",
                                enabled = selected != null,
                                recommended = true,
                                onClick = {
                                    selected?.let { address ->
                                        connectSelected(address, results.firstOrNull { it.address == address }?.family)
                                    }
                                },
                            ),
                        )
                    }
                }
            }
        },
    )
    AppBottomSheet(
        show = needsFamily,
        onDismissRequest = { needsFamily = false },
        backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
        backgroundColor = dialogBlur?.backgroundColor ?: COUITheme.colorScheme.cardBackground,
        content = {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = maxHeight)
                        .padding(18.dp),
                ) {
                    CouiText("选择设备品牌", fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold, color = COUITheme.colorScheme.labelPrimary)
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        CouiText("这台设备的广播名无法确认品牌，请选择对应协议。", fontSize = 12.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                        io.github.lswlc33.maibms.transport.DeviceFamily.values()
                            .filter { it != io.github.lswlc33.maibms.transport.DeviceFamily.Unknown }
                            .forEach { family ->
                                CouiTextButton(
                                    text = family.label,
                                    onClick = {
                                        needsFamily = false
                                        selected?.let { connectSelected(it, family) }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                    }
                    DialogButtonBar(
                        negative = null,
                        positive = DialogButtonBarAction("取消", onClick = { needsFamily = false }),
                    )
                }
            }
        },
    )
}

/** 排查建议仅依据官方 BitDict/MosStateDict 名称分类，不推断硬件故障、不建议绕过保护。 */
internal fun safetyChecks(status: io.github.lswlc33.maibms.data.BmsStatus): List<String> {
    if (!status.hasData) return emptyList()
    val bitDict = io.github.lswlc33.maibms.protocol.BitDict
    val mos = io.github.lswlc33.maibms.protocol.MosStateDict
    val reasons = status.protectPairs.mapNotNull { bitDict.protectNames[it.first] } +
        status.alarmPairs.mapNotNull { bitDict.warnNames[it.first] } +
        listOfNotNull(mos.chargeReason(status.chMosCode), mos.dischargeReason(status.disMosCode))
    return buildList {
        if (reasons.any { "过压" in it || "欠压" in it || "低压" in it || "压差" in it })
            add("查看总压、最高/最低单体和压差，核对电池规格及充电器输出；不要提高阈值来掩盖异常。")
        if (reasons.any { "高温" in it || "过温" in it || "低温" in it })
            add("暂停相关充放电，查看电池和功率管温度；等温度恢复到设备允许范围再检查。")
        if (reasons.any { "过流" in it || "短路" in it || "电流异常" in it })
            add("停止相关充放电，检查外部负载、充电器和线缆；不要反复尝试开启开关。")
        if (reasons.any { "异常" in it || "失败" in it || "掉串" in it || "失联" in it || "粘连" in it })
            add("保存当前状态和历史事件，断电后由具备资质的人员检查连接及设备；不要带电拆接采样线。")
        if (reasons.isEmpty()) add("MOS 关闭可能是手动关闭或设备正常等待，先看运行状态和历史事件，不要仅凭开关关闭判断故障。")
        add("保护持续、设备发热或电池异常时停止使用并联系专业人员；软件建议不能代替现场检查。")
    }
}

/* ---------- S03 保护/告警详情弹窗 ---------- */

@Composable
fun ProtectDetailDialog(onDismiss: () -> Unit, onOpenLog: (() -> Unit)? = null) {
    val status by MockBms.status.collectAsState()
    val caps by MockBms.caps.collectAsState()
    val dialogBlur = panelBlur(io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults::bottomSheet)
    if (!caps.antDetails) {
        AppBottomSheet(
            show = true,
        showInMaxHeight = true,
            onDismissRequest = onDismiss,
            backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
            backgroundColor = dialogBlur?.backgroundColor ?: COUITheme.colorScheme.cardBackground,
            content = {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = maxHeight)
                            .padding(18.dp),
                    ) {
                        CouiText("保护与运行状态", fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold,
                            color = COUITheme.colorScheme.labelPrimary)
                        Column(
                            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                                .padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            listOf("保护" to status.protectPairs, "告警" to status.alarmPairs, "运行状态" to status.statePairs)
                                .filter { it.second.isNotEmpty() }.forEach { (title, pairs) ->
                                    CouiText(title, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelPrimary)
                                    pairs.forEach { (_, text) -> CouiText(text, fontSize = 12.sp, color = COUITheme.colorScheme.labelPrimary) }
                                }
                            if (status.protectPairs.isEmpty() && status.alarmPairs.isEmpty() && status.statePairs.isEmpty())
                                CouiText("设备未报告保护或告警", color = COUITheme.colorScheme.labelSecondary)
                        }
                        DialogButtonBar(
                            negative = null,
                            positive = DialogButtonBarAction("知道了", onClick = onDismiss, recommended = true),
                        )
                    }
                }
            },
        )
        return
    }
    AppBottomSheet(
        show = true,
        showInMaxHeight = true,
        onDismissRequest = onDismiss,
        backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
        backgroundColor = dialogBlur?.backgroundColor ?: COUITheme.colorScheme.cardBackground,
        content = {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = maxHeight).padding(18.dp)
        ) {
            CouiText("告警与保护详情", fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold, color = COUITheme.colorScheme.labelPrimary)
            Spacer(Modifier.height(8.dp))
            // 加了「运行状态」段后内容会明显变长（状态位常有 3~6 条），这里限高并内部滚动，
            // 否则在小屏 / 大字体档下弹窗底部（含"知道了"按钮）会被推出屏幕
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
            ) {
            if (!status.hasData) {
                CouiText("未连接 · 无数据（连接后显示设备报告的告警与保护）",
                    fontSize = 12.sp, color = COUITheme.colorScheme.labelSecondary,
                    modifier = Modifier.padding(vertical = 10.dp))
            }
            if (status.alarmPairs.isNotEmpty() || (status.hasData && status.alarmList.isNotEmpty())) {
                CouiText("普通告警（设备预警）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelSecondary)
            }
            // 与告警卡同源展示：卡片用 displayAlarmList（含合成的「MOS关」提示），
            // 详情只列真实位（带 bit 号），MOS 关提示按同一条规则补在末尾，两边条数才对得上。
            // 没收到过数据时不给「MOS 关」提示：位域全是 0 不等于"MOS 确实是关的"，
            // 合成提示会说出一件没有依据的事（与"缺数据显示 --"同一条原则）
            val mosHints = if (status.hasData) io.github.lswlc33.maibms.protocol.BitDict.mosClosedHints(
                status.chMos == "开启", status.disMos == "开启") else emptyList()
            if (status.hasData && status.alarmPairs.isEmpty()) CouiText("无普通告警；MOS 关闭是开关状态，不等同于故障。",
                fontSize = 11.sp, color = COUITheme.colorScheme.labelSecondary)
            status.alarmPairs.forEach { (bit, a) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    // 告警条目圆点对齐官方：橙 #FCB74B（官方 rounddot_WarningMack 素材色）
                    StatusDot(if (isDarkScheme()) BmsColors.WarnDotDark else BmsColors.WarnDot)
                    CouiText(a, fontSize = 13.sp, color = COUITheme.colorScheme.labelPrimary, modifier = Modifier.weight(1f).padding(start = 9.dp))
                    CouiText("bit $bit", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelSecondary)
                }
            }
            mosHints.forEach { hint ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    StatusDot(BmsColors.OffGray)
                    CouiText(hint, fontSize = 13.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.weight(1f).padding(start = 9.dp))
                    CouiText("状态", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelSecondary)
                }
            }
            if (status.protectPairs.isNotEmpty()) {
                CouiText("保护动作（设备已限制运行）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelSecondary,
                    modifier = Modifier.padding(top = if (status.alarmPairs.isNotEmpty()) 6.dp else 0.dp))
            }
            status.protectPairs.forEach { (bit, p) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    // 保护条目圆点对齐官方：绿 #58CA76（官方 rounddot_ProtectMack 素材色，
                    // 红色留给错误/故障语义——保护动作是设备自身的处置，不是系统报错）
                    StatusDot(if (isDarkScheme()) BmsColors.ProtectDotDark else BmsColors.ProtectDot)
                    CouiText(p, fontSize = 13.sp, color = COUITheme.colorScheme.labelPrimary, modifier = Modifier.weight(1f).padding(start = 9.dp))
                    CouiText("bit $bit", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelSecondary)
                }
            }
            if (status.hasData && status.alarmPairs.isEmpty() && status.protectPairs.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                StatusDot(BmsColors.OffGray)
                CouiText("无保护动作", fontSize = 13.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.weight(1f).padding(start = 9.dp))
                CouiText("u64", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelSecondary)
            }
            // ---- 运行状态：以前整段看不到的部分 ----
            // 1) MOS/均衡的状态码：开关读数只说明"开没开"，码值才说明"为什么没开"（MosStateDict）；
            // 2) 告警位域里的状态位（充电器接入 20/21/22、加热 36、防打火 48、调试模式 45…）——
            //    它们既不算告警、又被 stateBits 从告警列表里滤掉，此前界面上没有任何入口。
            if (status.hasData) {
                CouiText("运行状态", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelSecondary,
                    modifier = Modifier.padding(top = 6.dp))
                // 只列「有话说」的那几项：码值 ≥2 才是断开原因；均衡只在遇到码表外的值时列出
                // （已知模式卡2 已经在显示，这里重复没意义）
                val mosRows = buildList {
                    val mos = io.github.lswlc33.maibms.protocol.MosStateDict
                    if (status.chMosCode >= 2) add("充电MOS状态" to mos.chargeText(status.chMosCode))
                    if (status.disMosCode >= 2) add("放电MOS状态" to mos.dischargeText(status.disMosCode))
                    if (status.balanceCode >= 1 && mos.balanceMode(status.balanceCode) == null)
                        add("均衡状态" to mos.balanceText(status.balanceCode))
                }
                mosRows.forEach { (label, value) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        StatusDot(BmsColors.IcBlue)
                        CouiText(label, fontSize = 13.sp, color = COUITheme.colorScheme.labelPrimary, modifier = Modifier.weight(1f).padding(start = 9.dp))
                        CouiText(value, fontSize = 11.sp, color = COUITheme.colorScheme.labelSecondary)
                    }
                    }
                if (status.statePairs.isEmpty() && mosRows.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        StatusDot(BmsColors.OffGray)
                        CouiText("无置位的运行状态位", fontSize = 13.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.weight(1f).padding(start = 9.dp))
                        CouiText("bit 17~52", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelSecondary)
                    }
                }
                status.statePairs.forEach { (bit, s) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        StatusDot(BmsColors.OkGreen)
                        CouiText(s, fontSize = 13.sp, color = COUITheme.colorScheme.labelPrimary, modifier = Modifier.weight(1f).padding(start = 9.dp))
                        CouiText("bit $bit", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelSecondary)
                    }
                    }
            }
            if (status.hasData) {
                // 段落标题给显式色：与「普通告警/保护动作/运行状态」各段同款（不写颜色会继承
                // 调用处的 LocalContentColor，弹窗里曾显出错误颜色——2026-11-04 反馈）
                CouiText("安全排查", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelSecondary,
                    modifier = Modifier.padding(top = 10.dp))
                safetyChecks(status).forEach { tip ->
                    CouiText("• $tip", fontSize = 11.sp, color = COUITheme.colorScheme.labelSecondary,
                        modifier = Modifier.padding(top = 5.dp))
                }
            }
            }
            DialogButtonBar(
                modifier = Modifier.padding(top = 6.dp),
                negative = onOpenLog?.let { DialogButtonBarAction("查看历史事件", onClick = it) },
                positive = DialogButtonBarAction("知道了", onClick = onDismiss, recommended = true),
            )
        }
        }
    })
}
