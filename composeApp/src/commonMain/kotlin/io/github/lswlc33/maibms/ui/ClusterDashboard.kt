package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults as CouiButtonDefaults
import io.github.suqi8.coui.kmp.basic.TagView
import io.github.suqi8.coui.kmp.theme.COUITheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lswlc33.maibms.data.AppStore
import io.github.lswlc33.maibms.data.Bms
import io.github.lswlc33.maibms.data.BmsStatus
import io.github.lswlc33.maibms.data.MockBms
import io.github.lswlc33.maibms.data.fmt
import io.github.lswlc33.maibms.data.fmtRemainingMin
import io.github.lswlc33.maibms.data.hasReading
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.sin
import io.github.suqi8.coui.kmp.basic.Text as CouiText

/**
 * 横屏表盘（仪表总成）：左盘总电压 + 中央 SOC 芯区 + 右盘功率，顶/底横条包夹。
 * 由 `Plan/横屏仪表原型.html` 定稿（A 案「新能源简洁」：弧量填充、无指针、大数字居盘心），
 * 数学全部来自 [ClusterMath]（原型「静态函数表」的 Kotlin 直迁），绘制口径与其 JS 逐项对应。
 *
 * 仪表绘制沿用专业刻度与弧线布局，表面与仪表色彩跟随 COUI 主题 tokens；
 * 竖屏布局由 DashboardScreen 的宽度断点（≥600dp）自动切换进来。
 */
private data class ClusterPalette(
    val face0: Color, val face1: Color, val line: Color,
    val fg: Color, val fg2: Color, val fg3: Color, val track: Color,
    val green: Color, val teal: Color, val blue: Color, val amber: Color, val red: Color,
)

