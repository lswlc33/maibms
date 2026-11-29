@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package io.github.lswlc33.maibms.wasm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.window.ComposeViewport
import ant_bms_open.composeapp.generated.resources.Res
import ant_bms_open.composeapp.generated.resources.noto_sans_sc
import io.github.lswlc33.maibms.data.AppStore
import io.github.lswlc33.maibms.data.Bms
import io.github.lswlc33.maibms.data.BrowserKeyValueStore
import io.github.lswlc33.maibms.data.LogFileStore
import io.github.lswlc33.maibms.data.UiPreview
import io.github.lswlc33.maibms.ui.App
import io.github.lswlc33.maibms.ui.setUiScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.preloadFont

@JsFun("() => new URLSearchParams(globalThis.location.search).get('preset') || 'ant'")
private external fun requestedPreset(): String

@JsFun("(route) => { globalThis.maibmsWasmRoute?.(route); }")
private external fun routePresented(route: String)

@JsFun("(key, label) => { const option = Array.from(document.querySelectorAll('#preset option')).find(item => item.value === key); if (option) option.textContent = label; }")
private external fun synchronizePresetLabel(key: String, label: String)

@JsFun("(message) => { globalThis.maibmsWasmStatus?.(message); document.documentElement.dataset.wasmState = 'error'; }")
private external fun startupFailed(message: String)

/** Register a CJK fallback in this viewport's resolver before any shared/COUI text is measured. */
@OptIn(ExperimentalResourceApi::class)
@Composable
private fun WithCjkFallback(content: @Composable () -> Unit) {
    val font by preloadFont(Res.font.noto_sans_sc)
    val resolver = LocalFontFamilyResolver.current
    var fontsReady by remember(font, resolver) { mutableStateOf(false) }
    LaunchedEffect(font, resolver) {
        val loadedFont = font ?: return@LaunchedEffect
        try {
            // Registration makes CJK available to Skia's fallback provider; retain COUI's text styles/families.
            resolver.preload(FontFamily(loadedFont))
            fontsReady = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            startupFailed(e.message ?: e.toString())
            throw e
        }
    }
    if (fontsReady) content()
}

/** Independent offline validation entry: no BLE/GATT transport is injected here. */
fun main() {
    AppStore.store = BrowserKeyValueStore()
    LogFileStore.setDir(null)
    setUiScale(AppStore.uiScale)
    UiPreview.presets.forEach { synchronizePresetLabel(it.key, it.label) }
    Bms.scope.launch {
        try {
            Bms.repository.start()
            val preset = UiPreview.presets.firstOrNull { it.key == requestedPreset() } ?: UiPreview.presets.first()
            Bms.repository.enterPreview(preset.snapshot())
            ComposeViewport("compose-root") {
                WithCjkFallback {
                    App(onRoutePresented = { routePresented(it.toString()) })
                }
            }
        } catch (e: Exception) {
            startupFailed(e.message ?: e.toString())
            throw e
        }
    }
}
