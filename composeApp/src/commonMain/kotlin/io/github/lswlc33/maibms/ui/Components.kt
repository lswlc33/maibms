package io.github.lswlc33.maibms.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.ui.state.ToggleableState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ant_bms_open.composeapp.generated.resources.Res
import ant_bms_open.composeapp.generated.resources.power_charging
import ant_bms_open.composeapp.generated.resources.power_gear1
import ant_bms_open.composeapp.generated.resources.power_gear2
import ant_bms_open.composeapp.generated.resources.power_gear3
import io.github.lswlc33.maibms.data.AppStore
import io.github.lswlc33.maibms.data.BmsStatus
import io.github.lswlc33.maibms.data.CellV
import io.github.lswlc33.maibms.data.DEFAULT_POWER_STAGES
import io.github.lswlc33.maibms.data.MockBms
import io.github.lswlc33.maibms.data.hasReading
import io.github.lswlc33.maibms.data.fmt
import io.github.lswlc33.maibms.data.fmtDurationSec
import io.github.lswlc33.maibms.data.fmtRemainingMin
import io.github.lswlc33.maibms.protocol.WriteAccess
import io.github.lswlc33.maibms.ui.BmsColors
import io.github.suqi8.coui.kmp.basic.Card as CouiCard
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

/* ---------- 通用小组件 ---------- */

/** 当前配色是不是深色（靠卡面明度判断，AMOLED/强制深色都能覆盖） */
@Composable
fun isDarkScheme(): Boolean = COUITheme.colorScheme.isDark

/** 语义色对（底, 字）：浅色=淡底深字，深色=半透明底亮字 */
@Composable
fun okPair(): Pair<Color, Color> =
    if (isDarkScheme()) BmsColors.OkGreen.copy(alpha = .26f) to Color(0xFF8FE39A)
    else BmsColors.OkBg to BmsColors.OkGreen

@Composable
fun warnPair(): Pair<Color, Color> =
    if (isDarkScheme()) Color(0xFFD08A28).copy(alpha = .26f) to Color(0xFFFFC46B)
    else BmsColors.WarnBg to BmsColors.WarnAmber

@Composable
fun dangerPair(): Pair<Color, Color> =
    if (isDarkScheme()) BmsColors.BadRed.copy(alpha = .26f) to Color(0xFFFF8A85)
    else BmsColors.BadBg to BmsColors.BadRed

@Composable
fun StatusDot(color: Color, size: Dp = 7.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/** 卡片内边距：左右与上下统一用同一个值（12dp），四边一致 */
val CardPadding: Dp = 12.dp

/**
 * 设置/列表单行的统一高度（38dp，与设计蓝图 `.it{min-height:38px}` 一致）。
 *
 * 此前行高按「能不能点」分成两档——可点击行 48dp（点击区下限）、纯展示行 30dp（文字自然高），
 * 于是同一张卡里「跟随系统」这种能点的行比「数据源」这种只读行整整高出一截，
 * 一页滑下去就是一行高一行低。现在**所有行同一高度**：可点击与否、带不带开关、带不带单选点
 * 都用这个值，行距才成节奏。48dp 是 Material 的默认点击区下限，在这一页偏松，
 * 收回到蓝图的 38dp 后整页密度与只读区的观感一致（只比原先 30dp 松 8dp）。
 *
 * 2026-11-04 用户实测仍嫌行距大，整体收紧到 34dp：行内上下留白同步 5→3dp，
 * 图标行（28dp 图标盒 + 2×3dp）正好也是 34dp——图标盒 28dp + 2×verticalPadding
 * 不许超过本值，否则图标行与文字行再次分叉（d22ba06 修掉的问题）。
 */
val SettingRowMinHeight: Dp = 34.dp

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    /** 四边统一的内距；条目少的稀疏页面可以整体调大，但不要只调某一个方向 */
    padding: Dp = CardPadding,
    /** 整卡点击（如中继信息卡点一下收起）；点击层在 COUI Card 之上承载 */
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    CouiCard(
        modifier = modifier
            .fillMaxWidth()
            // COUI Card 提供 COUI 17 的统一卡面、圆角与材质；保留整卡点击语义。
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
    ) {
        Column(Modifier.padding(padding)) { content() }
    }
}

@Composable
fun SectionHeader(title: String, tail: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 3.dp)) {
        CouiText(title, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.primary)
        if (tail != null) {
            Spacer(Modifier.weight(1f))
            CouiText(tail, fontSize = 9.5.sp, color = COUITheme.colorScheme.labelSecondary, fontFamily = FontFamily.Monospace)
        }
    }
}

