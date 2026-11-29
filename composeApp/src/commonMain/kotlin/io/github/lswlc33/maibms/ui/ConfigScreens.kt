package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lswlc33.maibms.data.BmsRepository
import io.github.lswlc33.maibms.data.MockBms
import io.github.lswlc33.maibms.data.fmt
import io.github.lswlc33.maibms.protocol.ControlCmd
import io.github.lswlc33.maibms.protocol.ParamTable
import io.github.lswlc33.maibms.protocol.Perm
import io.github.lswlc33.maibms.protocol.ResultCodes
import io.github.lswlc33.maibms.protocol.WriteAccess
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentDefaults
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults as CouiButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListGroupScope
import io.github.suqi8.coui.kmp.basic.ExpandableGroupContent
import io.github.suqi8.coui.kmp.basic.ExpandableGroupArrow
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference
import io.github.suqi8.coui.kmp.theme.COUITheme

@Composable
private fun ConfigCouiSection(
    title: String? = null,
    tail: String? = null,
    content: CardListGroupScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) SectionHeader(title, tail)
        Card(Modifier.fillMaxWidth()) {
            CardListGroup(content = content)
        }
    }
}

@Composable
private fun ConfigWriteAccessTrailing(
    level: Int,
    access: WriteAccess,
    onClick: () -> Unit,
) {
    val foreground = when (access) {
        WriteAccess.EDIT -> COUITheme.colorScheme.green
        WriteAccess.READ_ONLY -> warnPair().second
        WriteAccess.DENIED -> COUITheme.colorScheme.labelSecondary
    }
    val levelText = if (level <= 0) "未校验" else "$level 级"
    CouiButton(
        minWidth = 0.dp,
        minHeight = 40.dp,
        insideMargin = PaddingValues(horizontal = 8.dp),
        colors = CouiButtonDefaults.buttonColors(color = androidx.compose.ui.graphics.Color.Transparent),
        onClick = onClick,
    ) {
        CouiText(
            "${access.label} · $levelText",
            style = COUITheme.textStyles.bodyS,
            color = foreground,
            maxLines = 1,
        )
    }
}

private fun CardListGroupScope.configArrow(
    key: String,
    title: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    item(key = key) {
        ArrowPreference(title = title, enabled = enabled, onClick = onClick)
    }
}

private fun CardListGroupScope.controlCommandPreference(
    title: String,
    cmd: Int,
    fire: (Int) -> Boolean,
    danger: Boolean = false,
) {
    item(key = cmd) {
        ArrowPreference(
            title = title,
            titleColor = BasicComponentDefaults.titleColor(
                color = if (danger) COUITheme.colorScheme.error else COUITheme.colorScheme.labelPrimary,
            ),
            // 只读或忙时仍可点，由 fire 说明拒绝原因，不进入命令确认。
            onClick = { fire(cmd) },
        )
    }
}

/* ---------- S05 配置主页 ---------- */

