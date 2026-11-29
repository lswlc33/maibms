package io.github.lswlc33.maibms.ui

import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListGroupScope
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            insideMargin = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 8.dp),
            endWidget = {
                CouiText(
                    text = tail,
                    fontSize = COUITheme.textStyles.bodyS.fontSize,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            },
        )
        Card(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 16.dp)) {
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
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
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

    // 一次只显示一个 Dialog，键盘与返回键不会落到下面的详情窗口。
    if (editingLevel == null) {
        BoundedSettingsDialog(onDismiss = { if (!busy) onDismiss() }) {
            val displayName = profile.displayName.takeUnless { it.equals(profile.address, ignoreCase = true) } ?: "未命名设备"
            CouiText(displayName, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                color = COUITheme.colorScheme.labelPrimary)
            CouiText("${profile.address} · ${formatShortDateTime(profile.lastConnectedAt)}",
                fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.padding(top = 3.dp))
            CouiTextField(
                value = alias,
                onValueChange = { alias = it.take(20); error = null },
                label = "备注名（留空 = 用蓝牙名）",
                singleLine = true, enabled = !busy,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            if (profile.family.usesAntProtocol) {
                Column(Modifier.padding(top = 10.dp)) {
                    CouiText("密码库 · 已记住 ${profile.passwords.size} 级", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        color = COUITheme.colorScheme.labelPrimary)
                    listOf(1, 2, 3, 4, 5, 9).forEach { lv ->
                        key(lv) {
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
            val errorColor = COUITheme.colorScheme.error
            error?.let { CouiText(it, fontSize = 11.sp, color = errorColor) }
            CouiTextButton(
                text = "删除设备",
                enabled = !busy,
                colors = ButtonDefaults.textButtonColorsBorderless(textColor = errorColor),
                onClick = onDeleteRequest,
            )
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                CouiTextButton(
                    text = "关闭",
                    enabled = !busy,
                    colors = ButtonDefaults.textButtonColorsBorderless(),
                    onClick = onDismiss,
                )
                CouiTextButton(
                    text = "保存备注",
                    enabled = !busy,
                    colors = ButtonDefaults.textButtonColorsBorderless(),
                    textStyle = TextStyle(fontWeight = FontWeight.Bold),
                    onClick = {
                        if (busy) return@CouiTextButton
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
                    },
                )
            }
        }
    }
    editingLevel?.let { lv ->
        key(profile.address, lv) {
            PasswordEditDialog(profile.address, lv, onDismiss = { editingLevel = null; onChanged() })
        }
    }
}

/** 删除确认也使用有限、可滚动的视口。 */
@Composable
private fun ConfirmDialog(title: String, body: String, confirmText: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    BoundedSettingsDialog(onDismiss = { if (!busy) onDismiss() }) {
        CouiText(title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = COUITheme.colorScheme.labelPrimary)
        CouiText(body, fontSize = 12.sp, color = COUITheme.colorScheme.labelSecondary,
            modifier = Modifier.padding(top = 8.dp))
        val errorColor = COUITheme.colorScheme.error
        error?.let { CouiText(it, fontSize = 11.sp, color = errorColor) }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.End) {
            CouiTextButton(
                text = "取消",
                enabled = !busy,
                colors = ButtonDefaults.textButtonColorsBorderless(),
                onClick = onDismiss,
            )
            CouiTextButton(
                text = confirmText,
                enabled = !busy,
                colors = ButtonDefaults.textButtonColorsBorderless(textColor = errorColor),
                textStyle = TextStyle(fontWeight = FontWeight.Bold),
                onClick = {
                    if (busy) return@CouiTextButton
                    busy = true
                    try {
                        onConfirm()
                    } catch (e: Exception) {
                        error = "删除失败 · 请重试"
                    } finally {
                        busy = false
                    }
                },
            )
        }
    }
}
