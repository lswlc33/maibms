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
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.state.ToggleableState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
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
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentColors
import io.github.suqi8.coui.kmp.basic.RadioButton as CouiRadioButton
import io.github.suqi8.coui.kmp.basic.RollingNumber as CouiRollingNumber
import io.github.suqi8.coui.kmp.basic.Switch as CouiSwitch
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.TopTips
import io.github.suqi8.coui.kmp.basic.TopTipsDefaults
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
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
    COUITheme.colorScheme.container12 to COUITheme.colorScheme.green

@Composable
fun warnPair(): Pair<Color, Color> =
    COUITheme.colorScheme.container12 to COUITheme.colorScheme.orange

@Composable
fun dangerPair(): Pair<Color, Color> =
    COUITheme.colorScheme.container12 to COUITheme.colorScheme.error

@Composable
fun StatusDot(color: Color, size: Dp = 7.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/** 图形卡片四边统一留白；设置行由 COUI CardListGroup 管理自己的内距。 */
val CardPadding: Dp = 16.dp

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
    PreferenceCategory(
        title = title,
        endWidget = if (tail != null) {
            { CouiText(tail, color = COUITheme.colorScheme.labelSecondary) }
        } else null,
    )
}

/** 图形卡片内标题：保持图表/指标的布局，不套设置分组的外边距。 */
@Composable
fun DashboardCardHeader(title: String, tail: String? = null) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CouiText(title, fontSize = 16.sp, fontWeight = FontWeight.Medium,
            color = COUITheme.colorScheme.labelPrimary, modifier = Modifier.weight(1f))
        if (tail != null) CouiText(tail, fontSize = 12.sp, color = COUITheme.colorScheme.labelSecondary)
    }
}

/** 设置/列表单行：图标 + 标题 [+ 行内值] + 控件 */
@Composable
fun SettingRow(
    icon: String? = null,
    title: String,
    inlineValue: String? = null,
    danger: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    BasicComponent(
        title = title,
        titleColor = BasicComponentColors(
            color = if (danger) COUITheme.colorScheme.error else COUITheme.colorScheme.labelPrimary,
            disabledColor = COUITheme.colorScheme.labelTertiary,
        ),
        startAction = icon?.let { value -> { CouiText(value) } },
        endActions = {
            if (inlineValue != null) CouiText(inlineValue, color = COUITheme.colorScheme.labelSecondary)
            if (inlineValue != null && trailing != null) Spacer(Modifier.width(8.dp))
            trailing?.invoke()
        },
        onClick = onClick,
    )
}