/** 设置/列表单行：图标 + 标题 [+ 行内值] + 控件 */
@Composable
fun SettingRow(
    icon: String? = null,
    title: String,
    inlineValue: String? = null,
    danger: Boolean = false,
    /** 行内上下留白：条目少的页面调大一点把内容摊开 */
    verticalPadding: Dp = 3.dp,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            // 行高与「能否点击」无关：整页所有行同高（见 SettingRowMinHeight），
            // 否则可点击行 48dp、只读行 30dp，一行高一行低
            .heightIn(min = maxOf(SettingRowMinHeight, verticalPadding * 2 + 20.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = verticalPadding)
    ) {
        if (icon != null) {
            Box(
                Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(COUITheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) { CouiText(icon, fontSize = 13.5.sp) }
            Spacer(Modifier.width(10.dp))
        }
        CouiText(
            title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (danger) COUITheme.colorScheme.error else COUITheme.colorScheme.labelPrimary,
            modifier = Modifier.weight(1f)
        )
        if (inlineValue != null) {
            Spacer(Modifier.width(8.dp))
            CouiText(inlineValue, fontSize = 10.5.sp, color = COUITheme.colorScheme.labelSecondary, maxLines = 1)
        }
        // 行尾控件与文字之间留气口，否则「未设置○」会贴在一起
        if (trailing != null && inlineValue != null) Spacer(Modifier.width(10.dp))
        trailing?.invoke()
    }
}

/**
 * 紧凑开关：M3 `Switch` 控件自身高 32dp，套进列表行后比纯文字行高出一整圈
 * （「开关控制」比「校准与维护」明显高一截就是它撑的）。
 * 自绘 34x20dp 轨道、16dp 滑块；外圈 48x48dp 热区，自带开关角色/状态和禁用语义。
 */
@Composable
fun AppSwitch(checked: Boolean, onChange: (Boolean) -> Unit) =
    AppSwitch(checked = checked, enabled = true, label = null, onChange = onChange)

@Composable
fun AppSwitch(checked: Boolean, enabled: Boolean = true, label: String? = null, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.size(48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .semantics {
                label?.let { contentDescription = it }
                stateDescription = if (checked) "开启" else "关闭"
            },
        contentAlignment = Alignment.Center,
    ) { SwitchTrack(checked, enabled) }
}

/** 只有父行有开关语义/动作，避免读屏重复播报两个开关。 */
@Composable
fun SwitchSettingRow(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    SwitchSettingRow(title, checked, enabled, unknown = false, onChange = onChange)

/** 未收到数据不是 OFF：旁文字与读屏状态均为未知，且不能切换。 */
@Composable
fun SwitchSettingRow(
    title: String, checked: Boolean, enabled: Boolean = true,
    unknown: Boolean, onChange: (Boolean) -> Unit,
) {
    val actionable = enabled && !unknown
    Row(
        // 与 SettingRow 同高：开关行的行高不能再被右侧 48dp 热区顶出去，
        // 否则「后台监控」（开关行）比「监控状态」（文字行）高一截
        Modifier.fillMaxWidth().heightIn(min = SettingRowMinHeight)
            .triStateToggleable(state = switchState(checked, unknown), enabled = actionable, role = Role.Switch,
                onClick = { onChange(!checked) })
            .semantics(mergeDescendants = true) { stateDescription = switchStateText(checked, unknown) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CouiText(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (actionable) COUITheme.colorScheme.labelPrimary else COUITheme.colorScheme.labelSecondary,
            modifier = Modifier.weight(1f))
        // 旁文字由父层统一播报，不制造第二份状态语义。
        if (unknown) CouiText("未知", fontSize = 11.sp, color = COUITheme.colorScheme.labelSecondary,
            modifier = Modifier.clearAndSetSemantics {})
        // 只在行内占位、不撑高行（整行本身就是开关热区，见上面的 triStateToggleable）：
        // 盒子限高到行高，宽度保留 48dp 触控宽度
        Box(Modifier.width(48.dp).heightIn(max = SettingRowMinHeight).clearAndSetSemantics {},
            contentAlignment = Alignment.Center) {
            SwitchTrack(checked && !unknown, actionable)
        }
    }
}

internal fun switchState(checked: Boolean, unknown: Boolean): ToggleableState = when {
    unknown -> ToggleableState.Indeterminate
    checked -> ToggleableState.On
    else -> ToggleableState.Off
}

internal fun switchStateText(checked: Boolean, unknown: Boolean): String = when {
    unknown -> "未知"
    checked -> "开启"
    else -> "关闭"
}

@Composable
private fun SwitchTrack(checked: Boolean, enabled: Boolean) {
    val onColor = COUITheme.colorScheme.primary
    val offColor = COUITheme.colorScheme.container4
    val thumbOn = COUITheme.colorScheme.onPrimary
    val thumbOff = COUITheme.colorScheme.labelSecondary
    val t by animateFloatAsState(targetValue = if (checked) 1f else 0f, label = "appSwitch")
    Box(
        Modifier.width(34.dp).height(20.dp).clip(RoundedCornerShape(99.dp))
            .graphicsLayer { alpha = if (enabled) 1f else .5f }
            .background(androidx.compose.ui.graphics.lerp(offColor, onColor, t))
    ) {
        Box(Modifier.offset(x = 2.dp + 14.dp * t, y = 2.dp).size(16.dp).clip(CircleShape)
            .background(androidx.compose.ui.graphics.lerp(thumbOff, thumbOn, t)))
    }
}

@Composable
fun Chevron() {
    CouiText("›", fontSize = 14.sp, color = COUITheme.colorScheme.labelSecondary)
}

/**
 * 顶栏右上角的权限等级数字标识：只显示等级数字，点按打开换级弹窗。
 * 替代原先「当前 N 级只读，改参数需 3 级及以上」那类常驻横幅——同一句话每页都挂着太吵。
 * 颜色自带语义：≥3 可写=主色，1~2 只读=琥珀，0 未校验=灰。
 */
@Composable
fun PermissionBadge(level: Int, onClick: () -> Unit = {}) {
    val (bg, fg) = when {
        level >= 3 -> if (isDarkScheme()) BmsColors.Primary.copy(alpha = .28f) to Color(0xFF8FE39A)
                      else BmsColors.PrimaryContainer to BmsColors.OnPrimaryContainer
        level > 0 -> warnPair()
        else -> COUITheme.colorScheme.container4 to COUITheme.colorScheme.labelSecondary
    }
    Box(
        Modifier.sizeIn(minWidth = 26.dp, minHeight = 26.dp).clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable { onClick() }.padding(horizontal = 4.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        // 裸数字没人看得懂是“权限等级”，补上单位和零级说明；零级不写「0 级」而是「未校验」，
        // 因为 0 级意味着还没向设备要过等级，和“校验过但只有 0 级”不是一回事。
        CouiText(if (level <= 0) "未校验" else level.toString() + " 级", fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold, color = fg, fontFamily = FontFamily.Monospace)
    }
}

/**
 * 顶栏右侧的写权限状态指示（放在权限数字徽标左边）：
 * 可编辑=主色 / 只读=琥珀 / 权限不足=灰。点它等同点权限徽标，直接进换级弹窗。
 */
@Composable
fun WriteAccessChip(access: WriteAccess, onClick: () -> Unit = {}) {
    val (bg, fg) = when (access) {
        WriteAccess.EDIT -> if (isDarkScheme()) BmsColors.Primary.copy(alpha = .22f) to Color(0xFF8FE39A)
                            else BmsColors.PrimaryContainer to BmsColors.OnPrimaryContainer
        WriteAccess.READ_ONLY -> warnPair()
        WriteAccess.DENIED -> COUITheme.colorScheme.container4 to COUITheme.colorScheme.labelSecondary
    }
    Box(
        Modifier.heightIn(min = 20.dp).clip(RoundedCornerShape(7.dp)).background(bg)
            .clickable { onClick() }.padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        CouiText(access.label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

/** 顶栏右侧的「写权限状态 + 权限等级徽标」组合（配置类页面统一用这个） */
@Composable
fun WriteAccessTrailing(level: Int, access: WriteAccess, onClick: () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        WriteAccessChip(access, onClick)
        Spacer(Modifier.width(6.dp))
        PermissionBadge(level, onClick)
    }
}

@Composable
fun RadioDot(selected: Boolean) {
    Box(
        Modifier.size(18.dp).clip(CircleShape)
            .border(2.dp, if (selected) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelSecondary, CircleShape)
    ) {
        if (selected) Box(Modifier.padding(3.dp).fillMaxSize().clip(CircleShape).background(COUITheme.colorScheme.primary))
    }
}

@Composable
fun InfoBanner(text: String, kind: String = "info", action: String? = null, onAction: (() -> Unit)? = null, rememberKey: String? = null) {
    // 行尾动作的兜底：给了回调就执行回调，没给就当作「知道了」把横幅收起。
    // 原来 onAction 默认空实现——调用方写了 action 却没传回调，就成了点不动的死按钮
    //（密码页的「了解」正是踩的这个坑）。按 text 记忆，换一条消息重新有机会显示。
    var dismissed by remember(text) { mutableStateOf(false) }
    // rememberKey 非空 = 提示要求跨会话记住：点过一次落盘（键 banner.dismissed.<key>），
    // 之后每次进页面（重启也算）都不再弹。调用方用短横线 key 唯一标识这条提示
    val dismissedKey = rememberKey?.let { "banner.dismissed.$it" }
    if (dismissedKey != null && AppStore.get(dismissedKey) == "1") return
    if (dismissed) return
    // 深色下用半透明色块 + 亮字，浅色下用淡底 + 深字（照截图的扁平横幅）
    val (bg, fg) = when (kind) {
        "err" -> dangerPair()
        "warn" -> warnPair()
        else -> if (isDarkScheme()) BmsColors.ChartBlue.copy(alpha = .24f) to Color(0xFF8FB8FF)
                else Color(0xFFDCE9FB) to Color(0xFF1B62C4)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // 横幅与设置行同高：此前行尾动作文字带 48dp 最小高度，有「去下载/了解」按钮的横幅
        // 会比纯文字横幅高出一整圈。现在横幅统一 38dp 起，动作按钮跟着横幅高度走
        modifier = Modifier.fillMaxWidth().heightIn(min = SettingRowMinHeight)
            .clip(RoundedCornerShape(14.dp)).background(bg).padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        CouiText(text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = fg, modifier = Modifier.weight(1f))
        if (action != null) {
            CouiText(action, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = fg,
                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                modifier = Modifier.padding(start = 8.dp).heightIn(min = 28.dp)
                    .wrapContentHeight(Alignment.CenterVertically).clickable {
                        if (onAction != null) onAction() else dismissed = true
                        // 「了解/知道了」类动作（无自定义回调）且调用方给了 rememberKey：落盘，不再弹
                        if (onAction == null && dismissedKey != null) AppStore.put(dismissedKey, "1")
                    })
        }
    }
}

/** 以字体缩放后的内容宽度确定列数，保留正常档紧凑布局。 */
internal fun cardColumnCount(widthDp: Float, fontScale: Float, minWidthDp: Float, maxColumns: Int): Int {
    if (!widthDp.isFinite() || !fontScale.isFinite() || !minWidthDp.isFinite() || minWidthDp <= 0f) return 1
    return (widthDp / (minWidthDp * fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, maxColumns.coerceAtLeast(1))
}

// 标准 720px/2x 屏幕扣除卡内外边距后约 300dp，140dp 可保留双列；大字体仍减列。
internal const val DASHBOARD_CARD_COLUMN_MIN_DP = 140f

internal fun dashboardCardColumns(widthDp: Float, fontScale: Float): Int =
    cardColumnCount(widthDp, fontScale, DASHBOARD_CARD_COLUMN_MIN_DP, 2)

internal fun presentTemperatures(temps: List<Pair<String, Double>>): List<Pair<String, Double>> =
    temps.filter { it.second.isFinite() && it.second != TEMP_NOT_CONNECTED }

internal fun cellStateLabels(c: CellV): List<String> = buildList {
    if (c.missing) add("无读数")
    else {
        if (c.isMax) add("最高")
        if (c.isMin) add("最低")
        if (c.balancing) add("均衡")
    }
}

/** 充放电方向（三态）。UI 只认这个枚举，不再各处自己按电流符号猜。 */
internal enum class ChargeDirection { Charging, Discharging, Idle }

/**
 * 充放电方向判定。优先级：**先看设备回报的 [BmsStatus.battState]，再退回电流符号**。
 *
 * 为什么状态优先：battState 是设备自己报的工作状态（嘉佰达/极空走 MOS 位、彦阳走运行状态字、
 * 蚂蚁走帧头状态字节），而电流是采样值——充电末期/恒压段电流很小、静置时还会来回漂，
 * 按电流猜方向会把「正在充电」误判成「待机」（充电末期小电流尤其明显）。
 *
 * 符号约定（2026-11 定）：**充电为正、放电为负**，所以电流兜底是 current > 0.05 判充电。
 * 「静置/静止/待机」都是设备自报的静置态（不同厂商用词不同），一律 Idle，不再看电流。
 */
internal fun BmsStatus.chargeDirection(): ChargeDirection = when (battState) {
    "充电" -> ChargeDirection.Charging
    "放电" -> ChargeDirection.Discharging
    "静置", "静止", "待机" -> ChargeDirection.Idle
    else -> when {
        current > 0.05 -> ChargeDirection.Charging
        current < -0.05 -> ChargeDirection.Discharging
        else -> ChargeDirection.Idle
    }
}

internal fun BmsStatus.powerForGauge(): Int {
    // 表盘沿用「充电负、放电正」的绘制约定（充电走副档位反向条、放电走正向三档），
    // 数据层统一是「充电正、放电负」，所以这里整体取反，不再靠 battState 推导。
    return -power
}

internal fun parsePowerStages(sub: String, positive: List<String>): List<Int>? {
    val subV = sub.trim().toIntOrNull() ?: return null
    // 限制输入量程，避免 abs(Int.MIN_VALUE) 溢出，也避免生成数百万根表盘刻度。
    if (subV == 0 || subV !in -999999..999999 || positive.size != 3) return null
    val caps = positive.map { it.trim().toIntOrNull() ?: return null }
    if (caps.any { it !in 1..999999 } || caps.distinct().size != 3) return null
    return listOf(-kotlin.math.abs(subV)) + caps.sorted()
}

@Composable
private fun <T> AdaptiveCardGrid(
    items: List<T>, minWidth: Dp, maxColumns: Int,
    spacing: Dp = 5.dp,
    content: @Composable (T, Modifier) -> Unit,
) {
    if (items.isEmpty()) return
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = cardColumnCount(maxWidth.value, fontScale, minWidth.value, maxColumns).coerceAtMost(items.size)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            items.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    row.forEach { content(it, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/* ---------- 卡1：电池大卡（背景即电量） ---------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryCard(
    status: BmsStatus,
    modifier: Modifier = Modifier,
    fillColor: Color? = null,
    socText: String? = null,
    showPerm: Boolean = true,
    /** 右下角连接态文案；null=按数据自行推断（兼容旧调用） */
    connLabel: String? = null,
    onPermClick: () -> Unit = {},
    /** 电量计模式：中继信息卡**已收起**时给的右上角小标文案（「中继信息」）；null=不显示 */
    collapsedRelayHint: String? = null,
    /** 整卡点击（点卡1 展开被收起的中继信息卡）；null=卡面不可点 */
    onClick: (() -> Unit)? = null,
) {
    // 填充色 = 电量进度色，未填充部分用同色淡底（截图里的「绿 + 淡绿」进度背景），不再是空卡底
    // 未连接/无数据时用中性灰：真实 0% 才是低电红，别让空态看着像报警
    val caps = MockBms.caps.collectAsState().value
    val fill = fillColor ?: when {
        !status.hasReading("soc") -> BmsColors.OffGray
        status.soc <= 15 -> BmsColors.BadRed
        else -> {
            val primary = COUITheme.colorScheme.primary
            Color(primary.red * 0.82f, primary.green * 0.82f, primary.blue * 0.82f, primary.alpha)
        }
    }
    val dark = COUITheme.colorScheme.cardBackground.luminance() < 0.4f
    val track = fill.copy(alpha = if (dark) .22f else .18f)
    // 卡内左侧文字的可读性（用户要求：不要底衬，用透明/滤镜方式）：
    // 填充层用**均匀半透明**色画到 soc% 为止——进度条必须表达电量进度：
    // 曾用「左实右透」渐变滤镜（饱和色留最左 12% 作锚点、25% 后全透明），但渐变色标
    // 是相对填充层自身宽度分布的，实际画出来的是一条与 soc 无关的左侧渐变色块
    //（快照 76% 电量下肉眼可见的绿只到 ~19%），既不是电量进度、也谈不上锚点。
    // 均匀填充叠在轨道之上仍是均匀色，填充右缘就是电量边界本身，任何电量下都是一条
    // 干净的进度边界，不会再出现渐变色块或竖向色带。
    // 填充层透明度取中档：远深于轨道（进度可辨），又浅到文字直接坐在上面仍可读。
    // 文字前景用 onSurface（不是 onSurfaceVariant）：轨道/填充都是同色系淡底，
    // 灰字对比度不足，只有主前景色才够
    val fillAlpha = if (dark) 0.50f else 0.40f
    // 设备名/见过设备：广播名可能是空串（部分设备常见），空白行看着像"名字丢了"——
    // 有连接/有数据时兜底「未命名设备」；「见过设备」也不再看名字这一项，
    // 已连接或已有数据都算，避免名字缺失把电量百分比一起带成 "--"
    val devName = when {
        status.deviceName.isNotBlank() && status.deviceName != "--" -> status.deviceName
        status.connected || status.hasData -> "未命名设备"
        else -> "--"
    }
    val everConnected = status.deviceName != "--" || status.connected || status.hasData
    Box(
        modifier
            .fillMaxWidth()
            .clip(CardShape)          // 无描边扁平卡，圆角 20dp
            .background(track)
            // 卡面点击（电量计模式：展开被收起的中继信息卡）放在底色之后，
            // 一碰整张卡就有反应；卡内的权限小标自带点击，命中它时不会落到这里
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        // 电量填充（左=有电，右=空电）：父级 clip 已把右缘裁直，与截图一致
        Box(Modifier.matchParentSize()) {
            Box(
                    Modifier.fillMaxHeight().fillMaxWidth(if (status.hasReading("soc")) status.soc.coerceIn(0, 100) / 100f else 0f)
                    .background(fill.copy(alpha = fillAlpha))
            )
        }
        // 右缘电池极头已去掉：在扁平进度卡上就是一根莫名其妙的竖条
        // 左侧：电压大标题（小 desc 紧跟其后）→ 设备名 → 循环 · 运行时间（无底衬，常规前景）
        BoxWithConstraints(Modifier.fillMaxWidth().padding(CardPadding)) {
        val compact = dashboardCardColumns(maxWidth.value, LocalDensity.current.fontScale) == 1
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (compact) 1 else 2,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(if (compact) Modifier.fillMaxWidth() else Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    CouiText(
                        // 小数位跟家族能力位走（陆行官方只显示 1 位，末位测量噪声不再抖）
                        if (status.hasReading("voltage")) "%.${caps.voltageDecimals}f".fmt(status.totalVoltage) else "--",
                        fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace,
                        color = COUITheme.colorScheme.labelPrimary, maxLines = 1, softWrap = false,
                    )
                    CouiText(
                        " V",
                        fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        color = COUITheme.colorScheme.labelPrimary.copy(alpha = .72f),
                        modifier = Modifier.padding(start = 3.dp, bottom = 5.dp),
                    )
                }
                CouiText(
                    devName,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = COUITheme.colorScheme.labelPrimary,
                    maxLines = 1,
                )
                // 保护板：累计循环容量 + 运行时间（实时帧扩展段）。
                // 电量计没有"运行时间"这个字段（协议里没有）——只显示循环次数，不留 "--" 占位。
                val cycleLine = buildList {
                    if (caps.cycleCapacity && status.hasReading("cycleCapacity")) add("${status.totalCycleAh}Ah 循环")
                    if (caps.cycleCount && status.hasReading("cycles")) add("循环 ${status.cycles} 次")
                    if (caps.runtime && status.hasReading("runtime")) add(status.runtime)
                }.joinToString(" · ")
                if (cycleLine.isNotEmpty()) CouiText(
                    cycleLine,
                    fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    color = COUITheme.colorScheme.labelPrimary.copy(alpha = .72f),
                    maxLines = 1,
                )
            }
            Column(
                Modifier.then(if (compact) Modifier.fillMaxWidth() else Modifier),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.End
            ) {
                if (showPerm && caps.permission) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(COUITheme.colorScheme.cardBackground)
                        .clickable { onPermClick() }
                        .padding(horizontal = 9.dp, vertical = 2.dp)
                ) {
                    CouiText("权限 " + status.permissionLevel.toString() + " 级", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.primary)
                    CouiText("▾", fontSize = 7.sp, color = COUITheme.colorScheme.primary, modifier = Modifier.padding(start = 2.dp))
                }
                // 中继信息卡已收起时的小标：告诉用户"还有一块信息在这儿"，点整张卡（或点它）重新展开。
                // 与权限小标同款外形（白底 + 主色字）——右上角这个位置本来就表示"点得动的小入口"
                collapsedRelayHint?.let { hint ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(COUITheme.colorScheme.cardBackground)
                            .padding(horizontal = 9.dp, vertical = 2.dp)
                    ) {
                        CouiText(
                            hint + " ▾",
                            fontSize = 9.sp, fontWeight = FontWeight.Bold,
                            color = COUITheme.colorScheme.primary,
                        )
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(COUITheme.colorScheme.cardBackground)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    // 右下小块：连接态 + 电量；从未收到数据时显示「未连接 · --」而非误导性的「重连中 · 0%」
                    val conn = connLabel ?: when {
                        status.connected -> "已连接"
                        everConnected -> "重连中"
                        else -> "未连接"
                    }
                    val pct = socText ?: (if (status.hasReading("soc")) status.soc.toString() + "%" else "--")
                    Row {
                        CouiText(conn, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = COUITheme.colorScheme.labelPrimary)
                        if (caps.antDetails || status.hasReading("soc")) CouiText(" · $pct", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelPrimary, softWrap = false)
                    }
                }
            }
        }
        }
    }
}

@Composable
fun SmallChip(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(COUITheme.colorScheme.container4)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) { CouiText(text, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelPrimary) }
}

/**
 * 中继信息卡（仅电量计模式显示）。
 *
 * **标题 = 当前电量计品牌**（如"陆行电量计"/"蓝宝电量计"）——这样连上电量计后一眼能看出是哪家的模块；
 * 内容 = 它正在中继的保护板：品牌 / 名称 / MAC（两家电量计这三个字段都出自"中继"这一路，见 [MeterReading.relayBoardName]）。
 *
 * **点整张卡收起**（行尾写着「收起」）：这是一张"看一眼就够"的信息卡，看完了不该继续占着地方。
 * 收起 = 向上收进卡1（见 DashboardScreen 的收起动画），之后由卡1 右上角的小标重新展开。
 */
@Composable
fun RelayBoardCard(
    meterLabel: String, brand: String, name: String, mac: String,
    modifier: Modifier = Modifier,
    onCollapse: () -> Unit = {},
) {
    SectionCard(modifier, onClick = onCollapse) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            CouiText(meterLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelPrimary)
            Spacer(Modifier.weight(1f))
            SmallChip("电量计中继")
            Spacer(Modifier.width(7.dp))
            // 收起入口的文案提示（不收字形的坑：这里只写字，不用 ▲/▴ 这类未在本项目出现过的字形）
            CouiText("收起", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.primary)
        }
        Spacer(Modifier.height(4.dp))
        if (brand.isNotBlank() && brand != "--") Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            CouiText("中继保护板", fontSize = 10.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.width(64.dp))
            CouiText(brand, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = COUITheme.colorScheme.labelPrimary)
        }
        Spacer(Modifier.height(2.dp))
        if (name.isNotBlank() && name != "--") Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            CouiText("名称", fontSize = 10.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.width(64.dp))
            // 中继板广播名最长 25 字节（蓝宝/陆行同规格）：超出卡片宽度时截断，不撑破布局
            CouiText(
                name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = COUITheme.colorScheme.labelPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(2.dp))
        if (mac.isNotBlank() && mac != "--") Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            CouiText("MAC", fontSize = 10.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.width(64.dp))
            CouiText(mac, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelPrimary)
        }
    }
}

/* ---------- 卡2：状态 + 容量 ---------- */

@Composable
fun StatusCapacityCard(status: BmsStatus, modifier: Modifier = Modifier) {
    val caps = MockBms.caps.collectAsState().value
    // 旧 ANT 空态保留占位；新协议只展示实际收到的字段，真实 0 仍是有效读数。
    fun show(field: String) = status.hasReading(field) || (caps.antDetails && status.availableFields == null)
    fun value(field: String, text: String) = if (status.hasReading(field)) text else "--"
    fun mos(text: String, reason: String?) = if (reason == null) text else "$text·$reason"
    val chargeReason = if (caps.antDetails) io.github.lswlc33.maibms.protocol.MosStateDict.chargeReason(status.chMosCode) else null
    val dischargeReason = if (caps.antDetails) io.github.lswlc33.maibms.protocol.MosStateDict.dischargeReason(status.disMosCode) else null
    val balanceText = if (caps.antDetails)
        io.github.lswlc33.maibms.protocol.MosStateDict.balanceMode(status.balanceCode) ?: status.balance
        else status.balance
    val rows = buildList {
        if (caps.mos && show("mos") && (caps.antDetails || status.chMos != "--"))
            add(Triple(BmsColors.OffGray, "充电 MOS", value("mos", mos(status.chMos, chargeReason))))
        if (show("state")) add(Triple(BmsColors.WarnAmber, "电池状态", value("state", status.battState)))
        if (caps.mos && show("mos") && (caps.antDetails || status.disMos != "--"))
            add(Triple(BmsColors.OkGreen, "放电 MOS", value("mos", mos(status.disMos, dischargeReason))))
        if (caps.capacity && show("remaining"))
            add(Triple(BmsColors.IcBlue, "剩余容量", value("remaining", "%.1f".fmt(status.remainCapAh) + " Ah")))
        if (caps.balance && show("balance")) add(Triple(BmsColors.OffGray, "均衡状态", value("balance", balanceText)))
        if (caps.capacity && show("capacity"))
            add(Triple(BmsColors.IcBlue, "总容量", value("capacity", "%.1f".fmt(status.totalCapAh) + " Ah")))
    }
    if (rows.isEmpty()) return
    SectionCard(modifier) {
        AdaptiveCardGrid(rows, minWidth = DASHBOARD_CARD_COLUMN_MIN_DP.dp,
            maxColumns = if (caps.mos || caps.balance) 2 else 1, spacing = 4.dp) { cell, mod ->
            SRow(cell.first, cell.second, cell.third, mod)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SRow(dot: Color, label: String, value: String, modifier: Modifier = Modifier) {
    // 常规值与标签同行；长原因或大字体自然换到下一行，不省略实际读数。
    FlowRow(
        modifier,
        maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 4.dp)) {
            StatusDot(dot)
            Spacer(Modifier.width(6.dp))
            CouiText(label, fontSize = 10.sp, color = COUITheme.colorScheme.labelSecondary)
        }
        CouiText(value, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace,
            color = COUITheme.colorScheme.labelPrimary)
    }
}

/* ---------- 卡3：电流/功率（背景换挡进度条） ---------- */

data class Metric(val label: String, val value: String, val unit: String)

/**
 * 卡3：只显示「电流」与「功率」两个大读数——左右对分、label 在上数值居中在下。
 * 大读数下方的小灰字并排在同一行：按状态显示有值的「充电剩余」或「放电剩余」（扩展段 86/88），
 * 「已充」和「距上次充电」（扩展段 78/82）也仅在有值时显示。
 * 进度条即**卡片背景本身**：放电时每个档位一条**完整**进度条（刻度 0~本档上限），功率到档
 * 整条切换（500W 用 0~1000 的条、1500W 切 0~2000 的条），配色=节能绿/均衡蓝/运动红；
 * **副档位**（充电与动能回收共用，默认 -1500W）画成节能绿的反向条（右→左），
 * 静置（|功率|<20W）当 0 显示第 1 档空条。
 * 右下角状态立牌随状态切图（充电/一档/二档/三档，composeResources 贴纸），读数左移；
 * 功率顶破末档上限时立牌左右轻摇表示到顶。
 * **双击卡片**开/关（关闭后右上角留一个小圆点提示，Toast 提示开/关成功）；
 * 长按弹窗设置阶梯（副档位 + 三档必填，默认 -1500/1000/3000/5000）。
 * 其余指标（总压/循环/平均/最高/最低/压差）已由别的卡片展示，这里不再重复。
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MetricGridCard(
    status: BmsStatus,
    modifier: Modifier = Modifier,
) {
    val metrics = status.metrics()
    val caps = MockBms.caps.collectAsState().value
    if (!caps.antDetails && !status.hasReading("current") && !status.hasReading("power")) return
    val powerW = status.powerForGauge()
    val hasData = status.hasData
    var gaugeOn by remember { mutableStateOf(AppStore.powerGaugeEnabled) }
    var stages by remember { mutableStateOf(AppStore.powerStagesW) }
    var editing by remember { mutableStateOf(false) }
    // 双击开关进度条（用户要求双击 + 开关提示）；长按设阶梯。
    // combinedClickable 的双击重载要求同时给 onClick（给空实现，单击不占任何行为）
    val cardClickable = Modifier.combinedClickable(
        onClick = {},
        onDoubleClick = {
            gaugeOn = !gaugeOn
            AppStore.powerGaugeEnabled = gaugeOn
            showSystemToast(if (gaugeOn) "功率进度条已开启" else "功率进度条已关闭")
        },
        onLongClick = { editing = true },
    )
    /** 表盘特性是否启用（双击开关）：背景条、状态立牌、关闭圆点都以它为前提 */
    val gaugeActive = gaugeOn && stages.isNotEmpty()
    val bgOn = gaugeActive
    /** 当前条号：0 = 副档位（充电/动能回收，反向绿条）；1/2/3 = 放电档 */
    val barIdx = if (hasData) powerGaugeBarIndex(powerW, stages) else 1
    /** 顶破末档上限：立牌左右轻摇表示到顶 */
    val overTop = hasData && powerGaugeOverTop(powerW, stages)
    // 进度条作底时文字换用 onSurface 系：onSurfaceVariant 的灰在色块上对比度不足
    val labelColor = if (bgOn) COUITheme.colorScheme.labelPrimary.copy(alpha = .72f)
                     else COUITheme.colorScheme.labelSecondary
    // 立牌「到顶」左右轻摇：只在 overTop 时才挂载无限动画——常驻的无限动画会让
    // 仪表盘永不空闲、一直满帧刷新（纯耗电）；未到顶时角度恒 0，视觉完全一致
    val shakeDeg = rememberTopShakeDeg(overTop)
    /** 状态立牌（充电/一档/二档/三档各一张）：只随开表/关表切换——无数据时按默认第 1 档
     *  展示表盘外观（空条 + 一档立牌），双击立刻换布局、不等数据帧（2026-11-04 反馈：
     *  快照预览/未连接下双击只有背景变色，要等数据来了立牌才出现） */
    val sticker: DrawableResource? = when {
        !gaugeActive -> null
        barIdx == 0 -> Res.drawable.power_charging
        barIdx == 1 -> Res.drawable.power_gear1
        barIdx == 2 -> Res.drawable.power_gear2
        else -> Res.drawable.power_gear3
    }

    Column(
        modifier.fillMaxWidth().clip(CardShape)
            .background(COUITheme.colorScheme.cardBackground)   // 底色：进度条未覆盖时的轨道区
            .then(cardClickable)
    ) {
        Box(Modifier.fillMaxWidth()) {
            if (bgOn) PowerGaugeBackground(powerW, stages, hasData, Modifier.matchParentSize())
            // 关闭态提示点：卡片被双击关掉后右上角留一个小圆点（再次双击即恢复）
            if (!gaugeOn) Box(
                Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 9.dp)
                    .size(6.dp).clip(CircleShape)
                    .background(COUITheme.colorScheme.primary.copy(alpha = .45f))
            )
            // 上下内边距压到 2dp：卡片高度尽量由读数决定，立牌靠右下角
            Row(
                Modifier.fillMaxWidth().padding(horizontal = CardPadding, vertical = 2.dp)
            ) {
                Column(
                    Modifier.weight(1f).align(Alignment.CenterVertically),
                ) {
                    val current = metrics.firstOrNull { it.label == "电流" }
                    val power = metrics.firstOrNull { it.label == "功率" }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        CenterMetric(current, labelColor, Modifier.weight(1f))
                        CenterMetric(power, labelColor, Modifier.weight(1f))
                    }
                    if (caps.extTimes) {
                        // 只显示当前方向对应的剩余时间；方向用 chargeDirection()（设备状态优先），
                        // 不再看功率阈值——充电末期功率跌到死区以下会被误判成放电。
                        val chargingNow = hasData && status.chargeDirection() == ChargeDirection.Charging
                        val remainingMin = if (chargingNow) status.remainChargeMin else status.remainDischargeMin
                        val statLine = buildList {
                            if (status.hasReading("remainingTime") && remainingMin > 0) {
                                add((if (chargingNow) "充电剩余 " else "放电剩余 ") + fmtRemainingMin(remainingMin))
                            }
                            if (status.thisChargeSec > 0) add("已充 " + fmtDurationSec(status.thisChargeSec))
                            if (status.lastChargeGapSec > 0) add("距上次充电 " + fmtDurationSec(status.lastChargeGapSec))
                        }
                        if (statLine.isNotEmpty()) Row(
                            Modifier.fillMaxWidth().padding(top = 1.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            statLine.forEach { text ->
                                CouiText(
                                    text, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = labelColor,
                                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(text.length.toFloat(), fill = false),
                                )
                            }
                        }
                    }
                }
                // 右下角状态立牌：80dp，随状态切图，顶破末档时左右轻摇。开表即占位、关表才收起。
                sticker?.let { res ->
                    Image(
                        painterResource(res),
                        contentDescription = null,
                        modifier = Modifier
                            .align(Alignment.Bottom)
                            .size(80.dp)
                            .graphicsLayer { rotationZ = shakeDeg },
                    )
                }
            }
        }
    }
    if (editing) {
        PowerStageDialog(
            initial = stages,
            onDismiss = { editing = false },
            onConfirm = { v ->
                stages = v; AppStore.powerStagesW = v; editing = false
                showSystemToast("功率阶梯已设置：${v.joinToString("/")}W")
            },
        )
    }
}

