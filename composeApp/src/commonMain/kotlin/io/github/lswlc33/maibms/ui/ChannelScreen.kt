package io.github.lswlc33.maibms.ui

import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.theme.COUITheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lswlc33.maibms.transport.BleChannel
import io.github.lswlc33.maibms.transport.LinkState
import io.github.lswlc33.maibms.transport.boardBleChannels
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.suqi8.coui.kmp.basic.Text as CouiText

/**
 * 通信通道页（对应官方小程序设备详情里的「通信通道」卡片页，docs/02-蓝牙链路.md §2.2）。
 *
 * 三张卡片 = 默认通道 / 备用 A（占蓝牙屏接口）/ 备用 B（占充电器接口），点卡片即切换；
 * 切换会断开当前链路再按目标通道重连，随后自动重新升权、继续轮询。
 */

/**
 * 分区：COUI 官方形态——PreferenceCategory 标题 + 卡片。
 * 页容器左右各留 12dp（见 ChannelScreen 的 CouiPageScaffold 内容内距），卡再补 4dp 凑成 16dp 页边距；
 * 标题起点取 20dp（4 + 16）与卡内行文字左对齐。与 S1 的设置页同一套边距，不另立一套。
 */
@Composable
private fun ChannelSection(title: String, tail: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        PreferenceCategory(
            title = title,
            insideMargin = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 8.dp),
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
        content()
    }
}

/** 卡片外观统一：16dp 页边距（容器 12 + 卡 4）、16dp 卡间距，圆角与材质交给 COUI Card。 */
private fun Modifier.channelCard(): Modifier = this.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 16.dp)

