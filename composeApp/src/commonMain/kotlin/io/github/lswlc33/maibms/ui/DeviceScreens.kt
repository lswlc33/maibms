package io.github.lswlc33.maibms.ui

import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListGroupScope
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.lswlc33.maibms.data.AppStore
import io.github.lswlc33.maibms.data.Bms
import io.github.lswlc33.maibms.data.DeviceProfile
import io.github.lswlc33.maibms.data.DeviceProfiles
import io.github.lswlc33.maibms.data.formatShortDateTime
import io.github.suqi8.coui.kmp.basic.Text as CouiText

/* ---------- S17 历史设备（档案 + 自动重连目标 + 按设备密码） ---------- */

/** 历史连接列表：只能通过连接设备自动入列；这里负责编辑备注/管密码/删设备/选重连目标。 */

@Composable
private fun DeviceCouiSection(title: String, tail: String, content: CardListGroupScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        PreferenceCategory(
            title = title,
            endWidget = {
                CouiText(
                    text = tail,
                    fontSize = COUITheme.textStyles.bodyS.fontSize,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            },
        )
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            CardListGroup(content = content)
        }
    }
}

@Composable
fun DeviceScreen(onBack: () -> Unit) {
    val repo = Bms.repository
    // profiles 从 KV 读，改动后整表刷新
    var profiles by remember { mutableStateOf(DeviceProfiles.all()) }
    var autoTarget by remember { mutableStateOf(AppStore.autoConnectAddress) }
    var detailFor by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<DeviceProfile?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val lastAddress = AppStore.savedAddress

    fun refresh() {
        profiles = DeviceProfiles.all()
        autoTarget = AppStore.autoConnectAddress
        if (profiles.none { it.address == detailFor }) detailFor = null
    }
    LaunchedEffect(note) {
        if (note != null) { kotlinx.coroutines.delay(2000); note = null }
    }

    CouiPageScaffold(
        title = "历史设备",
        subtitle = "连接过的设备自动入列",
        onBack = onBack,
        topBarStyle = CouiTopBarStyle.Small,
        wide = isWideWindow(),
    ) { page ->
        Column(
            Modifier.fillMaxSize().couiPageScroll(page).verticalScroll(rememberScrollState())
                .padding(page.contentPadding),
        ) {
            DeviceCouiSection("自动重连", tail = "启动时回连") {
            // 默认 = 上次连接；也可以从历史列表里指定固定目标
            item(key = "auto-default") {
                AutoRow(
                    title = "上次连接（默认）",
                    selected = autoTarget == null,
                    onClick = { AppStore.autoConnectAddress = null; refresh() },
                )
            }
            profiles.forEach { p ->
                item(key = "auto-${p.address}") {
                    AutoRow(
                        title = p.displayName,
                        subtitle = p.address,
                        selected = autoTarget == p.address,
                        onClick = { AppStore.autoConnectAddress = p.address; refresh(); note = "自动重连目标：${p.displayName}" },
                    )
                }
            }
        }
        DeviceCouiSection("历史设备", tail = profiles.size.toString()) {
            if (profiles.isEmpty()) {
                item(key = "history-empty") {
                    BasicComponent(title = "暂无历史设备", summary = "从首页「＋」扫描连接后自动记录")
                }
            } else {
                profiles.sortedByDescending { it.lastConnectedAt }.forEach { p ->
                    item(key = p.address) {
                        DeviceRow(
                            profile = p,
                            isLast = p.address == lastAddress,
                            onClick = { detailFor = p.address },
                        )
                    }
                }
            }
        }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                InfoBanner(
                    "删除设备会连同其密码与数据快照一并清除；自动重连目标被删后回退为上次连接",
                    kind = "warn", action = "了解", rememberKey = "device-delete-warning",
                )
                note?.let { InfoBanner(it, kind = "info") }
            }
        }

        profiles.firstOrNull { it.address == detailFor }?.let { p ->
        key(p.address) {
            DeviceDetailDialog(
                profile = p,
                onDismiss = { detailFor = null },
                onChanged = { refresh() },
                onDeleteRequest = { detailFor = null; pendingDelete = p },
            )
        }
    }
        pendingDelete?.let { p ->
            ConfirmDialog(
                title = "删除设备",
                body = "删除「${p.displayName}」？\n该设备保存的密码与全部数据快照将一并删除。",
                confirmText = "删除",
                onDismiss = { pendingDelete = null },
                onConfirm = {
                    repo.deleteDevice(p.address)
                    refresh()
                    note = "已删除 ${p.displayName}"
                    pendingDelete = null
                },
            )
        }
    }
}

/** 自动重连选择行（单选，不进详情） */
@Composable
private fun AutoRow(title: String, subtitle: String? = null, selected: Boolean, onClick: () -> Unit) {
    RadioButtonPreference(
        title = title,
        summary = subtitle?.takeUnless { it.equals(title, ignoreCase = true) },
        selected = selected,
        onClick = onClick,
    )
}