@Composable
fun ClusterDashboard(
    status: BmsStatus,
    modifier: Modifier = Modifier,
    onExit: () -> Unit = {},
) {
    var useKw by remember { mutableStateOf(AppStore.clusterPowerKw) }
    val link by Bms.repository.linkState.collectAsState()
    val stalled by Bms.repository.stalled.collectAsState()
    val readError by MockBms.readError.collectAsState()
    // 电压小数位按家族能力位（陆行官方 1 位、保护板/蓝宝 2 位），与竖屏大卡同一口径
    val caps by MockBms.caps.collectAsState()
    val voltsDecimals = caps.voltageDecimals
    val colors = COUITheme.colorScheme
    val palette = ClusterPalette(
        face0 = colors.backgroundWithCard, face1 = colors.background,
        line = colors.divider, fg = colors.labelPrimary, fg2 = colors.labelSecondary,
        fg3 = colors.labelTertiary, track = colors.container4, green = colors.green,
        teal = colors.mint, blue = colors.blue, amber = colors.orange, red = colors.red,
    )
    val connected = link == io.github.lswlc33.maibms.transport.LinkState.Connected
    val linkLost = connected && stalled
    // 沉浸：表盘在组合期间隐藏状态栏+手势条（边缘滑动临时呼出），离开表盘自动恢复
    androidx.compose.runtime.DisposableEffect(Unit) {
        systemBarsImmersive(true)
        onDispose { systemBarsImmersive(false) }
    }

    BoxWithConstraints(
        modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.face0, palette.face1)))
    ) {
        val u = maxWidth / 112f   // 表盘单位的基准：全屏宽的 ~0.9%——16:9 主盒比全屏窄，
        // 字号/间距按它派生才不会溢出（之前按全屏宽派生，六灯排在盒内被裁）
        // 厂家系统（MIUI/HyperOS 实测）在旋转配置变化后会重新显示系统栏——
        // 宽度落定（竖→横）后再挂一次隐藏
        LaunchedEffect(maxWidth) { systemBarsImmersive(true) }
        // 左右对称安全区：两侧都可能有摄像头挖孔与屏幕圆角，内容只在两安全区之间显示
        // （背景铺满全屏）。宽度取 max(左/右 safeDrawing, 屏幕圆角, 50dp)——用户基准约一个
        // 状态栏高度、不小于 50dp。K90 实测：左=挖孔列，右=对称留白，表盘视觉居中。
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val sideSafe = maxOf(
            insets.calculateStartPadding(LayoutDirection.Ltr),
            insets.calculateEndPadding(LayoutDirection.Ltr),
            screenCornerRadius(),
            50.dp,
        )
        // 顶/底条内容也要让开安全区（背景照旧铺满）：iOS 横屏底部是 Home 指示条（约 21pt），
        // iPad 横屏顶部还有一条小状态栏。Android 全屏时这两个 inset 都是 0，行为不变。
        val topSafe = insets.calculateTopPadding()
        val bottomSafe = insets.calculateBottomPadding()
        Column(Modifier.fillMaxSize()) {
            // ---- 顶条：背景延伸出安全区铺满全宽，内容收在安全区内 ----
            Row(
                Modifier.fillMaxWidth()
                    .background(palette.line.copy(alpha = 0.6f))
                    .padding(
                        start = sideSafe + u * 1.9f, end = sideSafe + u * 1.9f,
                        top = u * 0.9f + topSafe, bottom = u * 0.9f,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(u * 2.2f),
            ) {
                Box(
                    Modifier.size(u * 0.95f).clip(CircleShape)
                        .background(when {
                            !connected -> palette.fg3
                            linkLost -> palette.amber
                            else -> palette.green
                        })
                )
                CouiText(
                    status.deviceName, fontSize = (u.value * 1.35).sp, fontWeight = FontWeight.SemiBold,
                    color = palette.fg, maxLines = 1,
                )
                if (caps.permission) ClusterChip("权限 ${status.permissionLevel} 级", u)
                if (caps.runtime && status.hasReading("runtime")) ClusterChip("运行 ${status.runtime}", u)
                Spacer(Modifier.weight(1f))
                // 单位切换（W 默认 / kW），点按即切并落盘
                ClusterChip(if (useKw) "单位 kW" else "单位 W", u) {
                    useKw = !useKw
                    AppStore.clusterPowerKw = useKw
                }
                // 退出仪表视图：回到卡片列（宽窗口里也退、并保持卡片态；Android 上同时解除锁向）
                ClusterChip("退出仪表 ✕", u, onClick = onExit)
            }
            (readError ?: if (linkLost) "设备失联 · 数据停流" else null)?.let { message ->
                Box(Modifier.fillMaxWidth().padding(horizontal = sideSafe + 8.dp, vertical = 8.dp)) {
                    InfoBanner(message, kind = "warn")
                }
            }
            // ---- 三区主视图：16:9 约束（用户定稿）——宽富余按高定宽居中，高富余按宽定高居中；
            //      富余部分只显背景。竖分隔线画满 16:9 盒高（不再通到顶/底条）。
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val availW = maxWidth
                val availH = maxHeight
                // 首选 16:9；高度太扁（<2.4:1 都保不住）时放宽到 2.4:1 保底，避免表盘被压得过小
                val ratio = availW / availH
                val targetRatio = if (ratio > 16f / 9f) 16f / 9f else maxOf(ratio, 2.4f)
                val innerW = if (availW < availH * targetRatio) availW else availH * targetRatio
                val innerH = innerW / targetRatio
                Box(
                    Modifier.width(innerW).height(innerH).align(Alignment.Center)
                ) {
                    Row(Modifier.fillMaxSize()) {
                        ClusterGaugeV(status, Modifier.weight(1.08f).fillMaxHeight(), u, palette, voltsDecimals)
                        ClusterMidColumn(
                            status, connected, linkLost, palette,
                            Modifier.weight(1.18f).fillMaxHeight()
                                .padding(horizontal = u * 1.6f, vertical = u * 0.8f),
                            u,
                        )
                        if (caps.antDetails || status.hasReading("power"))
                            ClusterGaugeP(status, useKw, Modifier.weight(1.08f).fillMaxHeight(), u, palette)
                    }
                    Box(Modifier.align(Alignment.CenterStart).width(u * 0.09f).fillMaxHeight().background(palette.line))
                    Box(Modifier.align(Alignment.CenterEnd).width(u * 0.09f).fillMaxHeight().background(palette.line))
                }
            }
            // ---- 底条：背景延伸出安全区铺满全宽，内容收在安全区内 ----
            ClusterBottomBar(status, u, sideSafe, bottomSafe, palette)
        }
    }
}

