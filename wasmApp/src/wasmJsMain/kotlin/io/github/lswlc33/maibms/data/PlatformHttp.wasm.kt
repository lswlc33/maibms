package io.github.lswlc33.maibms.data

import kotlin.js.JsAny
import kotlin.js.JsString
import kotlin.js.Promise
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.await

/**
 * fetch is event-driven. Failures (including CORS), non-2xx and blank bodies return
 * null as required by the common mirror fallback. Parent cancellation still propagates.
 * Browsers own User-Agent; setting it here would be ignored or rejected.
 */
@Suppress("UNUSED_PARAMETER")
internal actual suspend fun httpGetText(
    url: String,
    timeoutMs: Int,
    userAgent: String,
    accept: String,
): String? {
    var request: BrowserFetchRequest? = null
    return try {
        request = startBrowserFetch(url, timeoutMs.coerceAtLeast(1), accept)
        request.promise.await<JsString?>()?.toString()?.takeIf { it.isNotBlank() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    } finally {
        // Promise.await cancellation does not abort fetch by itself.
        request?.abort()
    }
}

internal actual val ioDispatcher: CoroutineDispatcher = Dispatchers.Default

private external interface BrowserFetchRequest : JsAny {
    val promise: Promise<JsString?>
    fun abort()
}

/**
 * The timer covers headers AND body. Abort resolves the outer Promise itself, so
 * a stalled fetch/body cannot keep the caller suspended after timeout. All paths
 * settle at most once and clear their timer; later fetch rejection is consumed.
 */
@JsFun(
    """(url, timeoutMs, accept) => {
        let resolveResult;
        let timer = null;
        let settled = false;
        const promise = new Promise(resolve => { resolveResult = resolve; });
        const controller = typeof AbortController === 'function' ? new AbortController() : null;
        const finish = value => {
            if (settled) return;
            settled = true;
            if (timer !== null) clearTimeout(timer);
            resolveResult(typeof value === 'string' ? value : null);
        };
        const abort = () => {
            finish(null);
            if (controller !== null && !controller.signal.aborted) controller.abort();
        };
        if (typeof fetch !== 'function' || controller === null) {
            finish(null);
            return { promise, abort };
        }
        timer = setTimeout(abort, timeoutMs);
        Promise.resolve().then(() => fetch(url, {
            method: 'GET',
            headers: { 'Accept': accept },
            cache: 'no-store',
            credentials: 'omit',
            redirect: 'follow',
            signal: controller.signal
        })).then(response => response.ok ? response.text() : null)
            .then(finish)
            .catch(() => finish(null));
        return { promise, abort };
    }"""
)
private external fun startBrowserFetch(url: String, timeoutMs: Int, accept: String): BrowserFetchRequest
