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
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Modifier
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lswlc33.maibms.data.Bms
import io.github.lswlc33.maibms.data.MockBms
import io.github.lswlc33.maibms.transport.DeviceFamily
import io.github.lswlc33.maibms.transport.LinkState
import io.github.suqi8.coui.kmp.basic.Text as CouiText

/** 新板只展示协议直接读到的参数，没有编辑、控制或保存到设备的入口。 */

@Composable
private fun ReadOnlyCouiCard(content: CardListGroupScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 16.dp)) {
        CardListGroup(content = content)
    }
}

@Composable
private fun ReadOnlyCouiSection(title: String, content: CardListGroupScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        PreferenceCategory(
            title = title,
            insideMargin = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 8.dp),
            endWidget = {
                CouiText(
                    text = "只读",
                    fontSize = COUITheme.textStyles.bodyS.fontSize,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            },
        )
        ReadOnlyCouiCard(content)
    }
}

@Composable
fun ReadOnlyBoardSettingsScreen(
    onBack: (() -> Unit)? = null,
    bottomPadding: Dp = 20.dp,
    onConnect: () -> Unit = {},
) {
    val repo = Bms.repository
    val settings by MockBms.boardSettings.collectAsState()
    val error by MockBms.readError.collectAsState()
    val family by repo.currentFamily.collectAsState()
    val link by repo.linkState.collectAsState()
    val preview by repo.previewActive.collectAsState()
    val fromCache by MockBms.paramsFromCache.collectAsState()
    var accessOpen by remember { mutableStateOf(false) }
    val connected = link == LinkState.Connected && !preview
    // COUI 官方二级页骨架：固定小标题、返回按钮、页面 backdrop 与统一内容边距。
    CouiPageScaffold(
        title = "只读参数",
        subtitle = family.label,
        onBack = onBack,
        topBarStyle = CouiTopBarStyle.Small,
        wide = isWideWindow(),
        actions = {
            CouiTextButton(
                text = "刷新",
                enabled = connected,
                colors = ButtonDefaults.textButtonColorsBorderless(),
                onClick = { repo.refreshBoardSettings() },
            )
        },
    ) { page ->
        val layoutDirection = LocalLayoutDirection.current
        val pagePadding = page.contentPadding
        Column(
            Modifier.fillMaxSize().couiPageScroll(page).verticalScroll(rememberScrollState())
                .padding(
                    start = pagePadding.calculateLeftPadding(layoutDirection) + 12.dp,
                    end = pagePadding.calculateRightPadding(layoutDirection) + 12.dp,
                    top = pagePadding.calculateTopPadding(),
                    bottom = maxOf(pagePadding.calculateBottomPadding(), bottomPadding),
                ),
        ) {
            if (preview || !connected || error != null || family == DeviceFamily.Yadi || family == DeviceFamily.Mingtang) {
                Column(
                    Modifier.padding(horizontal = 4.dp).padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (preview) InfoBanner("快照中的只读参数", kind = "info")
                    else if (!connected) InfoBanner(
                        if (fromCache) "未连接 · 显示上次成功读取的参数缓存" else "未连接设备",
                        kind = "info", action = "连接设备", onAction = onConnect,
                    )
                    error?.let { InfoBanner(it, kind = "warn") }
                    if (family == DeviceFamily.Yadi || family == DeviceFamily.Mingtang) {
                        InfoBanner(
                            if (family == DeviceFamily.Mingtang) "实验性只读接入：总压单位的公开资料有冲突，请先与原厂读数核对；尚未完成真机验证。"
                            else "实验性只读接入：仅显示有依据的基础读数，容量和状态保留原始值；尚未完成真机验证。",
                            kind = "info",
                        )
                    }
                }
            }
            if (family == DeviceFamily.Jbd) {
                ReadOnlyCouiCard {
                    item(key = "jbd-access") {
                        ArrowPreference(title = "蓝牙访问", summary = "已有密码登录", enabled = !preview,
                            onClick = { accessOpen = true })
                    }
                    item(key = "jbd-access-note") {
                        CouiText(
                            "普通模块可直接读取；需要蓝牙密码的模块可使用已有密码登录。",
                            fontSize = COUITheme.textStyles.caption.fontSize,
                            color = COUITheme.colorScheme.labelSecondary,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            if (settings.isEmpty()) {
                Column(Modifier.padding(horizontal = 4.dp).padding(bottom = 16.dp)) {
                    InfoBanner(
                        if (connected) "等待设备返回可直接读取的参数…" else "连接后自动读取参数", kind = "info",
                    )
                }
            }
            settings.groupBy { it.group }.forEach { (group, rows) ->
                ReadOnlyCouiSection(group) {
                    rows.forEach { row ->
                        item(key = row.key) {
                            BasicComponent(
                                title = row.name,
                                endActions = {
                                    CouiText(
                                        listOf(row.value, row.unit).filter { it.isNotBlank() }.joinToString(" "),
                                        color = COUITheme.colorScheme.labelSecondary,
                                    )
                                },
                            )
                        }
                    }
                }
            }
            CouiText(
                if (family == DeviceFamily.Jbd)
                    "保护阈值需进入工厂模式，本应用不读取这部分。只读接入不修改参数、MOS 或设备密码。"
                else "仅显示设备实际返回的参数，不发送控制、校准或保存命令。",
                fontSize = COUITheme.textStyles.caption.fontSize, color = COUITheme.colorScheme.labelSecondary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
    }
    if (accessOpen) {
        val saved = remember { repo.boardAccessFor() }
        var password by remember { mutableStateOf(saved.first) }
        var mac by remember { mutableStateOf(saved.second) }
        var validation by remember { mutableStateOf<String?>(null) }
        AppDialog(
            onDismiss = { accessOpen = false },
            actions = {
                DialogButtonBar(
                    negative = DialogButtonBarAction("清除本机凭据", onClick = { repo.setBoardAccess("", ""); accessOpen = false }),
                    positive = DialogButtonBarAction(
                        if (connected) "登录并读取" else "保存到本机",
                        enabled = password.length == 6,
                        recommended = true,
                        onClick = {
                            if (password.length == 6 && repo.setBoardAccess(password, mac)) accessOpen = false
                            else validation = "请输入 6 位 ASCII 密码；MAC 可留空，填写时需完整地址"
                        },
                    ),
                )
            },
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CouiText("嘉佰达蓝牙访问", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                CouiText("仅在本机记住已有凭据，用于连接登录，不改设备密码。若模块要求系统配对，请先在系统蓝牙中完成配对。", fontSize = 12.sp)
                CouiTextField(password, { password = it }, label = "已有蓝牙密码（6 位字符）",
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth())
                CouiTextField(mac, { mac = it }, label = "模块 MAC（可选，旧挑战模块需要）", singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                CouiText("可先只填写密码；旧挑战登录才需要从标签或原厂 App 取得真实 MAC。", fontSize = 10.sp)
                validation?.let { CouiText(it, color = COUITheme.colorScheme.error, fontSize = 11.sp) }
            }
        }
    }
}
