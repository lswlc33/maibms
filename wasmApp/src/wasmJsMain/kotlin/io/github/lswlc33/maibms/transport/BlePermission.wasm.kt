package io.github.lswlc33.maibms.transport

/** Offline preview: a host device-picker probe never authorizes automatic connections. */
actual fun canAutoConnect(): Boolean = false