/** 居中大读数（卡3 用）：label 小字加粗居上，数值大字居中在下；大字固定 onSurface（色块上仍够对比） */
@Composable
private fun CenterMetric(m: Metric?, labelColor: Color, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (m == null) {
            CouiText("--", fontSize = 10.sp, color = labelColor)
            return@Column
        }
        CouiText("${m.label} · ${m.unit}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = labelColor, maxLines = 1)
        val valueStyle = COUITheme.textStyles.bodyXL.copy(
            fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace,
        )
        val textMeasurer = rememberTextMeasurer()
        BoxWithConstraints {
            // Compose 1.7.3 没有 TextAutoSize，用实际字宽只缩小放不下的数字。
            val availableWidth = constraints.maxWidth
            fun fits(size: Int): Boolean = textMeasurer.measure(
                m.value, valueStyle.copy(fontSize = size.sp), maxLines = 1, softWrap = false,
            ).size.width <= availableWidth
            val fontSize = if (fits(22)) 22 else {
                var low = 12
                var high = 21
                while (low < high) {
                    val size = (low + high + 1) / 2
                    if (fits(size)) low = size else high = size - 1
                }
                low
            }
            CouiText(
                m.value, style = valueStyle, fontSize = fontSize.sp, color = COUITheme.colorScheme.labelPrimary,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 「到顶摇晃」角度：仅在 [active] 期间挂载无限动画（-5°↔+5° 往复），否则返回 0。
 * 关键在**条件挂载**——`rememberInfiniteTransition` 一旦组合就永远驱动帧循环，
 * 会让仪表盘常年满帧刷新（纯耗电）；把动画关进 `if (active)` 后，未到顶时
 * 这块组合没有任何动画在跑，到顶才起振、离顶即停。
 */
@Composable
private fun rememberTopShakeDeg(active: Boolean): Float {
    if (!active) return 0f
    val shake = rememberInfiniteTransition(label = "topShake")
    val deg by shake.animateFloat(
        initialValue = -5f, targetValue = 5f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 130, easing = LinearEasing), RepeatMode.Reverse),
        label = "shakeDeg",
    )
    return deg
}

/**
 * 全卡背景进度条：放电档 = 每个档位一条**完整**进度条（刻度 0~本档上限），功率到档整条
 * 切换，填充 = (功率/本档上限)²（前段压缩后段冲刺），跨档整条换色：节能绿 → 均衡蓝 → 运动红。
 * **副档位**（充电/动能回收共用）= 节能绿同款配色、固定量程（默认 1500W）、**反向填充**
 * （右→左），填充 = (|功率|/副档位量程)²；静置死区内为第 1 档空条。
 * 未连接/无数据整条中性灰——空态别看着像低电/告警。
 */
@Composable
private fun PowerGaugeBackground(powerW: Int?, stages: List<Int>, hasData: Boolean, modifier: Modifier = Modifier) {
    val dark = isDarkScheme()
    val caps = powerGaugeCaps(stages)
    val barIdx = if (hasData && powerW != null) powerGaugeBarIndex(powerW, stages) else 1
    val fill = if (hasData && powerW != null) powerGaugeBarFill(powerW, stages) else 0f
    val reversed = barIdx == 0   // 副档位：充电/动能回收，反向（右→左）
    val base = when {
        !hasData -> BmsColors.OffGray
        reversed -> BmsColors.GreenFill                                  // 副档位=节能绿同款
        caps.size <= 1 || barIdx == 1 -> BmsColors.GreenFill             // 节能档
        barIdx >= caps.size -> BmsColors.BadRed                          // 运动档（末档=红区）
        else -> BmsColors.ChartBlue                                      // 均衡档
    }
    // 填充与换色都走短动画：进度跟手，跨档瞬间是整条渐变而非硬切
    val animFill by animateFloatAsState(fill, tween(180))
    val animBase by animateColorAsState(base, tween(250))
    // 填充明度与卡1 电池大卡完全同参：.40（深色 .50）叠在同色 .18/.22 轨道上，
    // 两张卡的色块亮度一致——不过纯也不过淡
    val fillAlpha = if (dark) 0.50f else 0.40f
    Box(
        modifier.background(animBase.copy(alpha = if (dark) .22f else .18f)),   // 轨道=同色淡底
        contentAlignment = if (reversed) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        if (animFill > 0f) Box(
            Modifier.fillMaxHeight().fillMaxWidth(animFill.coerceIn(0f, 1f))
                .background(animBase.copy(alpha = fillAlpha))
        )
    }
}

/**
 * 功率阶梯设置弹窗：**四个档位全部必填**——副档位（充电/动能回收共用，负数或填正数自动取负）
 * ＋ 三个放电档上限（正整数、互不相同）。不需要的档位可以把上限设得很高。
 */
@Composable
private fun PowerStageDialog(
    initial: List<Int>,
    onDismiss: () -> Unit,
    onConfirm: (List<Int>) -> Unit,
) {
    val sub0 = initial.firstOrNull { it < 0 } ?: DEFAULT_POWER_STAGES.first()
    val caps0 = powerGaugeCaps(initial).ifEmpty { DEFAULT_POWER_STAGES.drop(1) }
    var sub by remember { mutableStateOf(sub0.toString()) }
    var s1 by remember { mutableStateOf(caps0.getOrNull(0)?.toString() ?: "1000") }
    var s2 by remember { mutableStateOf(caps0.getOrNull(1)?.toString() ?: "3000") }
    var s3 by remember { mutableStateOf(caps0.getOrNull(2)?.toString() ?: "5000") }
    var error by remember { mutableStateOf<String?>(null) }
    fun parsed(): List<Int>? = parsePowerStages(sub, listOf(s1, s2, s3))
    val fields = listOf(
        "副档位上限（W，充电/动能回收）" to sub,
        "一档上限（W）" to s1,
        "二档上限（W）" to s2,
        "三档上限（W）" to s3,
    )
    val setters = listOf<(String) -> Unit>(
        { sub = it; error = null }, { s1 = it; error = null },
        { s2 = it; error = null }, { s3 = it; error = null },
    )
    OverlayDialog(show = true, onDismissRequest = onDismiss) {
        BoxWithConstraints(Modifier.fillMaxWidth().imePadding()) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = maxHeight).clip(RoundedCornerShape(22.dp))
                .background(COUITheme.colorScheme.cardBackground).padding(18.dp)
        ) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            CouiText("功率阶梯（换挡进度条）", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = COUITheme.colorScheme.labelPrimary)
            CouiText("副档位=充电/动能回收共用的量程（如 -1500，填正数也按负值存）；" +
                    "三个放电档填上限，功率升到上限就换下一档，不需要的档位可以把上限设得很高",
                fontSize = 10.5.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.padding(top = 4.dp))
            fields.forEachIndexed { i, (label, value) ->
                CouiTextField(
                    value = value,
                    // 不过滤/截断输入，非法数字明确报错，不能静默变成另一档值。
                    onValueChange = setters[i],
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = label,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = COUITheme.colorScheme.labelPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
            error?.let { CouiText(it, fontSize = 10.sp, color = COUITheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                CouiTextButton(text = "取消", onClick = onDismiss)
                CouiTextButton(text = "确定", onClick = {
                    val v = parsed()
                    if (v == null) error = "四档均需 1~999999W 整数：副档可为负，放电档为正且互不相同"
                    else onConfirm(v)
                })
            }
        }
        }
    }
}

fun BmsStatus.metrics(off: Boolean = !hasData): List<Metric> {
    // 卡3 只显示电流与功率；总压/循环/平均/最高/最低/压差由单体电压卡等其它卡片展示，不再重复
    if (off) return listOf(
        Metric("电流", "--", "A"),
        Metric("功率", "--", "W"),
    )
    return listOf(
        Metric("电流", "%.1f".fmt(current), "A"),
        Metric("功率", power.toString(), "W"),
    )
}

/* ---------- 保护/告警双卡 ---------- */

@Composable
fun ProtectAlarmCards(status: BmsStatus, onSeeAll: () -> Unit, modifier: Modifier = Modifier) {
    // 电量计没有保护/告警位域：整块隐藏（否则永远是两张空卡）
    val caps by MockBms.caps.collectAsState()
    if (!caps.protectAlarm) return
    // 新板只有收到真实保护/告警位才显示；空数据时隐藏整块，避免空占位卡。
    if (!status.hasData) return
    if (status.protectList.isEmpty() && status.alarmList.isEmpty()) return
    // IntrinsicSize.Min：两卡按内容较多的一侧撑齐高度（一侧空一侧有条目时不再一高一低）
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 条目圆点对齐官方小程序：保护=绿、告警=橙（官方圆点素材色，2026-11-04 复核）
        if (caps.antDetails || status.protectList.isNotEmpty()) PwCard("保护信息", status.protectList.size,
               if (isDarkScheme()) BmsColors.ProtectDotDark else BmsColors.ProtectDot,
               status.protectList, status.hasData, onSeeAll, Modifier.weight(1f))
        if (caps.antDetails || status.alarmList.isNotEmpty()) PwCard("告警信息", status.alarmList.size,
               if (isDarkScheme()) BmsColors.WarnDotDark else BmsColors.WarnDot,
               status.alarmList, status.hasData, onSeeAll, Modifier.weight(1f))
    }
}

