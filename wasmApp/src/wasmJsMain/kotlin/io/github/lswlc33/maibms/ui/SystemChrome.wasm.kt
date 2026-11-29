@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.lswlc33.maibms.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// A web page cannot hide browser or operating-system bars without a fullscreen
// user gesture. Preserve normal browser navigation instead of requesting fullscreen.
actual fun systemBarsImmersive(immersive: Boolean) = Unit

actual fun systemBarsAppearance(appearance: AppAppearance) {
    setBrowserColorScheme(
        when (appearance) {
            AppAppearance.System -> "light dark"
            AppAppearance.Light -> "light"
            AppAppearance.Dark -> "dark"
        },
    )
}

// CSS safe-area insets are not a physical corner-radius measurement.
actual fun screenCornerRadius(): Dp = 0.dp

@JsFun(
    """(scheme) => {
        const root = globalThis.document && globalThis.document.documentElement;
        if (root) root.style.colorScheme = scheme;
    }""",
)
private external fun setBrowserColorScheme(scheme: String)