/** 顶/底条与顶条按钮通用的胶囊 chip */
@Composable
private fun ClusterChip(text: String, u: Dp, onClick: (() -> Unit)? = null) {
    if (onClick == null) {
        TagView(text = text, modifier = Modifier)
    } else {
        // COUI Button 自带内容布局；不要用 Modifier.height() 把它压到 24dp，
        // 否则按钮的内部文本基线会被裁掉（尤其是横屏仪表的单位/退出标签）。
        CouiButton(
            onClick = onClick,
            minWidth = 0.dp,
            minHeight = (u * 2.5f).coerceAtLeast(36.dp),
            insideMargin = PaddingValues(
                horizontal = u * 1.4f,
                vertical = u * 0.45f,
            ),
        ) {
            CouiText(
                text,
                style = CouiButtonDefaults.textStyleSmall().copy(
                    fontSize = (u.value * 1.1f).sp,
                    lineHeight = (u.value * 1.45f).sp,
                ),
                maxLines = 1,
            )
        }
    }
}

/* ================= 中央芯区 ================= */

@Composable
private fun ClusterMidColumn(
    status: BmsStatus, connected: Boolean, linkLost: Boolean, palette: ClusterPalette,
    modifier: Modifier = Modifier, u: Dp,
) {
    val caps by MockBms.caps.collectAsState()
    // 方向用 chargeDirection()（设备回报状态优先、电流兜底），不再按功率阈值猜：
    // 充电末期功率小，阈值判定会把「充电中」显示成待机/放电。
    val direction = status.chargeDirection()
    val charging = direction == ChargeDirection.Charging
    val remainAh = status.remainCapAh
    Column(
        modifier,
        // 居中而不是贴顶：中央列比内容高（16:9 盒里内容只占约一半高度），贴顶会显得整体偏上
        verticalArrangement = Arrangement.spacedBy(u * 1.15f, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // SOC 大字 + 状态章
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 1.4f)) {
            if (caps.antDetails || status.hasReading("soc")) Row(verticalAlignment = Alignment.Bottom) {
                CouiText(
                    if (status.hasReading("soc")) status.soc.toString() else "--",
                    fontSize = (u.value * 5.6).sp, fontWeight = FontWeight.Light,
                    color = palette.fg, maxLines = 1,
                )
                CouiText("%", fontSize = (u.value * 2.3).sp, color = palette.fg2, modifier = Modifier.padding(bottom = u * 0.7f))
            }
            val state = when {
                !status.hasData -> "未连接" to palette.fg2
                !status.hasReading("power") -> status.battState to palette.fg2
                direction == ChargeDirection.Charging -> "充电" to palette.teal
                direction == ChargeDirection.Discharging -> "放电" to palette.green
                else -> "待机" to palette.fg2
            }
            Box(
                Modifier.clip(RoundedCornerShape(99.dp))
                    .border(0.8.dp, state.second, RoundedCornerShape(99.dp))
                    .padding(horizontal = u * 1.5f, vertical = u * 0.28f)
            ) {
                CouiText(state.first, fontSize = (u.value * 1.5).sp, fontWeight = FontWeight.SemiBold, color = state.second)
            }
        }
        // 10 段电量条（<15% 整条转红）
        val lit = if (status.hasData) ClusterMath.socSegments(status.soc) else 0
        val segColor = if (status.hasData && ClusterMath.socLow(status.soc)) palette.red else palette.green
        if (caps.antDetails || status.hasReading("soc")) Row(
            Modifier.fillMaxWidth().padding(horizontal = u * 0.8f).height(u * 1.85f),
            horizontalArrangement = Arrangement.spacedBy(u * 0.34f),
        ) {
            repeat(10) { i ->
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .clip(RoundedCornerShape(u * 0.3f))
                        .background(if (i < lit) segColor else palette.track)
                )
            }
        }
        // 充电闪电占位（恒高，避免切换时跳动）
        Box(Modifier.height(u * 1.8f)) {
            if (charging) CouiText("⚡ ⚡", fontSize = (u.value * 1.5).sp, color = palette.amber)
        }
        // 剩余时间（扩展段 86/88；0=设备未报 → "--"）：**两行**显示——中央列宽度按 16:9 盒定，
        // 手机横屏（比 16:9 宽）时一行里塞两组「标签+值」会把末尾的值压成逐字换行，
        // 改成每个状态各占一行、各自居中
        if (caps.extTimes && status.hasReading("remainingTime")) Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(u * 0.5f),
        ) {
            if (charging && status.remainChargeMin > 0) ClusterRemainLine("充电剩余", fmtRemainingMin(status.remainChargeMin), u, palette)
            if (!charging && status.remainDischargeMin > 0) ClusterRemainLine("放电剩余", fmtRemainingMin(status.remainDischargeMin), u, palette)
        }
        // 六灯排
        // 六灯排：SpaceEvenly 随列宽自适应分布（fixed 间距在 16:9 盒的中央列里会溢出被裁）
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ClusterLed("连接", u, palette.green, connected, palette)
            if (caps.mos && status.hasReading("mos")) {
                ClusterLed("充电MOS", u, palette.teal, status.chMos == "开启", palette)
                ClusterLed("放电MOS", u, palette.green, status.disMos == "开启", palette)
            }
            if (caps.balance && status.hasReading("balance")) ClusterLed("均衡", u, palette.blue, status.balance == "均衡中", palette)
            if (caps.protectAlarm && status.alarmList.isNotEmpty()) ClusterLed("告警", u, palette.amber, true, palette)
            if (caps.protectAlarm && status.protectList.isNotEmpty()) ClusterLed("保护", u, palette.red, true, palette)
        }
        // 剩余 Ah 供剩余时间旁证（占用空间小，跟随底条数据）
        if (!linkLost && status.hasReading("remaining")) CouiText("剩余 ${fmt1(remainAh)}Ah", fontSize = (u.value * 1.2).sp, color = palette.fg3)
    }
}