/** 整行只有一份开关语义；未知保持 Indeterminate 并显示减号，不伪装成关闭。 */
@Composable
fun SwitchSettingRow(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    SwitchSettingRow(title, checked, enabled, unknown = false, onChange = onChange)

@Composable
fun SwitchSettingRow(
    title: String, checked: Boolean, enabled: Boolean = true,
    unknown: Boolean, onChange: (Boolean) -> Unit,
) {
    val actionable = enabled && !unknown
    BasicComponent(
        title = title,
        modifier = Modifier
            .triStateToggleable(
                state = switchState(checked, unknown), enabled = actionable, role = Role.Switch,
                onClick = { onChange(!checked) },
            )
            .semantics(mergeDescendants = true) { stateDescription = switchStateText(checked, unknown) },
        titleColor = BasicComponentColors(
            color = if (actionable) COUITheme.colorScheme.labelPrimary else COUITheme.colorScheme.labelSecondary,
            disabledColor = COUITheme.colorScheme.labelTertiary,
        ),
        endActions = {
            Row(
                Modifier.clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (unknown) {
                    CouiText("未知", color = COUITheme.colorScheme.labelSecondary)
                    Box(
                        Modifier.width(52.dp).height(32.dp).clip(CircleShape)
                            .background(COUITheme.colorScheme.container4),
                        contentAlignment = Alignment.Center,
                    ) { CouiText("−", color = COUITheme.colorScheme.labelSecondary) }
                } else {
                    CouiSwitch(checked = checked, onCheckedChange = null, enabled = actionable)
                }
            }
        },
    )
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
        level >= 3 -> COUITheme.colorScheme.container12 to COUITheme.colorScheme.green
        level > 0 -> warnPair()
        else -> COUITheme.colorScheme.container4 to COUITheme.colorScheme.labelSecondary
    }
    CouiButton(
        minWidth = 0.dp,
        minHeight = 40.dp,
        insideMargin = PaddingValues(horizontal = 8.dp),
        colors = io.github.suqi8.coui.kmp.basic.ButtonDefaults.buttonColors(color = Color.Transparent),
        onClick = onClick,
    ) {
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
        WriteAccess.EDIT -> COUITheme.colorScheme.container12 to COUITheme.colorScheme.green
        WriteAccess.READ_ONLY -> warnPair()
        WriteAccess.DENIED -> COUITheme.colorScheme.container4 to COUITheme.colorScheme.labelSecondary
    }
    CouiButton(
        minWidth = 0.dp,
        minHeight = 40.dp,
        insideMargin = PaddingValues(horizontal = 8.dp),
        colors = io.github.suqi8.coui.kmp.basic.ButtonDefaults.buttonColors(color = Color.Transparent),
        onClick = onClick,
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
    CouiRadioButton(selected = selected, onClick = null)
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
        else -> COUITheme.colorScheme.container12 to COUITheme.colorScheme.blue
    }
    TopTips(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        actionText = action,
        onAction = if (action != null) {
            {
                if (onAction != null) onAction() else dismissed = true
                if (onAction == null && dismissedKey != null) AppStore.put(dismissedKey, "1")
            }
        } else null,
        colors = TopTipsDefaults.topTipsColors(containerColor = bg, contentColor = fg),
    )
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
        modifier.testTag("battery-card")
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
        // 三槽固定锚点：左数据、右上入口、右下连接态与 SOC。
        // 只有数字字号按实际字宽收敛，各档界面大小都不改变相对位置。
        Layout(
            modifier = Modifier.fillMaxWidth().padding(CardPadding),
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        FittedCardText(
                            text = if (status.hasReading("voltage")) "%.${caps.voltageDecimals}f".fmt(status.totalVoltage) else "--",
                            style = COUITheme.textStyles.bodyXL.copy(
                                fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace,
                            ),
                            preferredFontSize = 30, minFontSize = 18,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        CouiText(
                            " V", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            color = COUITheme.colorScheme.labelPrimary,
                            modifier = Modifier.padding(start = 3.dp, bottom = 5.dp),
                        )
                    }
                    CouiText(
                        devName, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = COUITheme.colorScheme.labelPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    val cycleLine = buildList {
                        if (caps.cycleCapacity && status.hasReading("cycleCapacity")) add("${status.totalCycleAh}Ah 循环")
                        if (caps.cycleCount && status.hasReading("cycles")) add("循环 ${status.cycles} 次")
                        if (caps.runtime && status.hasReading("runtime")) add(status.runtime)
                    }.joinToString(" · ")
                    if (cycleLine.isNotEmpty()) CouiText(
                        cycleLine, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        color = COUITheme.colorScheme.labelPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    if (showPerm && caps.permission) Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("battery-permission")
                            .clip(RoundedCornerShape(99.dp))
                            .background(COUITheme.colorScheme.cardBackground)
                            .clickable { onPermClick() }
                            .padding(horizontal = 9.dp, vertical = 2.dp),
                    ) {
                        CouiText(
                            "权限 " + status.permissionLevel.toString() + " 级",
                            fontSize = 9.sp, fontWeight = FontWeight.Bold,
                            color = COUITheme.colorScheme.primary, maxLines = 1, softWrap = false,
                        )
                        CouiText("▾", fontSize = 7.sp, color = COUITheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 2.dp))
                    }
                    collapsedRelayHint?.let { hint ->
                        Box(
                            Modifier.clip(RoundedCornerShape(99.dp))
                                .background(COUITheme.colorScheme.cardBackground)
                                .padding(horizontal = 9.dp, vertical = 2.dp),
                        ) {
                            CouiText(
                                hint + " ▾", fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                color = COUITheme.colorScheme.primary, maxLines = 1, softWrap = false,
                            )
                        }
                    }
                }
                Box(
                    Modifier.testTag("battery-soc")
                        .clip(RoundedCornerShape(99.dp))
                        .background(COUITheme.colorScheme.cardBackground)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    val conn = connLabel ?: when {
                        status.connected -> "已连接"
                        everConnected -> "重连中"
                        else -> "未连接"
                    }
                    val pct = socText ?: (if (status.hasReading("soc")) status.soc.toString() + "%" else "--")
                    val connectionText = if (caps.antDetails || status.hasReading("soc")) "$conn · $pct" else conn
                    FittedCardText(
                        text = connectionText,
                        style = COUITheme.textStyles.bodyM.copy(
                            fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace,
                        ),
                        preferredFontSize = 12, minFontSize = 10,
                    )
                }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val gap = 8.dp.roundToPx()
            val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
            // 右侧最多一半宽，留足左侧电压空间；两个入口共用右边缘。
            val endConstraints = loose.copy(maxWidth = width / 2)
            val topEnd = measurables[1].measure(endConstraints)
            val bottomEnd = measurables[2].measure(endConstraints)
            val endWidth = maxOf(topEnd.width, bottomEnd.width)
            val startWidth = (width - endWidth - gap).coerceAtLeast(0)
            val start = measurables[0].measure(loose.copy(minWidth = startWidth, maxWidth = startWidth))
            val height = maxOf(start.height, topEnd.height + gap + bottomEnd.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                start.placeRelative(0, 0)
                topEnd.placeRelative(width - topEnd.width, 0)
                bottomEnd.placeRelative(width - bottomEnd.width, height - bottomEnd.height)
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
        // 状态/容量保持横排：六项固定两列三行，不随大小或系统字体退成六行。
        val columns = if (rows.size > 1 && (caps.mos || caps.balance || caps.capacity)) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { cell -> SRow(cell.first, cell.second, cell.third, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun SRow(dot: Color, label: String, value: String, modifier: Modifier = Modifier) {
    // 两列三行保持不变；长 MOS 原因按实际剩余字宽收敛，避免大档位另起一行。
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(dot)
            Spacer(Modifier.width(6.dp))
            CouiText(label, fontSize = 10.sp, color = COUITheme.colorScheme.labelSecondary,
                maxLines = 1, softWrap = false, modifier = Modifier.testTag("status-label-" + label))
        }
        FittedCardText(
            text = value,
            style = COUITheme.textStyles.bodyXL.copy(
                fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace,
            ),
            preferredFontSize = 10, minFontSize = 8,
            modifier = Modifier.weight(1f).wrapContentWidth(Alignment.End).testTag("status-value-" + label),
        )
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
    val caps = MockBms.caps.collectAsState().value
    val metrics = status.metrics().filter { metric ->
        caps.antDetails || status.hasReading(if (metric.label == "电流") "current" else "power")
    }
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
    val gaugeActive = gaugeOn && stages.isNotEmpty() && (caps.antDetails || status.hasReading("power"))
    val bgOn = gaugeActive
    /** 当前条号：0 = 副档位（充电/动能回收，反向绿条）；1/2/3 = 放电档 */
    val barIdx = if (hasData) powerGaugeBarIndex(powerW, stages) else 1
    /** 顶破末档上限：立牌左右轻摇表示到顶 */
    val overTop = hasData && powerGaugeOverTop(powerW, stages)
    // 主前景不降透明度：读数、标签与时间说明在各档底色上都清楚。
    val labelColor = COUITheme.colorScheme.labelPrimary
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        metrics.forEach { metric -> CenterMetric(metric, labelColor, Modifier.weight(1f)) }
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

private data class RollingCardPart(val text: String, val number: Int? = null, val numberIndex: Int = -1)

private val RollingCardDigits = Regex("[0-9]+")

/** 保留原格式字符串；小数、前导零、符号、单位与连接态不经二次数值换算。 */
private fun rollingCardParts(text: String): List<RollingCardPart> = buildList {
    var start = 0
    RollingCardDigits.findAll(text).forEachIndexed { index, match ->
        if (match.range.first > start) add(RollingCardPart(text.substring(start, match.range.first)))
        val digits = match.value
        // COUI 2.1.0 RollingNumber 只接 Int，minDigits 最多十位；越界仍原样显示。
        add(RollingCardPart(digits, digits.takeIf { it.length <= 10 }?.toIntOrNull(), index))
        start = match.range.last + 1
    }
    if (start < text.length) add(RollingCardPart(text.substring(start)))
}

/** 真正的 COUI RollingNumber 承担数字动画；静态分隔符与整段读屏语义保持原文。 */
@Composable
private fun RollingCardText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val parts = remember(text) { rollingCardParts(text) }
    if (parts.none { it.number != null }) {
        CouiText(text, modifier = modifier, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        return
    }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val digitWidth = remember(style, density) { textMeasurer.measure("0", style).size.width }
    Row(
        modifier.clipToBounds().clearAndSetSemantics { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        parts.forEachIndexed { index, part ->
            // 负号出现/消失不重建整数、小数的动画状态；未知态分支则会移除数字组件。
            key(if (part.number != null) part.numberIndex else -index - 1) {
                if (part.number != null) {
                    CouiRollingNumber(
                        value = part.number,
                        // 锁住目标字宽，跨位数的旧数字不把小数点/单位临时挤走。
                        modifier = Modifier.width(with(density) { (digitWidth * part.text.length).toDp() }),
                        rollOnesDigit = true, minDigits = part.text.length, style = style,
                    )
                } else {
                    CouiText(part.text, style = style, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** 固定横排中的单行数字：按 COUI 数字格的实际字宽收敛字号，不改变卡片锚点。 */
@Composable
private fun FittedCardText(
    text: String,
    style: TextStyle,
    preferredFontSize: Int,
    minFontSize: Int,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val parts = remember(text) { rollingCardParts(text) }
    BoxWithConstraints(modifier) {
        val availableWidth = constraints.maxWidth
        fun fits(size: Int): Boolean {
            val sizedStyle = style.copy(fontSize = size.sp)
            val digitWidth = textMeasurer.measure("0", sizedStyle).size.width
            return parts.sumOf { part ->
                if (part.number != null) digitWidth * part.text.length
                else textMeasurer.measure(part.text, sizedStyle, maxLines = 1, softWrap = false).size.width
            } <= availableWidth
        }
        var low = minFontSize
        var high = preferredFontSize
        while (low < high) {
            val size = (low + high + 1) / 2
            if (fits(size)) low = size else high = size - 1
        }
        val fittedStyle = style.copy(fontSize = low.sp, color = COUITheme.colorScheme.labelPrimary)
        if (fits(low)) {
            RollingCardText(text, style = fittedStyle)
        } else {
            // 极端约束仍沿用旧的最小字号/省略策略，避免裁掉一半数字被误读。
            CouiText(text, style = fittedStyle, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 居中大读数：电流/功率的横向位置固定，数字始终使用不透明主前景。 */
@Composable
private fun CenterMetric(m: Metric?, labelColor: Color, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (m == null) {
            CouiText("--", fontSize = 10.sp, color = labelColor)
            return@Column
        }
        CouiText("${m.label} · ${m.unit}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = labelColor, maxLines = 1)
        FittedCardText(
            text = m.value,
            style = COUITheme.textStyles.bodyXL.copy(
                fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace,
            ),
            preferredFontSize = 22, minFontSize = 12,
        )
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
    val colors = COUITheme.colorScheme
    val caps = powerGaugeCaps(stages)
    val barIdx = if (hasData && powerW != null) powerGaugeBarIndex(powerW, stages) else 1
    val fill = if (hasData && powerW != null) powerGaugeBarFill(powerW, stages) else 0f
    val reversed = barIdx == 0
    // 档位语义保留；主色跟随 Monet，蓝/红取 COUI 语义令牌。
    val base = when {
        !hasData -> colors.labelTertiary
        reversed || caps.size <= 1 || barIdx == 1 -> colors.primary
        barIdx >= caps.size -> colors.error
        else -> colors.blue
    }
    val animFill by animateFloatAsState(fill, tween(180))
    val animBase by animateColorAsState(base, tween(250))
    // 在不透明主题卡面上混色，避免两层透明色叠出浓底。
    val track = readableGaugeSurface(colors.cardBackground, animBase, colors.labelPrimary,
        if (dark) 0.08f else 0.05f)
    val filled = readableGaugeSurface(colors.cardBackground, animBase, colors.labelPrimary,
        if (dark) 0.24f else 0.18f)
    Box(
        modifier.background(track),
        contentAlignment = if (reversed) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        if (animFill > 0f) Box(
            Modifier.fillMaxHeight().fillMaxWidth(animFill.coerceIn(0f, 1f)).background(filled)
        )
    }
}

/** 自定义种子/Monet 下也优先保护主前景的 4.5:1 对比度。 */
private fun readableGaugeSurface(surface: Color, tint: Color, foreground: Color, fraction: Float): Color {
    var amount = fraction
    repeat(8) {
        val candidate = lerp(surface, tint, amount)
        val text = foreground.compositeOver(candidate)
        val light = maxOf(text.luminance(), candidate.luminance())
        val dark = minOf(text.luminance(), candidate.luminance())
        if ((light + 0.05f) / (dark + 0.05f) >= 4.5f) return candidate
        amount *= 0.5f
    }
    return surface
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
    val blur = panelBlur(io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults::bottomSheet)
    AppBottomSheet(
        show = true, onDismissRequest = onDismiss,
        backgroundModifier = blur?.backgroundModifier ?: Modifier,
        backgroundColor = blur?.backgroundColor ?: COUITheme.colorScheme.cardBackground,
        materialStroke = blur != null,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().imePadding()) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = maxHeight).padding(18.dp)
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
            DialogButtonBar(
                negative = DialogButtonBarAction("取消", onClick = onDismiss),
                positive = DialogButtonBarAction("确定", recommended = true, onClick = {
                    val v = parsed()
                    if (v == null) error = "四档均需 1~999999W 整数：副档可为负，放电档为正且互不相同"
                    else onConfirm(v)
                }),
            )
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
        Metric("电流", if (hasReading("current")) "%.1f".fmt(current) else "--", "A"),
        Metric("功率", if (hasReading("power")) power.toString() else "--", "W"),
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
    // 父级取较多内容的高度，两个子卡同时填满该高度。
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 条目圆点对齐官方小程序：保护=绿、告警=橙（官方圆点素材色，2026-11-04 复核）
        if (caps.antDetails || status.protectList.isNotEmpty()) PwCard("保护信息", status.protectList.size,
               if (isDarkScheme()) BmsColors.ProtectDotDark else BmsColors.ProtectDot,
               status.protectList, status.hasData, onSeeAll, Modifier.weight(1f).fillMaxHeight().testTag("protect-card"))
        if (caps.antDetails || status.alarmList.isNotEmpty()) PwCard("告警信息", status.alarmList.size,
               if (isDarkScheme()) BmsColors.WarnDotDark else BmsColors.WarnDot,
               status.alarmList, status.hasData, onSeeAll, Modifier.weight(1f).fillMaxHeight().testTag("alarm-card"))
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
        Spacer(Modifier.weight(1f))
        // 两侧入口固定底部；无数据时仍不可点。
        CouiText(
            "查看全部 ›", fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
            color = if (hasData) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelSecondary,
            modifier = Modifier.padding(top = 5.dp).then(if (hasData) Modifier.clickable { onSeeAll() } else Modifier),
        )
    }
}

/** 协议约定 -40℃ = 该路未接传感器（RealtimeDecoder 同注），界面直接隐藏 */
internal const val TEMP_NOT_CONNECTED = -40.0

/** 温度卡保留全部有效通道，最多三列；六路始终为三列两行。 */
@Composable
fun TempCard(temps: List<Pair<String, Double>>, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        val present = presentTemperatures(temps)
        DashboardCardHeader("温度", tail = if (present.isEmpty()) "--" else present.size.toString() + " 路")
        if (present.isEmpty()) return@SectionCard
        val columns = minOf(3, present.size)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            present.withIndex().toList().chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { (index, temp) ->
                        TempBox(temp.first, temp.second, Modifier.weight(1f).testTag("temp-cell-$index"))
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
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
        CouiText(label, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = COUITheme.colorScheme.labelSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        RollingCardText(
            if (value == null) "--" else "%.1f°".fmt(value),
            style = COUITheme.textStyles.bodyXL.copy(
                fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                color = COUITheme.colorScheme.labelPrimary,
            ),
        )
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
        RollingCardText(
            value,
            style = COUITheme.textStyles.bodyXL.copy(
                fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                color = COUITheme.colorScheme.labelPrimary,
            ),
        )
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
        c.isMax -> COUITheme.colorScheme.orange
        c.isMin -> COUITheme.colorScheme.blue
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
                .background(COUITheme.colorScheme.green)
        )
    }
}

/* ---------- 趋势图（Canvas 简单折线） ---------- */

@Composable
fun TrendCard(current: List<Float>, volt: List<Float>, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        DashboardCardHeader("趋势 · 近 5 分钟", tail = "━ 电流  ┄ 电压")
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
    /** 尚未收到开关状态时，显示未知并禁用切换。 */
    unknown: Boolean = false,
    /** 未连接时置灰：否则点了只会走一遍确认框再被设备拒绝 */
    enabled: Boolean = true,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BigPill("充电开关", chargeOn, Modifier.weight(1f), enabled = enabled, unknown = unknown, onClick = onCharge)
        BigPill("放电开关", dischargeOn, Modifier.weight(1f), enabled = enabled, unknown = unknown, onClick = onDischarge)
        CouiButton(
            modifier = Modifier.weight(1f),
            enabled = enabled,
            onClick = onForce,
        ) { CouiText("强制充电", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun BigPill(
    text: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    unknown: Boolean = false,
    onClick: () -> Unit,
) {
    CouiButton(
        modifier = modifier.semantics {
            stateDescription = switchStateText(on, unknown)
            toggleableState = switchState(on, unknown)
        },
        enabled = enabled && !unknown,
        onClick = onClick,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CouiText(text, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            CouiText(if (unknown) "− 未知" else if (on) "已开启" else "已关闭", fontSize = 10.sp)
        }
    }
}