@Composable
fun ConfigHomeScreen(
    onOpenGroup: (Int) -> Unit,
    onOpenTools: () -> Unit,
    onOpenPerm: () -> Unit = {},
    bottomPadding: androidx.compose.ui.unit.Dp = 20.dp,
    onConnect: () -> Unit = {},
) {
    // 这三页只用到权限等级：收整份 status 会让上百行参数/控制项每拍重组一次（见 MockBms.permissionLevel）
    val permissionLevel by MockBms.permissionLevel.collectAsState(initial = MockBms.status.value.permissionLevel)
    val previewing by io.github.lswlc33.maibms.data.Bms.repository.previewActive.collectAsState()
    val live by MockBms.liveParams.collectAsState()
    val reading by MockBms.paramsReading.collectAsState()
    val fromCache by MockBms.paramsFromCache.collectAsState()
    val link by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
    val connected = link == io.github.lswlc33.maibms.transport.LinkState.Connected
    ScreenScaffold(
        title = "配置",
        // 摘要标明数据来源；连接与读取状态由顶部提示承载。
        subtitle = when {
            previewing -> "保护板参数 · 快照预览（只读）"
            live.isEmpty() -> "保护板参数 · 连接后读取"
            fromCache -> "保护板参数 · 缓存 ${live.size} 项（上次成功连接）"
            else -> "保护板参数 · 已读回 ${live.size} 项"
        },
        bottomPadding = bottomPadding,
        // 状态与等级合为单个同字号入口，点击后校验权限。
        trailing = { ConfigWriteAccessTrailing(permissionLevel, WriteAccess.of(permissionLevel, connected), onOpenPerm) },
        topNotice = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UnconfirmedWriteBanner()
                when {
                    previewing -> InfoBanner("快照预览 · 参数仅供查看，连接设备后才能修改", kind = "info")
                    // 未连接但有缓存：配置项不是实时数据，显示上次成功连接的设置项（只读），横幅说清来源
                    !connected && fromCache && live.isNotEmpty() ->
                        InfoBanner("未连接保护板 · 以下为「${MockBms.deviceLabel}」上次成功连接的配置缓存（只读）", kind = "info", action = "连接设备", onAction = onConnect)
                    !connected -> InfoBanner("未连接保护板 · 连接后可读取和修改参数", kind = "warn", action = "连接设备", onAction = onConnect)
                    reading -> InfoBanner("正在读取参数区…", kind = "info")
                    live.isEmpty() -> InfoBanner(
                        if (permissionLevel < Perm.READ_PARAM_MIN_LEVEL)
                            "当前权限不足：读参数区需 ${Perm.READ_PARAM_MIN_LEVEL} 级及以上"
                        else "未读到参数：设备尚未返回数据，请稍后重试或检查连接",
                        kind = "warn", action = if (permissionLevel < Perm.READ_PARAM_MIN_LEVEL) "去校验" else null,
                        onAction = onOpenPerm,
                    )
                }
                // 只读时把「为什么改不了」讲清楚，并给一条去校验的直达路
                if (connected && !previewing && !Perm.canWrite(permissionLevel)) {
                    InfoBanner(
                        "当前 ${permissionLevel} 级只读：参数只能查看，写入需 ${Perm.WRITE_MIN_LEVEL} 级及以上",
                        kind = "warn", action = "去校验", onAction = onOpenPerm,
                    )
                }
            }
        },
    ) {
        ConfigCouiSection("控制与工具") {
            configArrow(key = "tools-mos", title = "MOS 开关 / 强制充电", onClick = onOpenTools)
            configArrow(key = "tools-chemistry", title = "化学体系预设", onClick = onOpenTools)
            configArrow(key = "tools-reset", title = "清零 / 蓝牙 / 恢复出厂", onClick = onOpenTools)
        }
        ConfigCouiSection("保护参数", "4 组") {
            ParamTable.groups.take(4).forEachIndexed { i, g ->
                configArrow(key = "protect-$i", title = g.first, onClick = { onOpenGroup(i) })
            }
        }
        ConfigCouiSection("电池组与系统", "2 组") {
            ParamTable.groups.take(6).drop(4).forEachIndexed { i, g ->
                configArrow(key = "system-$i", title = g.first, onClick = { onOpenGroup(i + 4) })
            }
        }
        ConfigCouiSection("其他与厂家参数", "2 组") {
            ParamTable.groups.drop(6).forEachIndexed { i, g ->
                configArrow(key = "other-$i", title = g.first, onClick = { onOpenGroup(i + 6) })
            }
        }
    }
}

/* ---------- S06 参数分组页（真机取真值，演示取内置值） ---------- */

