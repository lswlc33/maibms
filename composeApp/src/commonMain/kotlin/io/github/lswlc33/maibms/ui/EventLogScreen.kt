package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lswlc33.maibms.data.MockBms
import io.github.lswlc33.maibms.protocol.EventLogCodec
import io.github.lswlc33.maibms.protocol.EventLogRecord
import io.github.lswlc33.maibms.protocol.Perm
import io.github.lswlc33.maibms.transport.LinkState
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListGroupScope
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.launch
import io.github.suqi8.coui.kmp.basic.Text as CouiText

/**
 * 设备历史事件日志页（`0x03`→`0x13`）＋保护动作计数（`0x05`→`0x15`）。
 *
 * 回答的是「为什么跳保护、什么时候跳的、当时电压电流多少」——这些记录存在设备里，
 * 以前这个 App 一条都读不到。协议与文案依据见 [EventLogCodec]。
 *
 * 外层使用 COUI Scaffold，事件记录保留 LazyColumn：设备日志可以翻到上百条，
 * 避免一次性布局数百行；卡片分组使用 COUI Card 与 CardListGroup。
 */
@Composable
fun EventLogScreen(
    onBack: () -> Unit,
    onOpenPerm: () -> Unit = {},
    bottomPadding: Dp = 20.dp,
) {
    val repo = io.github.lswlc33.maibms.data.Bms.repository
    val records by MockBms.eventLog.collectAsState()
    val loading by MockBms.eventLogLoading.collectAsState()
    val atEnd by MockBms.eventLogAtEnd.collectAsState()
    val counters by MockBms.protectCounters.collectAsState()
    val error by MockBms.eventLogError.collectAsState()
    val status by MockBms.status.collectAsState()
    val link by repo.linkState.collectAsState()
    val preview by repo.previewActive.collectAsState()
    val connected = link == LinkState.Connected && !preview
    val canRead = Perm.canReadLogs(status.permissionLevel)
    val scope = rememberCoroutineScope()
    var loadedOnce by remember { mutableStateOf(false) }

    // 进页自动读一次；权限不够/未连接时不去打扰设备，由横幅说明原因。
    // 已经有数据就不重读（避免每次切回这一页都去读一遍设备），要最新的点右上「刷新」
    LaunchedEffect(connected, canRead) {
        if (connected && canRead && !loadedOnce && records.isEmpty()) {
            loadedOnce = true
            repo.refreshEventLog()
        }
    }

    CouiPageScaffold(
        title = "设备日志",
        subtitle = "设备历史事件",
        onBack = onBack,
        topBarStyle = CouiTopBarStyle.Small,
        wide = isWideWindow(),
        actions = {
            CouiTextButton(
                text = if (loading) "读取中…" else "刷新",
                enabled = connected && canRead && !loading,
                colors = ButtonDefaults.textButtonColorsBorderless(),
                onClick = {
                    scope.launch {
                        if (repo.linkState.value != LinkState.Connected ||
                            !Perm.canReadLogs(MockBms.status.value.permissionLevel) ||
                            MockBms.eventLogLoading.value
                        ) return@launch
                        loadedOnce = true
                        repo.refreshEventLog()
                    }
                },
            )
        },
        topNotice = {
            val noticeError = error
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                when {
                    preview -> InfoBanner(
                        "快照不包含设备历史事件", kind = "info",
                    )
                    !connected -> InfoBanner(
                        if (status.hasData) "已断开连接 · 日志需要连着设备读" else "未连接设备 · 连接后可读设备内的历史事件",
                        kind = "warn",
                    )
                    !canRead -> InfoBanner(
                        "读日志需要 ${io.github.lswlc33.maibms.protocol.Perm.READ_LOG_MIN_LEVEL} 级及以上权限（当前 ${status.permissionLevel} 级）",
                        kind = "warn", action = "去校验", onAction = onOpenPerm,
                    )
                    noticeError != null -> InfoBanner(noticeError, kind = "err")
                    loading && records.isEmpty() -> InfoBanner(
                        "读取中…（一条一条读，首批 10 条）", kind = "info",
                    )
                }
            }
        },
    ) { page ->
        val layoutDirection = LocalLayoutDirection.current
        val pagePadding = page.contentPadding
        LazyColumn(
            modifier = Modifier.fillMaxSize().couiPageScroll(page),
            contentPadding = PaddingValues(
                start = pagePadding.calculateLeftPadding(layoutDirection) + 12.dp,
                top = pagePadding.calculateTopPadding(),
                end = pagePadding.calculateRightPadding(layoutDirection) + 12.dp,
                bottom = maxOf(pagePadding.calculateBottomPadding(), bottomPadding),
            ),
        ) {
            item {
                if (counters.isNotEmpty()) ProtectCounterCard(counters)
            }
            item {
                PreferenceCategory(
                    title = "历史事件",
                    insideMargin = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 8.dp),
                    endWidget = {
                        CouiText(
                            text = if (records.isEmpty()) "暂无记录" else "${records.size} 条",
                            fontSize = COUITheme.textStyles.bodyS.fontSize,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    },
                )
                EventLogGroup {
                    item(key = "event-log-summary") {
                        Column(Modifier.padding(16.dp)) {
                            if (records.isEmpty()) {
                                CouiText(
                                    when {
                                        !connected || !canRead -> "暂无可显示的历史事件"
                                        loading -> "读取中…"
                                        else -> "设备里没有历史记录（部分固件不保存日志，或已用「清除系统日志」清过）"
                                    },
                                    fontSize = 11.sp, color = COUITheme.colorScheme.labelSecondary,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            } else {
                                CouiText(
                                    "事件时间按设备记录显示：日期，或本次运行时长。",
                                    fontSize = 9.5.sp, color = COUITheme.colorScheme.labelSecondary,
                                    modifier = Modifier.padding(bottom = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
            items(records, key = { it.index }) { rec -> EventLogRow(rec) }
            if (records.isNotEmpty()) {
                item {
                    EventLogGroup {
                        item(key = "event-log-pagination") {
                            Column(Modifier.padding(16.dp)) {
                                if (atEnd) {
                                    CouiText(
                                        "已到最早一条 · 共 ${records.size} 条",
                                        fontSize = 11.sp, color = COUITheme.colorScheme.labelSecondary,
                                    )
                                } else {
                                    CouiTextButton(
                                        text = if (loading) "读取中…" else "加载更早的 ${io.github.lswlc33.maibms.data.BmsRepository.EVENT_LOG_PAGE} 条",
                                        enabled = !loading && connected && canRead,
                                        onClick = { scope.launch { repo.loadMoreEventLog() } },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                CouiText(
                                    "清除设备日志 / 清零保护次数：配置 → 控制与工具（都是设备侧操作，不可恢复）",
                                    fontSize = 9.5.sp, color = COUITheme.colorScheme.labelSecondary,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 一条历史事件：序号 + 事件名 + 时间，下面一行带该事件记录的数据项 */
@Composable
private fun EventLogRow(rec: EventLogRecord) {
    val accent = when {
        SEVERE_KEYS.any { rec.eventName.contains(it) } -> COUITheme.colorScheme.error
        rec.eventName.contains("告警") -> COUITheme.colorScheme.orange
        else -> COUITheme.colorScheme.labelTertiary
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(7.dp))
            CouiText(
                "#${rec.index}", fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                color = COUITheme.colorScheme.labelSecondary,
            )
            Spacer(Modifier.width(7.dp))
            CouiText(
                rec.eventName, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                color = COUITheme.colorScheme.labelPrimary, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            CouiText(
                rec.timeText, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                color = COUITheme.colorScheme.labelSecondary,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        if (rec.items.isNotEmpty()) {
            CouiText(
                rec.items.joinToString(" · ") { "${it.name} ${it.value}" },
                fontSize = 10.5.sp, color = COUITheme.colorScheme.labelSecondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        }
    }
}

/** 保护动作计数（20 项，顺序见 EventLogCodec.counterNames）；循环次数单独高亮 */
@Composable
private fun ProtectCounterCard(counters: List<Int>) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 16.dp)) {
        CardListGroup {
            item {
                Column(Modifier.padding(16.dp)) {
                    CouiText("保护动作次数", style = COUITheme.textStyles.bodyM, color = COUITheme.colorScheme.labelPrimary)
                    val names = EventLogCodec.counterNames
        val rows = counters.indices.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        rows.forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { i ->
                                    val cycle = i == EventLogCodec.CYCLE_COUNTER_INDEX
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        CouiText(
                                            names.getOrNull(i) ?: "计数 $i",
                                            fontSize = 10.sp,
                                            fontWeight = if (cycle) FontWeight.Bold else FontWeight.Normal,
                                            color = if (cycle) COUITheme.colorScheme.primary
                                                    else COUITheme.colorScheme.labelSecondary,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        CouiText(
                                            counters[i].toString(),
                                            fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace,
                                            color = COUITheme.colorScheme.labelPrimary,
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val SEVERE_KEYS = listOf("保护", "异常", "失联", "故障", "失败", "超限", "短路")


/** COUI 卡片列表容器；内部事件数据行仍由专用密集布局渲染。 */
@Composable
private fun EventLogGroup(content: CardListGroupScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 16.dp)) {
        CardListGroup(content = content)
    }
}