/** 中央芯区「剩余时间」的一行：标签 + 值居中、单行不换行（列窄时靠两行排版，不靠断字） */
@Composable
private fun ClusterRemainLine(label: String, value: String, u: Dp, palette: ClusterPalette) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 0.9f),
    ) {
        CouiText(label, fontSize = (u.value * 1.45).sp, color = palette.fg2, maxLines = 1, softWrap = false)
        CouiText(
            value,
            fontSize = (u.value * 1.45).sp, fontWeight = FontWeight.SemiBold, color = palette.fg,
            maxLines = 1, softWrap = false,
        )
    }
}

/** 指示灯：圆点 + 9.5sp 字，灭灯一律暗灰 */
@Composable
private fun ClusterLed(label: String, u: Dp, color: Color, on: Boolean, palette: ClusterPalette) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * 0.35f)) {
        Box(
            Modifier.size(u * 1.45f).clip(CircleShape)
                .background(if (on) color else palette.track)
                .border(0.6.dp, if (on) color else palette.line, CircleShape)
        )
        CouiText(label, fontSize = (u.value * 1.05).sp, color = if (on) palette.fg2 else palette.fg3, maxLines = 1)
    }
}

/* ================= 双盘 ================= */

/** 左盘 · 总电压：量程 串数×2.5~4.5V，红区>过充、琥珀区<过放压在填充之上 */
@Composable
private fun ClusterGaugeV(status: BmsStatus, modifier: Modifier = Modifier, u: Dp, palette: ClusterPalette, voltsDecimals: Int = 2) {
    val textMeasurer = rememberTextMeasurer()
    val hasData = status.hasData
    val cellCount = status.cells.size
    val fillV = status.totalVoltage.toFloat()
    val spec = ClusterMath.voltageSpec(cellCount, fillV)
    val range = spec.range
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        // 半径贴满 Canvas 的 270° 弧足迹（宽 2r × 高 1.707r），双向取 min——瘦长条里由宽度
        // 决定，比按短边算大 ~36%；外发光再留 6% 余量。弧足迹垂直居中（cy=0.5h）。
        val r = min(size.width / 2f, size.height / 1.707f) * 0.97f
        val stroke = r * 0.133f
        dialTrack(cx, cy, r, stroke, palette.track)
        // 没有真实串数时不画保护带，避免把中性展示量程误认为设备安全阈值。
        spec.amberTo?.let { amber ->
            val amberSweep = ClusterMath.sweepAngle(range.start, range.endInclusive, amber) - ClusterMath.START_ANGLE
            dialArc(cx, cy, r, stroke, palette.amber.copy(alpha = 0.5f), ClusterMath.START_ANGLE, amberSweep, glow = false, cap = StrokeCap.Butt)
        }
        spec.redFrom?.let { red ->
            val redStart = ClusterMath.sweepAngle(range.start, range.endInclusive, red)
            dialArc(cx, cy, r, stroke, palette.red.copy(alpha = 0.5f), redStart, ClusterMath.END_ANGLE - redStart, glow = false, cap = StrokeCap.Butt)
        }
        // 值弧（teal 发光 + 绿填充）
        if (hasData) {
            val sweep = ClusterMath.sweepAngle(range.start, range.endInclusive, fillV) - ClusterMath.START_ANGLE
            if (sweep > 0.5f) dialArc(cx, cy, r, stroke, palette.teal.copy(alpha = 0.28f), ClusterMath.START_ANGLE, sweep, glowWidth = stroke * 1.9f)
            if (sweep > 0.5f) dialArc(cx, cy, r, stroke, palette.green, ClusterMath.START_ANGLE, sweep)
        }
        dialTicks(cx, cy, ClusterMath.ticksV(range), range, r, zeroBold = false, palette = palette)
        // 盘心数字
        drawCenterText(
            textMeasurer, if (hasData) "%.${voltsDecimals}f".fmt(fillV) else "--", "总电压 V",
            cx, cy, r, u, palette.fg, palette.fg2,
        )
    }
}

