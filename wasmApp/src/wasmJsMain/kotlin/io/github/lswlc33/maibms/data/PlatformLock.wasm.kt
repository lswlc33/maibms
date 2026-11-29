package io.github.lswlc33.maibms.data

/**
 * This browser module runs on one JavaScript event loop. The shared withLock blocks
 * are synchronous and cannot suspend, so no other task can interleave them.
 * Reentrant calls are safe. This is not a cross-Worker synchronization primitive.
 */
internal actual class PlatformLock actual constructor() {
    actual fun lock() {}
    actual fun unlock() {}
}