@Composable
fun ChannelScreen(onBack: () -> Unit) {
    val repo = io.github.lswlc33.maibms.data.Bms.repository
    val active by repo.activeChannel.collectAsState()
    val available by repo.availableChannels.collectAsState()
    val link by repo.linkState.collectAsState()
    val hint by repo.connectHint.collectAsState()
    val family by repo.currentFamily.collectAsState()
    val channels = if (family.isReadOnlyBoard) boardBleChannels(family)
        else listOf(BleChannel.Default, BleChannel.BackupA, BleChannel.BackupB)
    val scope = rememberCoroutineScope()
    val connected = link == LinkState.Connected
    var pending by remember { mutableStateOf<BleChannel?>(null) }
    var saved by remember { mutableStateOf(repo.savedChannelFor()) }
    var advancedExpanded by remember { mutableStateOf(false) }

    // 切换完成（已连上且就是用这条通道）或超时就撤掉「切换中…」
    LaunchedEffect(pending, connected, active) {
        if (pending == null) return@LaunchedEffect
        if (connected && active == pending) { pending = null; return@LaunchedEffect }
        delay(8_000)
        pending = null
    }

    // COUI 官方骨架：二级页用固定小标题（带返回）+ 顶栏辉光；页面录进 backdrop，
    // 弹窗 / 菜单 / 悬浮栏才能对页面做模糊。
    CouiPageScaffold(
        title = "通信通道",
        subtitle = "点击卡片切换通道",
        onBack = onBack,
        topBarStyle = CouiTopBarStyle.Small,
        wide = isWideWindow(),
    ) { page ->
        val layoutDirection = LocalLayoutDirection.current
        val pagePadding = page.contentPadding
        Column(
            Modifier.fillMaxSize().couiPageScroll(page).verticalScroll(rememberScrollState())
                .padding(
                    start = pagePadding.calculateLeftPadding(layoutDirection) + 12.dp,
                    end = pagePadding.calculateRightPadding(layoutDirection) + 12.dp,
                    top = pagePadding.calculateTopPadding(),
                    bottom = pagePadding.calculateBottomPadding(),
                ),
        ) {
            ChannelSection("当前", tail = if (connected) "已连接" else "未连接") {
                Card(Modifier.channelCard()) {
                    CardListGroup {
                        item { BasicComponent(title = "使用中", summary = active?.label ?: "--") }
                        item {
                            BasicComponent(title = "设备提供", summary = if (available.isEmpty()) "连接后自动检测"
                                else available.joinToString(" / ") { it.label })
                        }
                        saved?.let { channel ->
                            item { BasicComponent(title = "记住的选择", summary = channel.label) }
                        }
                    }
                }
            }
            val h = hint
            if (h != null) {
                Column(Modifier.padding(horizontal = 4.dp).padding(bottom = 16.dp)) {
                    InfoBanner(h, kind = if (h.contains("无应答") || h.contains("失败") || h.contains("试过")) "warn" else "info")
                }
            }
            channels.forEach { ch ->
                ChannelCard(
                    ch = ch,
                    active = active,
                    available = available,
                    connected = connected,
                    switching = pending == ch && !(connected && active == ch),
                    onSwitch = {
                        pending = ch
                        saved = ch
                        scope.launch { repo.switchChannel(ch) }
                    },
                )
            }
            ChannelSection("说明") {
                Card(Modifier.channelCard()) {
                    Column(Modifier.padding(16.dp)) {
                        CouiText(
                            if (family.isReadOnlyBoard) "按设备实际提供的蓝牙模块选择通道；切换会短暂中断当前通信，不会修改保护板参数。收到校验正确的数据后才确认连接。"
                            else "切换会短暂中断当前通信。备用 A 占用蓝牙屏的接口、备用 B 占用充电器的接口，" +
                                "使用期间对应的外设无法与保护板通信；两条备用通道都不支持固件升级。" +
                                "默认通道恢复后建议切回默认通道。",
                            fontSize = COUITheme.textStyles.bodyS.fontSize,
                            lineHeight = 15.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                }
            }
            ChannelSection("高级详情") {
                Card(Modifier.channelCard()) {
                    Column {
                        io.github.suqi8.coui.kmp.basic.ExpandableGroupHeader(
                            title = "查看详情",
                            summary = "通道标识与蓝牙特征",
                            expanded = advancedExpanded,
                            onExpandedChange = { advancedExpanded = it },
                        )
                        io.github.suqi8.coui.kmp.basic.ExpandableGroupContent(expanded = advancedExpanded) {
                            CardListGroup {
                                channels.forEach { channel ->
                                    item(key = "channel-details-${channel.id}") {
                                        BasicComponent(
                                            title = channel.label,
                                            summary = listOf(
                                                "通道 ID：${channel.id}",
                                                "服务 UUID：${channel.serviceUuid}",
                                                "写入 UUID：${channel.writeUuid.ifBlank { "按属性自动检测" }}",
                                                "通知 UUID：${channel.notifyUuid.ifBlank { "按属性自动检测" }}",
                                                "特征标签：${channel.tag}",
                                            ).joinToString("\n"),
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
}

@Composable
private fun ChannelCard(
    ch: BleChannel,
    active: BleChannel?,
    available: List<BleChannel>,
    connected: Boolean,
    switching: Boolean,
    onSwitch: () -> Unit,
) {
    val supported = ch in available
    val known = available.isNotEmpty()          // 还没连过 = 通道全集未知（≠ 不支持）
    val inUse = connected && active == ch
    val warn = warnPair().second
    val note = when {
        !known && ch == BleChannel.Default -> "标准数据通信通道"
        !known -> "连接设备后自动检测可用的写入和通知特征"
        !supported -> "当前设备不支持该通道（未发现对应的写/通知特征）"
        ch == BleChannel.Default -> "标准数据通信通道"
        else -> ch.warn
    }
    val noteIsWarn = known && supported && ch.warn != null
    Card(Modifier.channelCard()) {
        Column(Modifier.padding(16.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CouiText(ch.label, style = COUITheme.textStyles.bodyM, fontWeight = FontWeight.Bold,
                        color = COUITheme.colorScheme.labelPrimary)
                    Spacer(Modifier.width(7.dp))
                    SmallChip(when (ch) {
                        BleChannel.Default -> "标准"
                        BleChannel.BackupA -> "蓝牙屏接口"
                        BleChannel.BackupB -> "充电器接口"
                        else -> "设备通道"
                    })
                }
                ChannelAction(
                    text = when {
                        inUse -> "使用中"
                        switching -> "切换中…"
                        !known -> "未探测"
                        supported -> "点击切换"
                        else -> "不支持"
                    },
                    primary = inUse || switching,
                    enabled = known && supported && !inUse && !switching,
                    onClick = onSwitch,
                )
            }
            if (note != null) {
                CouiText(
                    note,
                    fontSize = COUITheme.textStyles.caption.fontSize,
                    lineHeight = 14.sp,
                    color = if (noteIsWarn) warn else COUITheme.colorScheme.labelSecondary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** 通道卡右侧的动作药丸（使用中 / 切换中… / 点击切换 / 不支持） */
@Composable
private fun ChannelAction(text: String, primary: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = if (primary) {
        // 使用中和切换中不可点击，但仍用主色标出当前状态。
        val primaryColors = ButtonDefaults.textButtonColorsPrimary()
        primaryColors.copy(disabledColor = primaryColors.color, disabledTextColor = primaryColors.textColor)
    } else {
        ButtonDefaults.textButtonColors()
    }
    CouiTextButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        minWidth = ButtonDefaults.MinWidthSmall,
        minHeight = ButtonDefaults.MinHeightSmall,
        cornerRadius = ButtonDefaults.CornerRadiusSmall,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
        textStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
    )
}