@Composable
private fun PwCard(
    title: String,
    count: Int?,
    dot: Color,
    items: List<String>,
    hasData: Boolean,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.clip(CardShape).background(COUITheme.colorScheme.cardBackground).padding(CardPadding)) {
        Row { CouiText(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelPrimary)
            Spacer(Modifier.weight(1f)); CouiText(count?.toString() ?: "--", fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelSecondary) }
        if (!hasData) {
            CouiText("未连接 · 无数据", fontSize = 10.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.padding(top = 3.dp))
        } else if (items.isEmpty()) {
            CouiText(if (title == "保护信息") "无保护动作" else "无普通告警", fontSize = 10.sp, color = COUITheme.colorScheme.labelSecondary, modifier = Modifier.padding(top = 3.dp))
        } else items.take(3).forEach {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                StatusDot(dot, 5.dp); Spacer(Modifier.width(5.dp))
                CouiText(it, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelSecondary)
            }
        }
        // 无数据时不给点：点开只会看到空详情
        CouiText(
            "查看全部 ›", fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
            color = if (hasData) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelSecondary,
            modifier = Modifier.padding(top = 5.dp).then(if (hasData) Modifier.clickable { onSeeAll() } else Modifier),
        )
    }
}

/** 协议约定 -40℃ = 该路未接传感器（RealtimeDecoder 同注），界面直接隐藏 */
internal const val TEMP_NOT_CONNECTED = -40.0

