package io.github.lswlc33.maibms.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme

/** Short confirmations and inputs: native dialog body can shrink without hiding its actions. */
@Composable
internal fun AppModalDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    actions: @Composable () -> Unit = {},
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val blur = panelBlur(MaterialBlurDefaults::dialog)
    OverlayDialog(
        show = true,
        modifier = modifier.testTag("app-modal-dialog"),
        title = title,
        summary = summary,
        largeScreen = true,
        backgroundModifier = blur?.backgroundModifier ?: Modifier,
        backgroundColor = blur?.backgroundColor ?: COUITheme.colorScheme.cardBackground,
        materialStroke = blur != null,
        onDismissRequest = onDismiss,
        // COUI reserves space for the button bar, but the custom slot owns scrolling and insets.
        customContent = if (content == null) null else ({
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = DialogDefaults.insideMargin.width)
                    .padding(top = if (title == null && summary == null) DialogDefaults.insideMargin.height else 0.dp),
                content = content,
            )
        }),
        content = actions,
    )
}
