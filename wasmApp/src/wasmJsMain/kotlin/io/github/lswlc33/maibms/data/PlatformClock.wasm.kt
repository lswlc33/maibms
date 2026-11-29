package io.github.lswlc33.maibms.data

/** Browser monotonic time; never use the adjustable wall clock for elapsed durations. */
actual fun uptimeMs(): Long = browserMonotonicNow().toLong()

/** A browser does not expose the operating system process creation time. */
actual fun processStartUptimeMs(): Long? = null

@JsFun("() => performance.now()")
private external fun browserMonotonicNow(): Double