/**
 * 温度卡：过滤协议未接哨兵，保留所有其他有效通道；按宽度/字体缩放减列。
 */
@Composable
fun TempCard(temps: List<Pair<String, Double>>, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        val present = presentTemperatures(temps)
        SectionHeader("温度", tail = if (present.isEmpty()) "--" else present.size.toString() + " 路")
    // 温度卡：没有有效温度就不占位（连接后也不显示“未连接 · 无数据”）。
    if (present.isEmpty()) return@SectionCard
        // 所有有效通道都保留，包括电量计报告的「电池」「环境」等未分类名称。
        AdaptiveCardGrid(present, minWidth = 112.dp, maxColumns = 3, spacing = 6.dp) { temp, mod ->
            TempBox(temp.first, temp.second, mod)
        }
    }
}

@Composable
private fun TempBox(label: String, value: Double?, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(COUITheme.colorScheme.container4).padding(horizontal = 9.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        CouiText(label, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = COUITheme.colorScheme.labelSecondary)
        CouiText(if (value == null) "--" else "%.1f°".fmt(value), fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelPrimary, maxLines = 1, softWrap = false)
    }
}

/* ---------- 单体电压网格 ---------- */

@Composable
fun CellGridCard(cells: List<CellV>, modifier: Modifier = Modifier,
                 avgCell: String = "--", deltaCell: String = "--",
                 maxCell: String = "--", minCell: String = "--") {
    SectionCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            CouiText(if (cells.isEmpty()) "单体电压" else "单体电压 × ${cells.size}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = COUITheme.colorScheme.labelPrimary)
            if (cells.isNotEmpty()) CouiText("平均：${avgCell}V  压差：${deltaCell}V",
                fontSize = 9.5.sp, color = COUITheme.colorScheme.labelSecondary)
        }
        if (cells.isEmpty()) {
            // 电量计（蓝宝）没有逐串，但有最高/最低/压差：这里退化为一行汇总，而不是空卡
            val hasMinMax = maxCell != "--" || minCell != "--"
            if (hasMinMax) {
                AdaptiveCardGrid(listOf("最高" to maxCell, "最低" to minCell, "平均" to avgCell, "压差" to deltaCell)
                    .filter { it.second != "--" }, minWidth = 72.dp, maxColumns = 4) { stat, mod -> MiniStat(stat.first, stat.second, mod) }
            } else {
                CouiText("未连接 · 无数据", fontSize = 10.5.sp, color = COUITheme.colorScheme.labelSecondary,
                    modifier = Modifier.padding(vertical = 2.dp))
            }
            return@SectionCard
        }
        // 正常档最多五列；窄窗/特大字体按有效宽度减列，读数不能逐字竖排。
        AdaptiveCardGrid(cells, minWidth = 64.dp, maxColumns = 5, spacing = 4.dp) { cell, mod -> CellBox(cell, mod) }
        CouiText(
            "最高/最低以颜色区分 · 均衡带绿点",
            fontSize = 8.sp, color = COUITheme.colorScheme.labelSecondary,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).background(COUITheme.colorScheme.container4).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CouiText(label, fontSize = 8.5.sp, color = COUITheme.colorScheme.labelSecondary, fontWeight = FontWeight.Bold)
        CouiText(value, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = COUITheme.colorScheme.labelPrimary)
    }
}