/** 右盘 · 功率：中零双向（W 域），放电侧按阶梯三色带、充电侧绿带，单位 W/kW 切换 */
@Composable
private fun ClusterGaugeP(status: BmsStatus, useKw: Boolean, modifier: Modifier = Modifier, u: Dp, palette: ClusterPalette) {
    val textMeasurer = rememberTextMeasurer()
    val hasData = status.hasData
    val stages = AppStore.powerStagesW
    val range = ClusterMath.powerRangeW(stages)
    val chargeFrom = ClusterMath.chargeBandFromW(stages)
    val zones = ClusterMath.dischargeZonesW(stages)
    val fillW = if (hasData) status.powerForGauge().toFloat() else 0f
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        // 同左盘：半径贴满 270° 弧足迹（宽 2r × 高 1.707r）双向取 min，外发光留 6%
        val r = min(size.width / 2f, size.height / 1.707f) * 0.97f
        val stroke = r * 0.133f
        dialTrack(cx, cy, r, stroke, palette.track)
        // 充电绿带（0 → -副档位）与放电三色带，弱化铺底
        val zeroA = ClusterMath.sweepAngle(range.start, range.endInclusive, 0f)
        val chgA = ClusterMath.sweepAngle(range.start, range.endInclusive, chargeFrom)
        dialArc(cx, cy, r, stroke, palette.teal.copy(alpha = 0.3f), chgA, zeroA - chgA, glow = false, cap = StrokeCap.Butt)
        val bandColors = listOf(palette.green, palette.blue, palette.red)
        zones.forEachIndexed { i, z ->
            val a0 = ClusterMath.sweepAngle(range.start, range.endInclusive, z.fromW)
            val a1 = ClusterMath.sweepAngle(range.start, range.endInclusive, z.toW)
            dialArc(cx, cy, r, stroke, bandColors[i.coerceAtMost(2)].copy(alpha = 0.24f), a0, a1 - a0, glow = false, cap = StrokeCap.Butt)
        }
        // 值弧：0 位起向左（充电 teal）或向右（按所在档位色）
        if (hasData) {
            val a = ClusterMath.sweepAngle(range.start, range.endInclusive, fillW.coerceIn(range.start, range.endInclusive))
            val start = min(zeroA, a)
            val sweep = kotlin.math.abs(a - zeroA)
            if (sweep > 0.5f) {
                val color = when {
                    fillW < -2f -> palette.teal
                    fillW > 2f -> bandColors[ClusterMath.zoneIndexW(stages, fillW).coerceAtMost(2)]
                    else -> palette.fg2
                }
                dialArc(cx, cy, r, stroke, color.copy(alpha = 0.28f), start, sweep, glowWidth = stroke * 1.9f)
                dialArc(cx, cy, r, stroke, color, start, sweep)
            }
        }
        dialTicks(cx, cy, ClusterMath.ticksP(range, useKw), range, r, zeroBold = true, palette = palette)
        // 符号口径：数据层统一「充电正、放电负」，fmtPower 自带 "+" 前缀表示充电，
        // 与下面电流的 "+"（current > 0.05 = 充电）同向；fillW 是表盘取反后的值，
        // 所以它的正负与文本标签相反（fillW < 0 = 充电），这里只用于判断标签，不参与显示数值。
        drawCenterText(
            textMeasurer,
            if (hasData) ClusterMath.fmtPower(status.power.toFloat(), useKw) else "--",
            if (!hasData) "" else (if (fillW < -2f) "充电 " else if (fillW > 2f) "放电 " else "") +
                (if (useKw) "%.2fkW".fmt(kotlin.math.abs(fillW) / 1000) else "${kotlin.math.abs(fillW).toInt()}W") +
                " · " + (if (status.current > 0.05f) "+" else "") + "%.1fA".fmt(status.current),
            cx, cy, r, u, palette.fg, palette.fg2,
        )
    }
}

