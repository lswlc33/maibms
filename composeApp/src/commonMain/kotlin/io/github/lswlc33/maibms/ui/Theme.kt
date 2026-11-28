package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.COUIThemeColor
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController
import io.github.suqi8.coui.kmp.theme.ThemeColorSpec
import io.github.suqi8.coui.kmp.theme.ThemePaletteStyle

internal expect fun platformSupportsDynamicColors(): Boolean

object BmsColors {
    // 参考截图（MIUI 省电与电池）取色：主色绿 + 图表蓝 + 中性灰
    val Primary = Color(0xFF4CAF50)
    val OnPrimary = Color(0xFFFFFFFF)
    val PrimaryContainer = Color(0xFFD5EFD8)
    val OnPrimaryContainer = Color(0xFF0C3D14)
    /** 电池卡填充：其上有白色小字，比主色压深一档保证可读 */
    val GreenFill = Color(0xFF3E9E4A)
    val OkGreen = Color(0xFF3E9E4A)
    val OkBg = Color(0xFFD5EFD8)
    val WarnAmber = Color(0xFFB26A00)
    val WarnBg = Color(0xFFFFE7C2)
    val BadRed = Color(0xFFD23B36)
    val BadBg = Color(0xFFFFDCD9)
    // 保护/告警条目圆点：对齐官方小程序的圆点素材（unpack 逐像素解码）——
    // 保护=绿 #58CA76（rounddot_ProtectMack.png）、告警=橙 #FCB74B（rounddot_WarningMack.png）；
    // 深色卡面上各自提亮一档保证 ≥3:1（2026-11-04 复核 E.14）
    val ProtectDot = Color(0xFF58CA76)
    val ProtectDotDark = Color(0xFF6FE08C)
    val WarnDot = Color(0xFFFCB74B)
    val WarnDotDark = Color(0xFFFFC86E)
    val OffGray = Color(0xFF8A8A8E)
    val OffBg = Color(0xFFE9E9EB)
    // 单体最高/最低的描边与趋势曲线：浅色卡底上要 ≥3.0
    val CellMax = Color(0xFFB8761A)
    val CellMin = Color(0xFF2F6FE0)
    // 图表蓝（参考截图折线）
    val ChartBlue = Color(0xFF3B82F6)
    // 图标网格彩色圆
    val IcBlue = Color(0xFF3B82F6)
    val IcTeal = Color(0xFF12A594)
    val IcPurple = Color(0xFF8B6BD8)
    val IcAmber = Color(0xFFD08A28)   // 指标圆点用，底色非文字
    val IcGreen = Color(0xFF3E9E4A)
    val IcRed = Color(0xFFD23B36)
}

@Composable
fun BmsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    colorMode: String = "default",
    keyColor: Color = BmsColors.Primary,
    content: @Composable () -> Unit,
) {
    // 壁纸取色只有 Android 12+ 有；桌面端与 iOS 上 COUI 走的是固定种子的兜底色板，
    // 选了「系统取色」颜色会纹丝不动，所以这里直接回落到默认主题，界面也不提供该选项
    val supportsMonet = platformSupportsDynamicColors()
    val couiController = remember(darkTheme, colorMode, keyColor, supportsMonet) {
        when {
            // 系统取色（Monet）：颜色全部来自壁纸，不能再叠固定主题色，否则等于把莫奈洗回绿色。
            // 深浅用 MonetLight/MonetDark 而不是 MonetSystem——darkTheme 是调用方已经解析好的结果
            // （外观设置里可能强制浅色），MonetSystem 会重新跟随系统把它推翻。
            colorMode == "monet" && supportsMonet -> ThemeController(
                colorSchemeMode = if (darkTheme) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight,
            )
            // keyColor 仅在 Monet 模式参与色板生成；提供种子后不会读取系统壁纸。
            colorMode == "custom" -> ThemeController(
                colorSchemeMode = if (darkTheme) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight,
                keyColor = keyColor,
                colorSpec = ThemeColorSpec.Spec2025,
                paletteStyle = ThemePaletteStyle.TonalSpot,
            )
            else -> ThemeController(
                colorSchemeMode = if (darkTheme) ColorSchemeMode.Dark else ColorSchemeMode.Light,
                themeColor = COUIThemeColor.fromColor(BmsColors.Primary),
            )
        }
    }

    // 界面大小（整体缩放）挂在主题上：所有入口（App、离屏截图工具……）都渲染在主题之下，
    // 改这一处就处处生效，不需要在每个入口各包一层。嵌套调用结果相同，见 ApplyUiScale
    ApplyUiScale {
        // 全站已迁到 COUI：颜色走 COUITheme.colorScheme、文本走 COUI Text、卡片/对话框/表单都是 COUI 组件，
        // 所以这里不再嵌套 Material3 主题——两套主题并存时，明暗色、行高、圆角各说各话，页面会先按 M3
        // 默认色渲染再被 COUI 覆盖，深色下更容易出现“灰底灰字”。
        COUITheme(controller = couiController) {
            content()
        }
    }
}

/** 独立图形容器与 COUI 卡片保持一致的 24dp 圆角。 */
val CardShape: Shape get() = RoundedCornerShape(24.dp)