@Composable
private fun CellBox(c: CellV, modifier: Modifier = Modifier) {
    // 扁平芯片：普通格=灰底，最高/最低=同色淡底 + 彩色数值（不再用彩色描边）
    val bg = when {
        c.isMax -> BmsColors.CellMax.copy(alpha = if (isDarkScheme()) .26f else .16f)
        c.isMin -> BmsColors.CellMin.copy(alpha = if (isDarkScheme()) .26f else .14f)
        else -> COUITheme.colorScheme.container4
    }
    val valueColor = when {
        c.isMax -> if (isDarkScheme()) Color(0xFFE5A84B) else BmsColors.CellMax
        c.isMin -> if (isDarkScheme()) Color(0xFF7FA9FF) else BmsColors.CellMin
        else -> COUITheme.colorScheme.labelPrimary
    }
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(vertical = 3.dp)
            .clearAndSetSemantics {
                contentDescription = "第 ${c.index} 节，" + (if (c.missing) "无读数" else "%.3f 伏".fmt(c.volt))
                stateDescription = cellStateLabels(c).joinToString("，")
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CouiText("${c.index}", fontSize = 8.5.sp, color = COUITheme.colorScheme.labelSecondary, fontWeight = FontWeight.Bold)
            CouiText(if (c.missing) "--" else "%.3f".fmt(c.volt), fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace, color = valueColor, maxLines = 1, softWrap = false)
            // 最高/最低不再写字：格子淡底 + 数值着色已经表意（2026-11-04 反馈），
            // 状态语义仍由 stateDescription 提供给读屏
        }
        // 均衡中的电芯右上角一枚绿点（与网页版 .cell .bal 同款）：
        // 「均」字挤在串号边上既不美观也难分辨；读屏仍由 stateDescription 朗读「均衡」
        if (!c.missing && c.balancing) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp)
                .size(5.dp).clip(CircleShape)
                .background(COUITheme.colorScheme.primary)
        )
    }
}