/* ---- 绘制基元（角度口径 = ClusterMath/原型：0°=3点钟、顺时针） ---- */

private fun DrawScope.dialTrack(cx: Float, cy: Float, r: Float, stroke: Float, color: Color) {
    drawArc(
        color = color, startAngle = ClusterMath.START_ANGLE, sweepAngle = ClusterMath.SWEEP,
        useCenter = false, topLeft = Offset(cx - r, cy - r), size = Size(r * 2f, r * 2f),
        style = Stroke(stroke, cap = StrokeCap.Round),
    )
}

private fun DrawScope.dialArc(
    cx: Float, cy: Float, r: Float, stroke: Float, color: Color, startDeg: Float, sweepDeg: Float,
    glow: Boolean = true, glowWidth: Float = stroke * 1.9f, cap: StrokeCap = StrokeCap.Round,
) {
    if (sweepDeg <= 0f) return
    val box = Offset(cx - r, cy - r)
    val boxSize = Size(r * 2f, r * 2f)
    if (glow) drawArc(
        color = color.copy(alpha = color.alpha * 0.35f), startAngle = startDeg, sweepAngle = sweepDeg,
        useCenter = false, topLeft = box, size = boxSize, style = Stroke(glowWidth, cap = cap),
    )
    drawArc(
        color = color, startAngle = startDeg, sweepAngle = sweepDeg,
        useCenter = false, topLeft = box, size = boxSize, style = Stroke(stroke, cap = cap),
    )
}

private fun DrawScope.dialTicks(
    cx: Float, cy: Float, ticks: List<ClusterMath.Tick>,
    range: ClosedFloatingPointRange<Float>, r: Float, zeroBold: Boolean, palette: ClusterPalette,
) {
    val majorLen = r * 0.124f
    val minorLen = r * 0.057f
    ticks.forEach { tick ->
        val a = ClusterMath.sweepAngle(range.start, range.endInclusive, tick.value)
        val len = if (tick.major) majorLen else minorLen
        val zero = zeroBold && kotlin.math.abs(tick.value) < 1e-3f
        drawLine(
            color = when {
                zero -> palette.fg
                tick.major -> palette.fg3
                else -> palette.track
            },
            start = pointOn(cx, cy, r, a), end = pointOn(cx, cy, r - len, a),
            strokeWidth = when {
                zero -> r * 0.033f
                tick.major -> r * 0.019f
                else -> r * 0.011f
            },
        )
    }
}