@Composable
fun ParamGroupScreen(
    groupIndex: Int,
    onBack: () -> Unit,
    onEdit: (io.github.lswlc33.maibms.data.ParamItem) -> Unit,
    onOpenPerm: () -> Unit = {},
    onSave: () -> Unit = {},
    onConnect: () -> Unit = {},
) {
    val groups = ParamTable.groups
    val (groupName, range) = groups.getOrElse(groupIndex) { groups[0] }
    val defs = ParamTable.defs.filter { it.addr in range }
    val live by MockBms.liveParams.collectAsState()
    val reading by MockBms.paramsReading.collectAsState()
    val usingReal by MockBms.usingRealBle.collectAsState()
    val fromCache by MockBms.paramsFromCache.collectAsState()
    val previewing by io.github.lswlc33.maibms.data.Bms.repository.previewActive.collectAsState()
    // 这三页只用到权限等级：收整份 status 会让上百行参数/控制项每拍重组一次（见 MockBms.permissionLevel）
    val permissionLevel by MockBms.permissionLevel.collectAsState(initial = MockBms.status.value.permissionLevel)
    val link by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
    val connected = link == io.github.lswlc33.maibms.transport.LinkState.Connected
    val access = WriteAccess.of(permissionLevel, connected)
    val busy by MockBms.modifying.collectAsState()
    val unsaved by MockBms.unsavedWriteError.collectAsState()

    /**
     * 一律以 ParamTable 的地址为准取值（真机=读回区，演示=虚拟引擎参数区）。
     * 早先演示模式按 `MockBms.paramGroups` 的名字取值，而那张表的地址与 docs 附录A 对不上
     * （均衡组把 140/142 标成了启动/结束压差），会张冠李戴，已废弃这条路径。
     */
    fun itemOf(d: io.github.lswlc33.maibms.protocol.ParamDef): io.github.lswlc33.maibms.data.ParamItem {
        return io.github.lswlc33.maibms.data.ParamItem(
            name = d.name,
            value = ParamTable.format(live, d),
            unit = d.unit,
            addr = "0x%X".fmt(d.addr),
            scale = if (d.scale >= 1000) "1e${d.scale.toLong().toString().length - 1}" else d.scale.toLong().toString(),
            range = ParamTable.rangeText(d),
        )
    }

    ScreenScaffold(
        title = groupName,
        subtitle = "${defs.size} 项参数 · 点击条目查看或编辑",
        onBack = onBack,
        trailing = { ConfigWriteAccessTrailing(permissionLevel, access, onOpenPerm) },
        topNotice = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UnconfirmedWriteBanner()
                when {
                    previewing -> InfoBanner("快照预览 · 参数仅供查看，连接设备后才能修改", kind = "info")
                    !connected && fromCache && live.isNotEmpty() ->
                        InfoBanner("未连接保护板 · 以下为「${MockBms.deviceLabel}」上次成功连接的配置缓存（只读）", kind = "info", action = "连接设备", onAction = onConnect)
                    !connected -> InfoBanner("未连接保护板 · 当前参数仅供查看（无数据则为 --）", kind = "warn", action = "连接设备", onAction = onConnect)
                    reading -> InfoBanner("读取中…", kind = "info")
                    usingReal && live.isEmpty() -> InfoBanner(
                        if (permissionLevel < Perm.READ_PARAM_MIN_LEVEL)
                            "保护参数区未读到数据：读参数需 ${Perm.READ_PARAM_MIN_LEVEL} 级及以上权限"
                        else "保护参数区尚未返回数据，请稍后重试或检查设备连接",
                        kind = "warn", action = if (permissionLevel < Perm.READ_PARAM_MIN_LEVEL) "去校验" else null,
                        onAction = onOpenPerm,
                    )
                }
            }
        },
    ) {
        ConfigCouiSection {
            defs.forEach { d ->
                item(key = d.addr) {
                    val param = itemOf(d)
                    val shown = if (d.unit.isBlank()) param.value else "${param.value} ${d.unit}"
                    // 编辑和只读预览共用入口；只读参数仍可点开查看。
                    BasicComponent(
                        title = d.name,
                        summary = if (d.readOnly) "只读" else null,
                        endActions = { CouiText(shown, color = COUITheme.colorScheme.labelSecondary) },
                        onClick = { onEdit(param) },
                    )
                }
            }
            if (defs.isEmpty()) {
                item(key = "empty") { BasicComponent(title = "该分组暂未定义条目") }
            }
        }
        val writeCode by MockBms.lastWriteResult.collectAsState()
        val writeDetail by MockBms.lastWriteDetail.collectAsState()
        if (writeCode != -1) {
            val ok = ResultCodes.writeOk(writeCode)
            val head = when (writeCode) {
                -2 -> "写参数：未收到应答"
                -3 -> "写参数：结果未确认"
                // -4/-5 是仓库侧的新结论：写进临时区 ≠ 已保存；会话结束则是没写成
                BmsRepository.WRITE_SAVE_FAILED -> "写参数：已写入但未保存"
                BmsRepository.WRITE_SESSION_ENDED -> "写参数：连接已断开"
                else -> "写参数结果：${ResultCodes.writeResult(writeCode)}"
            }
            InfoBanner(head + (writeDetail?.let { "（$it）" } ?: ""), kind = if (ok) "info" else "err")
        }
        if (busy) InfoBanner("正在提交修改，请等待设备确认…", kind = "info")
        // 未连接与未读回状态由顶部提示说明，不在列表尾部重复权限原因。
        if (!connected || (usingReal && live.isEmpty() && !reading)) return@ScreenScaffold
        when (access) {
            WriteAccess.EDIT ->
                InfoBanner("点条目修改，设备确认完整后自动保存", kind = "info", action = if (busy || unsaved != null) null else "保存修改", onAction = { if (!busy && unsaved == null) onSave() })
            WriteAccess.READ_ONLY -> InfoBanner(
                "当前 ${permissionLevel} 级只读 · 写入需 ${Perm.WRITE_MIN_LEVEL} 级及以上权限",
                kind = "warn", action = "去校验", onAction = onOpenPerm,
            )
            WriteAccess.DENIED -> InfoBanner(
                "权限不足（当前 ${permissionLevel} 级）· 读参数区需 ${Perm.READ_PARAM_MIN_LEVEL} 级、写入需 ${Perm.WRITE_MIN_LEVEL} 级",
                kind = "warn", action = "去校验", onAction = onOpenPerm,
            )
        }
    }
}

