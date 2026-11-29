package io.github.lswlc33.maibms.ui

// ScreenOrientation.lock is asynchronous and often requires fullscreen plus a user
// gesture. The synchronous shared contract cannot promise a browser orientation lock.
actual val supportsOrientationLock: Boolean = false

actual fun lockLandscape(lock: Boolean) = Unit
