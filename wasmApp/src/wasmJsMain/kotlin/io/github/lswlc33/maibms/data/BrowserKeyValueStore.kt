package io.github.lswlc33.maibms.data

/**
 * Preview-only preferences, isolated from the existing browser application's keys.
 * When storage is blocked or full, writes still work for this store's lifetime.
 * Values (including deletion tombstones) stay in memory after a write so a failed
 * localStorage mutation cannot make an old value reappear during this session.
 */
class BrowserKeyValueStore : KeyValueStore {
    private val sessionValues = mutableMapOf<String, String?>()

    override fun get(key: String): String? =
        if (sessionValues.containsKey(key)) sessionValues[key]
        else previewStorageGet(PREFIX + key)

    override fun put(key: String, value: String?) {
        sessionValues[key] = value
        previewStoragePut(PREFIX + key, value)
    }

    private companion object {
        const val PREFIX = "maibms.wasm.preview."
    }
}

@JsFun("(key) => { try { return globalThis.localStorage.getItem(key); } catch (_) { return null; } }")
private external fun previewStorageGet(key: String): String?

@JsFun("(key, value) => { try { if (value === null) globalThis.localStorage.removeItem(key); else globalThis.localStorage.setItem(key, value); } catch (_) {} }")
private external fun previewStoragePut(key: String, value: String?)