/* ---------- S08 控制与工具（全部命令号直达，不做名称反查） ---------- */

@Composable
fun ControlToolsScreen(
    onBack: () -> Unit,
    onCommand: (Int) -> Unit,
    onOpenPerm: () -> Unit = {},
    onConnect: () -> Unit = {},
) {
    val chargeOn by MockBms.chargeSwitch.collectAsState()
    val dischargeOn by MockBms.dischargeSwitch.collectAsState()
    val balanceOn by MockBms.balanceSwitch.collectAsState()
    // 这三页只用到权限等级：收整份 status 会让上百行参数/控制项每拍重组一次（见 MockBms.permissionLevel）
    val permissionLevel by MockBms.permissionLevel.collectAsState(initial = MockBms.status.value.permissionLevel)
    val link by remember { io.github.lswlc33.maibms.data.Bms.repository.linkState }.collectAsState()
    val connected = link == io.github.lswlc33.maibms.transport.LinkState.Connected
    val access = WriteAccess.of(permissionLevel, connected)
    val canWrite = access == WriteAccess.EDIT
    val busy by MockBms.modifying.collectAsState()
    val hasData by remember { MockBms.status.map { it.hasData }.distinctUntilChanged() }
        .collectAsState(initial = MockBms.status.value.hasData)
    val toggleEnabled = canWrite && hasData && !busy
    val previewing by io.github.lswlc33.maibms.data.Bms.repository.previewActive.collectAsState()
    // 只读时点了开关/命令不是静默无反应，而是当场说明原因
    var deniedNote by remember { mutableStateOf<String?>(null) }

    /** 统一入口：权限不够只提示、不发帧；确认弹窗关掉后由 0x61 结果与实时帧驱动开关状态 */
    val fire: (Int) -> Boolean = { cmd ->
        val reason = when {
            !connected -> "未连接保护板，请先连接设备"
            busy -> "正在提交修改，请等待设备确认"
            !canWrite -> "需 ${Perm.WRITE_MIN_LEVEL} 级及以上权限（当前 ${permissionLevel} 级）"
            ControlCmd.isToggle(cmd) && !hasData -> "尚未收到实时数据，开关状态未知"
            else -> null
        }
        if (reason != null) {
            // 离线原因由顶部常驻提示承载，不另存一条重复提示。
            deniedNote = if (connected) "${ControlCmd.name(cmd)}：$reason" else null
            false
        } else {
            deniedNote = null
            onCommand(cmd)
            true
        }
    }

    ScreenScaffold(
        title = "控制与工具",
        subtitle = "全部命令执行前需确认 · 高危项需输入确认",
        onBack = onBack,
        trailing = { ConfigWriteAccessTrailing(permissionLevel, access, onOpenPerm) },
        topNotice = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UnconfirmedWriteBanner()
                if (previewing) {
                    InfoBanner("快照预览 · 控制命令需要先连接设备", kind = "info")
                } else if (!connected) {
                    InfoBanner("未连接保护板 · 控制命令需要先连上设备", kind = "warn", action = "连接设备", onAction = onConnect)
                } else if (!canWrite) {
                    InfoBanner(
                        "当前 ${permissionLevel} 级只读 · 控制命令需 ${Perm.WRITE_MIN_LEVEL} 级及以上权限",
                        kind = "warn", action = "去校验", onAction = onOpenPerm,
                    )
                }
                if (busy) InfoBanner("正在提交修改，请等待设备确认…", kind = "info")
                else if (connected && !previewing && !hasData) InfoBanner("尚未收到实时数据 · 开关状态未知，暂不可切换", kind = "info")
                if (connected && !previewing) deniedNote?.let { InfoBanner(it, kind = "warn") }
            }
        },
    ) {
        ConfigCouiSection("开关控制", tail = "设备回执确认") {
            // 开关做小了，整行也做成可点，触摸目标才够（点哪都能切）。
            // 只读时不能只翻本地开关：设备没收到命令，界面却变了（实时帧下一拍会把它拨回来）
            // 本地开关不乐观翻转：fire 只负责弹确认，真正的状态变化由设备 0x61 结果 +
            // 下一拍实时帧驱动（确认弹窗还开着时先翻状态，取消后要等一拍才被拨回）
            val toggleCharge: (Boolean) -> Unit = { on ->
                fire(if (on) ControlCmd.CHARGE_ON else ControlCmd.CHARGE_OFF)
            }
            val toggleDischarge: (Boolean) -> Unit = { on ->
                fire(if (on) ControlCmd.DISCHARGE_ON else ControlCmd.DISCHARGE_OFF)
            }
            val toggleBalance: (Boolean) -> Unit = { on ->
                fire(if (on) ControlCmd.BALANCE_ON else ControlCmd.BALANCE_OFF)
            }
            item(key = "charge-switch") {
                SwitchSettingRow(
                    title = "充电开关",
                    checked = chargeOn,
                    enabled = toggleEnabled,
                    unknown = !hasData,
                    onChange = toggleCharge,
                )
            }
            item(key = "discharge-switch") {
                SwitchSettingRow(
                    title = "放电开关",
                    checked = dischargeOn,
                    enabled = toggleEnabled,
                    unknown = !hasData,
                    onChange = toggleDischarge,
                )
            }
            item(key = "balance-switch") {
                SwitchSettingRow(
                    title = "均衡开关",
                    checked = balanceOn,
                    enabled = toggleEnabled,
                    unknown = !hasData,
                    onChange = toggleBalance,
                )
            }
            controlCommandPreference("强制开启充电", ControlCmd.FORCE_CHARGE, fire)
        }
        // 预设是整片重写保护阈值，改完必须保存才生效
        ConfigCouiSection("化学体系预设", tail = "整片覆盖阈值") {
            controlCommandPreference("钛锂预设", ControlCmd.PRESET_TITANATE, fire, danger = true)
            controlCommandPreference("三元预设", ControlCmd.PRESET_TERNARY, fire, danger = true)
            controlCommandPreference("铁锂预设", ControlCmd.PRESET_LIFEPO4, fire, danger = true)
            controlCommandPreference("钠电预设", ControlCmd.PRESET_SODIUM, fire, danger = true)
        }
        ConfigCouiSection("校准与维护") {
            controlCommandPreference("保存应用参数", ControlCmd.SAVE_PARAMS, fire)
            controlCommandPreference("电流归零", ControlCmd.CURRENT_ZERO, fire, danger = true)
            controlCommandPreference("重启系统", ControlCmd.RESTART, fire, danger = true)
            controlCommandPreference("蜂鸣器开", ControlCmd.BUZZER_ON, fire)
            controlCommandPreference("蜂鸣器关", ControlCmd.BUZZER_OFF, fire)
        }
        ConfigCouiSection("清零类操作", tail = "数据不可恢复") {
            controlCommandPreference("清除系统日志", ControlCmd.CLEAR_LOG, fire, danger = true)
            controlCommandPreference("清总放电容量", ControlCmd.CLEAR_DISCHARGE_CAP, fire, danger = true)
            controlCommandPreference("清总充电容量", ControlCmd.CLEAR_CHARGE_CAP, fire, danger = true)
            controlCommandPreference("清总放电时间", ControlCmd.CLEAR_DISCHARGE_TIME, fire, danger = true)
            controlCommandPreference("清总充电时间", ControlCmd.CLEAR_CHARGE_TIME, fire, danger = true)
            controlCommandPreference("清零运行时间", ControlCmd.CLEAR_RUNTIME, fire, danger = true)
            controlCommandPreference("清零保护次数", ControlCmd.CLEAR_PROTECT_COUNT, fire, danger = true)
        }
        ConfigCouiSection("蓝牙") {
            controlCommandPreference("蓝牙初始化", ControlCmd.BT_INIT, fire, danger = true)
            controlCommandPreference("蓝牙打开", ControlCmd.BT_OPEN, fire)
            controlCommandPreference("蓝牙关闭", ControlCmd.BT_CLOSE, fire, danger = true)
        }
        ConfigCouiSection("高危", tail = "慎用") {
            controlCommandPreference("恢复出厂设置", ControlCmd.FACTORY_RESET, fire, danger = true)
            controlCommandPreference("恢复厂家设置", ControlCmd.FACTORY_VENDOR_RESET, fire, danger = true)
            controlCommandPreference("关闭系统（断电）", ControlCmd.POWER_OFF, fire, danger = true)
        }
        // 命令结果回显：0x61 应答码表与控制开关不同，必须显式告诉用户成没成。
        // 开关类命令由实时帧就地反映，这里不再重复报（否则每次拨开关都弹一条）
        val ctrl by MockBms.lastControlResult.collectAsState()
        val detail by MockBms.lastWriteDetail.collectAsState()
        ctrl?.let { (cmd, code) ->
            if (!ControlCmd.isToggle(cmd) || code != 1) {
                InfoBanner(
                    "${ControlCmd.name(cmd)}：${if (code <= 0) detail ?: ResultCodes.controlResult(code) else ResultCodes.controlResult(code)}",
                    kind = if (code == 1) "info" else "err",
                )
            }
        }
    }
}

