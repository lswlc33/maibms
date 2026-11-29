pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        google()
    }
}
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}
rootProject.name = "ant_bms_open"
include(":composeApp")
include(":webApp")
// Independent shared-UI browser prototype; existing Android/iOS/DOM builds stay opt-in free.
if (providers.gradleProperty("enableWasmPreview").orNull == "true") {
    include(":wasmApp")
}