/* ---------- 趋势图（Canvas 简单折线） ---------- */

@Composable
fun TrendCard(current: List<Float>, volt: List<Float>, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        SectionHeader("趋势 · 近 5 分钟", tail = "— 电流 ─ 电压")
        val primaryColor = COUITheme.colorScheme.primary
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(52.dp)) {
            val w = size.width; val h = size.height
            fun line(data: List<Float>, color: Color) {
                if (data.size < 2) return
                val path = androidx.compose.ui.graphics.Path()
                data.forEachIndexed { i, v ->
                    val x = w * i / (data.size - 1)
                    val y = h * (1f - v)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f))
            }
            line(volt, BmsColors.CellMax)
            line(current, primaryColor)
        }
    }
}

/* ---------- 通用大按钮行 ---------- */

@Composable
fun ControlButtonsRow(
    chargeOn: Boolean, dischargeOn: Boolean,
    onCharge: () -> Unit, onDischarge: () -> Unit, onForce: () -> Unit,
    modifier: Modifier = Modifier,
    /** 未连接时置灰：否则点了只会走一遍确认框再被设备拒绝 */
    enabled: Boolean = true,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BigPill("充电开关", chargeOn, Modifier.weight(1f), enabled = enabled, onClick = onCharge)
        BigPill("放电开关", dischargeOn, Modifier.weight(1f), enabled = enabled, onClick = onDischarge)
        val (fbg, ffg) = if (enabled) warnPair()
            else COUITheme.colorScheme.container4 to COUITheme.colorScheme.labelSecondary
        Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(14.dp))
            .background(fbg)
            .then(if (enabled) Modifier.clickable { onForce() } else Modifier),
            contentAlignment = Alignment.Center) {
            CouiText("强制充电", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ffg)
        }
    }
}

@Composable
private fun BigPill(
    text: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val (bg, fg) = when {
        !enabled -> COUITheme.colorScheme.container4 to COUITheme.colorScheme.labelSecondary
        on -> okPair()
        else -> COUITheme.colorScheme.container4 to COUITheme.colorScheme.labelPrimary
    }
    Box(modifier.height(32.dp).clip(RoundedCornerShape(14.dp)).background(bg)
        .then(if (enabled) Modifier.clickable { onClick() } else Modifier), contentAlignment = Alignment.Center) {
        CouiText(text, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

