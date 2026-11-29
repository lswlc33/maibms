@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.lswlc33.maibms.ui


actual fun showSystemToast(text: String) = publishBrowserStatus(text)

@JsFun(
    """(text) => {
        try {
            if (typeof globalThis.maibmsWasmStatus === 'function') {
                globalThis.maibmsWasmStatus(text);
            } else {
                console.info('[maibms/status]', text);
            }
        } catch (error) {
            console.warn('[maibms/status]', text, error);
        }
    }""",
)
private external fun publishBrowserStatus(text: String)
