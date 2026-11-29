@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.lswlc33.maibms.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlin.js.JsAny

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val currentOnBack = rememberUpdatedState(onBack)
    val registration = remember { createBrowserBackHandler { currentOnBack.value() } }
    DisposableEffect(registration) {
        connectBrowserBackHandler(registration)
        onDispose { disposeBrowserBackHandler(registration) }
    }
    // Rearm only after Compose has applied the result of an internal back callback.
    // Normal back callbacks never push/forward history to cancel browser navigation.
    SideEffect { updateBrowserBackHandler(registration, enabled) }
}

@JsFun(
    """(onBack) => {
        const win = globalThis.window;
        if (!win || !win.history) return { connect() {}, update() {}, dispose() {} };
        const history = win.history;
        const key = '__maibmsWasmBack';
        const owner = 'maibms-' + Date.now() + '-' + Math.random().toString(36).slice(2);
        let enabled = false;
        let connected = false;
        let disposed = false;
        let armed = false;
        let pending = false;
        let retired = false;
        let pageHidden = false;
        let original = null;
        let href = '';
        let finishRelease = null;
        const marker = state => state && typeof state === 'object' ? state[key] : null;
        const isOwn = (state, phase) => {
            const value = marker(state);
            return value && value.owner === owner && value.phase === phase;
        };
        const at = phase => win.location.href === href && isOwn(history.state, phase);
        const stateFor = phase => {
            const state = original && typeof original === 'object' && !Array.isArray(original)
                ? { ...original } : {};
            state[key] = { owner, phase, original };
            return state;
        };
        const restoreBase = () => {
            if (at('base')) history.replaceState(original, '', href);
        };
        const pushGuard = () => {
            if (!at('base') || disposed || retired) return;
            try {
                history.pushState(stateFor('guard'), '', href);
                armed = true;
                pending = false;
            } catch (_) {
                pending = false;
                retired = true;
                restoreBase();
            }
        };
        const arm = () => {
            if (disposed || retired || pageHidden || finishRelease) return;
            try {
                href = win.location.href;
                original = history.state;
                const stale = marker(original);
                if (stale && typeof stale.owner === 'string' && stale.owner.startsWith('maibms-')) {
                    original = stale.original;
                }
                history.replaceState(stateFor('base'), '', href);
                pushGuard();
            } catch (_) {
                retired = true;
            }
        };
        const release = () => {
            armed = false;
            pending = false;
            if (pageHidden || finishRelease) return;
            if (!at('guard')) {
                restoreBase();
                return;
            }
            // Only traverse the guard we created, whose predecessor is our own base.
            // A temporary one-shot cleanup restores the pre-existing state, then detaches.
            let timer;
            const finish = () => {
                win.removeEventListener('popstate', afterBack);
                win.removeEventListener('pagehide', finish);
                win.clearTimeout(timer);
                finishRelease = null;
            };
            const afterBack = () => {
                const returnedToBase = at('base');
                restoreBase();
                finish();
                // Re-enable only after our own asynchronous guard removal has completed.
                if (returnedToBase && connected && enabled) arm();
            };
            finishRelease = finish;
            win.addEventListener('popstate', afterBack, { once: true });
            win.addEventListener('pagehide', finish, { once: true });
            timer = win.setTimeout(finish, 1000);
            try { history.back(); } catch (_) {
                if (at('guard')) history.replaceState(original, '', href);
                finish();
            }
        };
        const pop = event => {
            if (!enabled || disposed || pageHidden || finishRelease) return;
            if (armed && win.location.href === href && isOwn(event.state, 'base')) {
                armed = false;
                pending = true;
                try { onBack(); } catch (error) {
                    pending = false;
                    retired = true;
                    restoreBase();
                    console.error('[maibms/back]', error);
                }
            } else {
                // A multi-entry jump, forward, hash change or foreign router entry belongs
                // to the browser. Never redirect it or manufacture another guard here.
                armed = false;
                pending = false;
                retired = true;
            }
        };
        const keydown = event => {
            if (!enabled || disposed || pageHidden || event.defaultPrevented || event.repeat ||
                event.isComposing || event.key !== 'Escape' || event.altKey ||
                event.ctrlKey || event.metaKey || event.shiftKey) return;
            const target = event.target;
            if (target && (target.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(target.tagName))) return;
            event.preventDefault();
            onBack();
        };
        const pagehide = () => {
            // Includes external navigation and bfcache: never keep an armed navigation trap.
            pageHidden = true;
            armed = false;
            pending = false;
            retired = true;
        };
        const pageshow = event => {
            pageHidden = false;
            // First paint keeps its guard; bfcache must not silently recreate one.
            if (event.persisted) retired = true;
        };
        return {
            connect() {
                if (connected || disposed) return;
                connected = true;
                win.addEventListener('popstate', pop);
                win.addEventListener('keydown', keydown);
                win.addEventListener('pagehide', pagehide);
                win.addEventListener('pageshow', pageshow);
            },
            update(nextEnabled) {
                if (disposed || !connected) return;
                const wasEnabled = enabled;
                enabled = nextEnabled;
                if (!enabled) {
                    retired = false;
                    release();
                } else if (!retired && !finishRelease) {
                    if (!wasEnabled) arm();
                    else if (pending && at('base')) pushGuard();
                }
            },
            dispose() {
                if (disposed) return;
                enabled = false;
                release();
                disposed = true;
                win.removeEventListener('popstate', pop);
                win.removeEventListener('keydown', keydown);
                win.removeEventListener('pagehide', pagehide);
                win.removeEventListener('pageshow', pageshow);
                connected = false;
            }
        };
    }""",
)
private external fun createBrowserBackHandler(onBack: () -> Unit): JsAny

@JsFun("(registration) => registration.connect()")
private external fun connectBrowserBackHandler(registration: JsAny)

@JsFun("(registration, enabled) => registration.update(enabled)")
private external fun updateBrowserBackHandler(registration: JsAny, enabled: Boolean)

@JsFun("(registration) => registration.dispose()")
private external fun disposeBrowserBackHandler(registration: JsAny)