/* ---------- S07 参数编辑弹窗（只读时同一弹窗降级为预览） ---------- */

@Composable
private fun UnconfirmedWriteBanner() {
    val error by MockBms.unsavedWriteError.collectAsState()
    error?.let { InfoBanner(it, kind = "err") }
}

@Composable
fun ParamEditDialog(
    item: io.github.lswlc33.maibms.data.ParamItem,
    onDismiss: () -> Unit,
    onWrite: (Int) -> Unit = {},
    /** 只读预览：隐藏输入与写入按钮，技术诊断信息需显式展开 */
    readOnly: Boolean = false,
    /** 只读原因（权限不足 / 参数本身是设备状态量） */
    readOnlyNote: String? = null,
    /** 只读时给的「去校验」直达（参数本身只读则不给） */
    onOpenPerm: (() -> Unit)? = null,
) {
    val addrInt = item.addr.removePrefix("0x").removePrefix("0X").toIntOrNull(16) ?: -1
    val def = ParamTable.byAddr(addrInt)
    val params by MockBms.liveParams.collectAsState()
    val busy by MockBms.modifying.collectAsState()
    val permissionLevel by MockBms.permissionLevel.collectAsState(initial = MockBms.status.value.permissionLevel)
    val link by io.github.lswlc33.maibms.data.Bms.repository.linkState.collectAsState()
    val connected = link == io.github.lswlc33.maibms.transport.LinkState.Connected
    val currentRaw = def?.let { ParamTable.rawFromParams(params, it) }
    val currentValue = if (def != null && currentRaw != null) ParamTable.formatRaw(currentRaw.toInt(), def) else item.value
    var input by remember(item.addr) { mutableStateOf(currentValue.takeIf { it.toDoubleOrNull()?.isFinite() == true } ?: "") }
    var pickedRaw by remember(item.addr) { mutableStateOf(currentRaw) }
    var submitted by remember(item.addr) { mutableStateOf(false) }
    var advancedInfo by remember(item.addr) { mutableStateOf(false) }
    val dict = def?.dict
    val preview = readOnly || def?.readOnly == true || def == null
    val denial = when {
        def == null -> "未知参数地址，不能直接写入"
        def.readOnly -> def.note ?: "该参数由设备维护，只能读取"
        !connected -> "未连接保护板，当前只能查看缓存"
        !Perm.canWrite(permissionLevel) -> "当前 ${permissionLevel} 级只读，写入需 ${Perm.WRITE_MIN_LEVEL} 级及以上权限"
        readOnly -> readOnlyNote ?: "只读参数"
        else -> null
    }
    val parsed = if (dict == null) ParamTable.parseInput(addrInt, input) else {
        val raw = pickedRaw?.toInt()
        if (raw == null) io.github.lswlc33.maibms.protocol.ParamParseResult(error = "请选择参数取值")
        else io.github.lswlc33.maibms.protocol.ParamParseResult(
            rawValue = raw,
            error = ParamTable.validateRaw(addrInt, raw),
            actualValue = def?.let { ParamTable.formatRaw(raw, it) },
        )
    }
    val error = denial ?: parsed.error
    val changed = parsed.rawValue != null && parsed.rawValue != currentRaw?.toInt()
    val canSubmit = !preview && !busy && !submitted && changed && error == null

    AppModalDialog(
        onDismiss = onDismiss,
        title = item.name,
        summary = "当前值 $currentValue ${item.unit}",
        actions = {
            DialogButtonBar(
                modifier = Modifier.testTag("parameter-actions"),
                negative = DialogButtonBarAction(
                    text = if (preview || denial != null) "关闭" else "取消",
                    onClick = onDismiss,
                ),
                positive = when {
                    preview && onOpenPerm != null && def?.readOnly != true && connected -> DialogButtonBarAction(
                        text = "去校验",
                        recommended = true,
                        onClick = { onDismiss(); onOpenPerm() },
                    )
                    !preview && denial == null -> DialogButtonBarAction(
                        text = "保存修改",
                        enabled = canSubmit,
                        recommended = true,
                        onClick = {
                            if (canSubmit) parsed.rawValue?.let { raw ->
                                submitted = true
                                onWrite(raw)
                                onDismiss()
                            }
                        },
                    )
                    else -> null
                },
            )
        },
    ) {
        // The dialog owns the horizontal inset; keep only the native row vertical spacing.
        val rowInsets = PaddingValues(
            top = BasicComponentDefaults.InsideMargin.calculateTopPadding(),
            bottom = BasicComponentDefaults.InsideMargin.calculateBottomPadding(),
        )
        if (!preview && denial == null) {
            if (dict != null) {
                CouiText("选择取值", fontSize = 11.sp, color = COUITheme.colorScheme.labelPrimary)
                dict.forEach { (code, text) ->
                    RadioButtonPreference(
                        title = text,
                        selected = pickedRaw == code,
                        enabled = !busy && !submitted,
                        onClick = { pickedRaw = code },
                        insideMargin = rowInsets,
                    )
                }
                if (currentRaw != null && currentRaw !in dict) CouiText("当前设备值不在已知枚举内，请选择已知取值",
                    fontSize = 10.sp, color = COUITheme.colorScheme.error)
            } else {
                CouiTextField(value = input, onValueChange = { input = it },
                    enabled = !busy && !submitted,
                    label = "新值（${item.unit.ifBlank { "原始值" }}）", singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = parsed.error != null,
                    modifier = Modifier.fillMaxWidth())
            }
        }
        BasicComponent(
            title = "高级信息",
            insideMargin = rowInsets,
            modifier = Modifier.semantics {
                if (advancedInfo) collapse { advancedInfo = false; true }
                else expand { advancedInfo = true; true }
            },
            onClick = { advancedInfo = !advancedInfo },
            endActions = { ExpandableGroupArrow(expanded = advancedInfo) },
        )
        ExpandableGroupContent(expanded = advancedInfo) {
            CouiText(
                if (def == null) "诊断地址 ${item.addr}"
                else "诊断范围 ${ParamTable.rangeText(def)} · 地址 ${item.addr} · 倍率 ${def.scale}",
                fontSize = 10.sp,
                color = COUITheme.colorScheme.labelSecondary,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (dict != null) {
                CouiText(
                    "枚举映射：" + dict.entries.joinToString(" · ") { (code, text) -> "$text = 0x%X".fmt(code) },
                    fontSize = 10.sp,
                    color = COUITheme.colorScheme.labelSecondary,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (error != null) CouiText(error, fontSize = 11.sp, color = COUITheme.colorScheme.error,
            modifier = Modifier.padding(top = 6.dp))
        else if (!preview && parsed.actualValue != null) CouiText("实际写入 ${parsed.actualValue} ${item.unit}",
            fontSize = 12.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelPrimary,
            modifier = Modifier.padding(top = 6.dp))
        if (busy || submitted) CouiText("正在提交修改，请等待设备确认…", fontSize = 11.sp,
            color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.padding(top = 6.dp))
    }
}
