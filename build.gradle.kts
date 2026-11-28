plugins {
    id("org.jetbrains.kotlin.multiplatform") version "2.4.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.20" apply false
    id("org.jetbrains.compose") version "1.11.1" apply false
    id("com.android.application") version "9.3.1" apply false
}
// Compose Material3 1.9 brings datetime 0.7 transitively; retain the app's stable 0.6 API.
subprojects {
    configurations.configureEach {
        resolutionStrategy.force("org.jetbrains.kotlinx:kotlinx-datetime:0.6.1")
    }
}
