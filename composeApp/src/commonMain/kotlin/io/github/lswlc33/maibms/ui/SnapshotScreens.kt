package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.lswlc33.maibms.data.AppStore
import io.github.lswlc33.maibms.data.Bms
import io.github.lswlc33.maibms.data.BmsRepository
import io.github.lswlc33.maibms.data.BmsSnapshot
import io.github.lswlc33.maibms.data.fmt
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.ButtonDefaults as CouiButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListGroupScope
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/* ---------- S16 快照管理与预览 ---------- */

/**
 * 快照列表页：自动记录开关 + 已保存快照（点行进入预览）。
 * 预览激活期间自动连接停用直到重启（见 BmsRepository.enterPreview 的防护口）。
 */
@Composable
fun SnapshotScreen(onBack: () -> Unit, onPreviewed: () -> Unit) {
    val repo = Bms.repository
    val previewing by repo.previewActive.collectAsState()
    val previewLabel by repo.previewLabel.collectAsState()
    var snapEnabled by remember { mutableStateOf(AppStore.snapshotEnabled) }
    val snapshotRevision by AppStore.snapshotRevision.collectAsState()
    val snapshots = remember(snapshotRevision) { AppStore.loadSnapshots() }
    var pendingDelete by remember { mutableStateOf<BmsSnapshot?>(null) }
    var pendingClear by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // 操作反馈 2 秒自动清除（同 Developer 页 actionNote 的节奏）
    LaunchedEffect(note) {
        if (note != null) { kotlinx.coroutines.delay(2000); note = null }
    }

    CouiPageScaffold(
        title = "快照",
        subtitle = "连接后自动记录快照",
        onBack = onBack,
        topBarStyle = CouiTopBarStyle.Small,
        wide = isWideWindow(),
    ) { page ->
        val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
        val pagePadding = page.contentPadding
        Column(
            Modifier.fillMaxSize()
                .couiPageScroll(page)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = pagePadding.calculateLeftPadding(layoutDirection) + 12.dp,
                    top = pagePadding.calculateTopPadding(),
                    end = pagePadding.calculateRightPadding(layoutDirection) + 12.dp,
                    bottom = pagePadding.calculateBottomPadding(),
                ),
        ) {
                SnapshotGroup(title = "自动记录", tail = if (snapEnabled) "开" else "关") {
                    item(key = "snapshot-auto-record") {
                        SwitchPreference(
                            checked = snapEnabled,
                            onCheckedChange = {
                                snapEnabled = it
                                AppStore.snapshotEnabled = it
                            },
                            title = "连接后自动记录快照",
                            summary = if (snapEnabled) "连接完成同步后记录，最多 20 张" else "关闭后仍可预览已保存快照",
                        )
                    }
                }
                Column(
                    Modifier.padding(horizontal = 4.dp).padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    InfoBanner(
                        if (snapEnabled) "每次连接完成参数区同步后记录一张（同一连接只保留最新），最多 ${20} 张"
                        else "已关闭：不再自动记录，已保存的快照仍可预览",
                        kind = if (snapEnabled) "info" else "warn",
                    )
                    if (previewing) {
                        InfoBanner("正在预览快照 · ${previewLabel ?: ""}（自动连接已停用，重启应用恢复）", kind = "info")
                    }
                }
                SnapshotGroup(title = "已保存快照", tail = snapshots.size.toString()) {
                    if (snapshots.isEmpty()) {
                        item(key = "snapshot-empty") {
                            BasicComponent(
                                title = "暂无快照",
                                summary = "连接设备并完成同步后自动记录",
                                enabled = false,
                            )
                        }
                    } else {
                        snapshots.forEach { s ->
                            item(key = "snapshot-${s.id}") {
                                SnapshotRow(
                                    snapshot = s,
                                    onOpen = {
                                        scope.launch {
                                            repo.enterPreview(s)
                                            currentCoroutineContext().ensureActive()
                                            onPreviewed()
                                        }
                                    },
                                    onDelete = { pendingDelete = s },
                                )
                            }
                        }
                    }
                }
                if (snapshots.isNotEmpty()) {
                    SnapshotGroup {
                        item(key = "snapshot-clear-all") {
                            ArrowPreference(
                                title = "清空全部快照",
                                summary = "删除后不可恢复",
                                onClick = { pendingClear = true },
                            )
                        }
                    }
                }
                note?.let { InfoBanner(it, kind = "info") }
            }
        }
    pendingDelete?.let { s ->
        ConfirmDialog(
            title = "删除快照",
            body = "删除「${s.deviceName} · ${s.timeLabel}」？删除后不可恢复。",
            confirmText = "删除",
            onDismiss = { pendingDelete = null },
            onConfirm = {
                AppStore.deleteSnapshot(s.id)
                note = "已删除快照（${s.timeLabel}）"
                pendingDelete = null
            },
        )
    }
    if (pendingClear) {
        ConfirmDialog(
            title = "清空全部快照",
            body = "将删除全部 ${snapshots.size} 张快照（含各设备的），删除后不可恢复。",
            confirmText = "全部删除",
            onDismiss = { pendingClear = false },
            onConfirm = {
                AppStore.clearSnapshots()
                note = "已清空全部快照"
                pendingClear = false
            },
        )
    }
}

/** COUI 卡片列表分组，统一承载快照设置与行。 */
@Composable
private fun SnapshotGroup(
    title: String? = null,
    tail: String? = null,
    content: CardListGroupScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            PreferenceCategory(
                title = title,
                insideMargin = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 8.dp),
                endWidget = tail?.let { value ->
                    {
                        CouiText(
                            text = value,
                            style = COUITheme.textStyles.bodyS,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                },
            )
        }
        Card(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 16.dp)) {
            CardListGroup(content = content)
        }
    }
}

/** 快照列表行：COUI 标准组件承载跳转，尾部保留独立删除操作。 */
@Composable
private fun SnapshotRow(snapshot: BmsSnapshot, onOpen: () -> Unit, onDelete: () -> Unit) {
    val st = snapshot.status
    BasicComponent(
        title = snapshot.deviceName.ifBlank { "未命名设备" },
        summary = "${snapshot.timeLabel} · SOC ${st.soc}% · ${"%.1f".fmt(st.totalVoltage)}V",
        onClick = onOpen,
        endActions = {
            CouiTextButton(
                text = "删除",
                onClick = onDelete,
                colors = CouiButtonDefaults.textButtonColorsBorderless(textColor = COUITheme.colorScheme.error),
            )
        },
    )
}

/** 通用确认弹窗：删除快照/清空共用（危险操作红字确认键） */
@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AppBottomSheet(show = true, title = title, summary = body, onDismissRequest = onDismiss) {
        DialogButtonBar(
            negative = null,
            positive = DialogButtonBarAction("取消", onClick = onDismiss),
            neutral = DialogButtonBarAction(confirmText, onClick = onConfirm),
        )
    }
}
