package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayBottomSheet
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.basic.Text

/** Native COUI panel: scroll/drag, system-bar clearance and IME remain owned by the panel. */
@Composable
internal fun AppBottomSheet(
    show: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: (() -> Unit)? = null,
    backgroundModifier: Modifier? = null,
    backgroundColor: Color? = null,
    materialStroke: Boolean? = null,
    handlePanel: Boolean = false,
    showInMaxHeight: Boolean = false,
    content: @Composable () -> Unit,
) {
    val blur = panelBlur(MaterialBlurDefaults::bottomSheet)
    OverlayBottomSheet(
        show = show,
        modifier = modifier.testTag("app-bottom-sheet"),
        title = title,
        showDragHandle = true,
        handlePanel = handlePanel,
        showInMaxHeight = showInMaxHeight,
        backgroundModifier = backgroundModifier ?: blur?.backgroundModifier ?: Modifier,
        backgroundColor = backgroundColor ?: blur?.backgroundColor ?: COUITheme.colorScheme.cardBackground,
        materialStroke = materialStroke ?: (blur != null),
        onDismissRequest = onDismissRequest,
    ) {
        Column(Modifier.fillMaxWidth().then(if (showInMaxHeight) Modifier.fillMaxHeight() else Modifier).navigationBarsPadding()) {
            summary?.let {
                Text(it, color = COUITheme.colorScheme.labelSecondary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp))
            }
            content()
        }
    }
}
