@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.lswlc33.maibms.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
actual fun rememberClipboardWriter(): (String) -> Boolean = remember {
    { text -> writeBrowserClipboard(text, ::showSystemToast) }
}

// The shared Boolean means completed synchronously. A pending Clipboard API promise
// must not return true; its eventual result is reported through the browser host.
@JsFun(
    """(text, report) => {
        const doc = globalThis.document;
        let copied = false;
        if (doc && doc.body && typeof doc.execCommand === 'function') {
            const active = doc.activeElement;
            const selection = typeof doc.getSelection === 'function' ? doc.getSelection() : null;
            const ranges = [];
            if (selection) {
                for (let i = 0; i < selection.rangeCount; i++) ranges.push(selection.getRangeAt(i).cloneRange());
            }
            let field = null;
            try {
                field = doc.createElement('textarea');
                field.value = text;
                field.readOnly = true;
                field.style.cssText = 'position:fixed;left:0;top:0;width:1px;height:1px;opacity:0;pointer-events:none';
                doc.body.appendChild(field);
                field.focus({ preventScroll: true });
                field.select();
                field.setSelectionRange(0, text.length);
                copied = doc.execCommand('copy') === true;
            } catch (_) {
                copied = false;
            } finally {
                if (field) field.remove();
                try {
                    if (active && typeof active.focus === 'function') active.focus({ preventScroll: true });
                    if (selection) {
                        selection.removeAllRanges();
                        for (const range of ranges) selection.addRange(range);
                    }
                } catch (_) { /* A previously focused element may have been removed. */ }
            }
        }
        if (copied) {
            report('已复制日志');
            return true;
        }
        try {
            const clipboard = globalThis.navigator && globalThis.navigator.clipboard;
            if (clipboard && typeof clipboard.writeText === 'function') {
                report('正在请求剪贴板权限…');
                Promise.resolve(clipboard.writeText(text)).then(
                    () => report('已复制日志'),
                    () => report('复制失败，请检查浏览器剪贴板权限或改用导出日志')
                );
                return false;
            }
        } catch (_) { /* Report the same actionable failure below. */ }
        report('复制失败，浏览器未允许剪贴板访问，请改用导出日志');
        return false;
    }""",
)
private external fun writeBrowserClipboard(text: String, report: (String) -> Unit): Boolean
