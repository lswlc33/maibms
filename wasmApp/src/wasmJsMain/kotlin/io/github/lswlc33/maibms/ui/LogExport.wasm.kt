@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.lswlc33.maibms.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
actual fun rememberLogExporter(): (String) -> String? = remember {
    { text ->
        val fileName = downloadBrowserLog(text)
        showSystemToast(
            if (fileName != null) "已请求下载：$fileName，请在浏览器下载列表确认"
            else "日志下载失败，请检查浏览器下载权限",
        )
        fileName
    }
}

// Browsers cannot reveal the destination or confirm a completed disk write.
// A non-null result is the suggested filename of a dispatched download request.
@JsFun(
    """(text) => {
        const doc = globalThis.document;
        const urls = globalThis.URL;
        if (!doc || !doc.body || typeof globalThis.Blob !== 'function' ||
            !urls || typeof urls.createObjectURL !== 'function' ||
            typeof urls.revokeObjectURL !== 'function') return null;
        let anchor = null;
        let objectUrl = null;
        let requested = false;
        try {
            anchor = doc.createElement('a');
            if (!('download' in anchor)) return null;
            const fileName = 'maibms-log-' + new Date().toISOString().replace(/[:.]/g, '-') + '.txt';
            objectUrl = urls.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }));
            anchor.href = objectUrl;
            anchor.download = fileName;
            anchor.style.display = 'none';
            doc.body.appendChild(anchor);
            anchor.click();
            requested = true;
            return fileName;
        } catch (_) {
            return null;
        } finally {
            if (anchor) anchor.remove();
            if (objectUrl) {
                const urlToRevoke = objectUrl;
                // Keep the Blob alive until the browser has consumed the click.
                if (requested) globalThis.setTimeout(() => urls.revokeObjectURL(urlToRevoke), 60000);
                else urls.revokeObjectURL(urlToRevoke);
            }
        }
    }""",
)
private external fun downloadBrowserLog(text: String): String?