/** 历史设备列表行：显示名 + 摘要，点行进详情 */
@Composable
private fun DeviceRow(profile: DeviceProfile, isLast: Boolean, onClick: () -> Unit) {
    val summary = buildList {
        if (isLast) add("上次连接")
        if (!profile.address.equals(profile.displayName, ignoreCase = true)) add(profile.address)
        add(formatShortDateTime(profile.lastConnectedAt))
        add(if (!profile.family.usesAntProtocol) profile.family.label else "密码 ${profile.passwords.size} 级")
    }.joinToString(" · ")
    ArrowPreference(title = profile.displayName, summary = summary, onClick = onClick)
}

/** 设备详情：按地址重取最新档案，改备注/密码后不持有旧快照。 */
@Composable
private fun DeviceDetailDialog(
    profile: DeviceProfile,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    var alias by remember(profile.address, profile.alias) { mutableStateOf(profile.alias ?: "") }
    var editingLevel by remember(profile.address) { mutableStateOf<Int?>(null) }
    var busy by remember(profile.address) { mutableStateOf(false) }
    var error by remember(profile.address) { mutableStateOf<String?>(null) }

    fun saveAlias() {
        if (busy) return
        busy = true
        try {
            DeviceProfiles.rename(profile.address, alias)
            onChanged()
            // 保持详情打开，新档案立即更新标题与摘要。
        } catch (e: Exception) {
            error = "保存备注失败 · 请重试"
        } finally {
            busy = false
        }
    }

    // 一次只显示一个弹层，键盘与返回键不会落到下面的详情面板。
    if (editingLevel == null) {
        val displayName = profile.displayName.takeUnless { it.equals(profile.address, ignoreCase = true) } ?: "未命名设备"
        AppBottomSheet(
            show = true,
            showInMaxHeight = true,
            title = displayName,
            summary = "${profile.address} · ${formatShortDateTime(profile.lastConnectedAt)}",
            onDismissRequest = { if (!busy) onDismiss() },
        ) {
            Column(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxWidth().weight(1f)
                        .verticalScroll(rememberScrollState()).testTag("device-detail-content"),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 16.dp)) {
                        CouiTextField(
                            value = alias,
                            onValueChange = { alias = it.take(20); error = null },
                            label = "备注名（留空 = 用蓝牙名）",
                            singleLine = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().testTag("device-alias-input"),
                        )
                        error?.let {
                            CouiText(
                                it,
                                style = COUITheme.textStyles.bodyS,
                                color = COUITheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    if (profile.family.usesAntProtocol) {
                        DeviceCouiSection("密码库", tail = "已记住 ${profile.passwords.size} 级") {
                            listOf(1, 2, 3, 4, 5, 9).forEach { lv ->
                                item(key = "password-$lv") {
                                    val saved = profile.passwords[lv]
                                    ArrowPreference(
                                        title = if (lv == 9) "9 级厂家" else "$lv 级",
                                        summary = if (saved != null) "••••••••" else "未设置",
                                        enabled = !busy,
                                        onClick = { editingLevel = lv },
                                    )
                                }
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().testTag("device-detail-actions")) {
                    DialogButtonBar(
                        negative = DialogButtonBarAction("关闭", enabled = !busy, onClick = onDismiss),
                        positive = DialogButtonBarAction(
                            "保存备注", enabled = !busy, recommended = true, onClick = ::saveAlias,
                        ),
                        neutral = DialogButtonBarAction("删除设备", enabled = !busy, onClick = onDeleteRequest),
                    )
                }
            }
        }
    }
    editingLevel?.let { lv ->
        key(profile.address, lv) {
            PasswordEditDialog(profile.address, lv, onDismiss = { editingLevel = null; onChanged() })
        }
    }
}

/** 短确认使用原生对话框，危险操作保留防重复提交与失败反馈。 */
@Composable
private fun ConfirmDialog(title: String, body: String, confirmText: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun confirm() {
        if (busy) return
        busy = true
        try {
            onConfirm()
        } catch (e: Exception) {
            error = "删除失败 · 请重试"
        } finally {
            busy = false
        }
    }

    AppModalDialog(
        title = title,
        summary = body,
        onDismiss = { if (!busy) onDismiss() },
        actions = {
            DialogButtonBar(
                negative = DialogButtonBarAction("取消", enabled = !busy, onClick = onDismiss),
                positive = null,
                neutral = DialogButtonBarAction(confirmText, enabled = !busy, onClick = ::confirm),
            )
        },
    ) {
        error?.let { CouiText(it, style = COUITheme.textStyles.bodyS, color = COUITheme.colorScheme.error) }
    }
}