/** 盘心大数字 + 小字：画在指针根部下方（cy + r*0.30 起），与原型文字位一致 */
private fun DrawScope.drawCenterText(
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    value: String, sub: String, cx: Float, cy: Float, r: Float, u: Dp, valueColor: Color, subColor: Color,
) {
    val valStyle = TextStyle(
        fontSize = (u.value * 3.2f).sp, fontWeight = FontWeight.SemiBold,
        fontFamily = FontFamily.Monospace, color = valueColor,
    )
    val subStyle = TextStyle(fontSize = (u.value * 1.15f).sp, color = subColor)
    val vm = textMeasurer.measure(value, valStyle)
    drawText(vm, topLeft = Offset(cx - vm.size.width / 2f, cy + r * 0.30f))
    if (sub.isNotEmpty()) {
        val sm = textMeasurer.measure(sub, subStyle)
        drawText(sm, topLeft = Offset(cx - sm.size.width / 2f, cy + r * 0.30f + vm.size.height + u.toPx() * 0.15f))
    }
}

private fun pointOn(cx: Float, cy: Float, r: Float, angleDeg: Float): Offset {
    val rad = angleDeg * PI / 180.0
    return Offset(cx + (r * cos(rad)).toFloat(), cy + (r * sin(rad)).toFloat())
}

private fun fmt1(v: Double): String = "%.1f".fmt(v)

/* ================= 底条 ================= */

@Composable
private fun ClusterBottomBar(status: BmsStatus, u: Dp, sideSafe: Dp, bottomSafe: Dp, palette: ClusterPalette) {
    val on = status.hasData
    val maxCell = status.cells.firstOrNull { it.isMax }
    val minCell = status.cells.firstOrNull { it.isMin }
    // 没有 MOS 温度通道（如陆行 mosTempNum=0）或该路未接时不能显示 0.0°
    val mosTemp = status.temps.firstOrNull { it.first == "MOS" && it.second != TEMP_NOT_CONNECTED }?.second
    // 背景延伸出安全区铺满全宽；文字与主区同宽（对称安全区内不显示内容）
    Row(
        Modifier.fillMaxWidth()
            .background(palette.line.copy(alpha = 0.6f))
            .padding(
                start = sideSafe + u * 0.5f, end = sideSafe + u * 0.5f,
                top = u * 0.9f, bottom = u * 0.9f + bottomSafe,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 2.0f),
    ) {
        if (status.cells.any { !it.missing }) {
            ClusterBot("单体 ${status.maxCell}@${maxCell?.index ?: "-"} / ${status.minCell}@${minCell?.index ?: "-"}", u, palette)
            ClusterBot("压差 ${status.deltaCell}V", u, palette)
            ClusterBot("平均 ${status.avgCell}V", u, palette)
        }
        if (on && mosTemp != null) ClusterBot("MOS ${"%.1f°".fmt(mosTemp)}", u, palette)
        if (status.hasReading("remaining") && status.hasReading("capacity"))
            ClusterBot("剩余 ${"%.1f".fmt(status.remainCapAh)}/${"%.0f".fmt(status.totalCapAh)}Ah", u, palette)
        if (status.hasReading("current")) ClusterBot("电流 ${(if (status.current > 0.05) "+" else "") + "%.1fA".fmt(status.current)}", u, palette)
        if (on && status.alarmList.isNotEmpty()) {
            CouiText("⚠ ${status.alarmList.first()}", fontSize = (u.value * 1.35).sp, color = palette.amber, maxLines = 1)
        }
    }
}

@Composable
private fun ClusterBot(text: String, u: Dp, palette: ClusterPalette) {
    CouiText(text, fontSize = (u.value * 1.35).sp, color = palette.fg2, maxLines = 1)
}
