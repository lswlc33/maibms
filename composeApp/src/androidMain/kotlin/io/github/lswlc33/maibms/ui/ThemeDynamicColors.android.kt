package io.github.lswlc33.maibms.ui

import android.os.Build

internal actual fun platformSupportsDynamicColors(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
