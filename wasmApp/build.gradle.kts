import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinToolingSetupTask

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

// Noto Sans SC is redistributed unchanged under SIL OFL 1.1; keep its notice with every bundle.
// Pin the google/fonts revision as well as both SHA-256 digests, without checking the 17 MB font into Git.
abstract class PrepareWasmCjkResources : DefaultTask() {
    @get:Input abstract val fontUrl: Property<String>
    @get:Input abstract val fontSha256: Property<String>
    @get:Input abstract val licenseUrl: Property<String>
    @get:Input abstract val licenseSha256: Property<String>
    @get:Input abstract val offlineMode: Property<Boolean>
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun prepareResources() {
        val output = outputDirectory.get().asFile
        downloadVerified(fontUrl.get(), fontSha256.get(), output.resolve("font/noto_sans_sc.ttf"))
        downloadVerified(licenseUrl.get(), licenseSha256.get(), output.resolve("files/licenses/NotoSansSC-OFL.txt"))
    }

    private fun downloadVerified(url: String, expectedSha256: String, destination: File) {
        if (destination.isFile && sha256(destination) == expectedSha256) return
        if (offlineMode.get()) {
            throw GradleException(
                "Missing or invalid cached Noto Sans SC resource: " + destination +
                    ". Run :wasmApp:prepareWasmCjkResources once without --offline."
            )
        }
        check(destination.parentFile.isDirectory || destination.parentFile.mkdirs()) {
            "Cannot create font resource directory: " + destination.parentFile
        }
        val partial = File(destination.parentFile, destination.name + ".part")
        repeat(3) { attempt ->
            val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = 30_000
            connection.readTimeout = 120_000
            connection.setRequestProperty("User-Agent", "maibms-wasm-preview-build")
            try {
                val response = connection.responseCode
                if (response == 408 || response == 429 || response in 500..599) {
                    throw IOException("Transient HTTP " + response + " while downloading " + url)
                }
                if (response != HttpURLConnection.HTTP_OK) {
                    throw GradleException("Noto Sans SC resource download returned HTTP " + response + ": " + url)
                }
                connection.inputStream.use { input -> partial.outputStream().use { output -> input.copyTo(output) } }
                val actualSha256 = sha256(partial)
                if (actualSha256 != expectedSha256) {
                    throw GradleException("Noto Sans SC resource SHA-256 mismatch for " + url + ": " + actualSha256)
                }
                Files.move(partial.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
                return
            } catch (failure: IOException) {
                if (attempt == 2) throw GradleException("Could not download verified Noto Sans SC resource after 3 attempts: " + url, failure)
                logger.warn("Noto Sans SC download interrupted; retrying attempt " + (attempt + 2) + "/3: " + failure.message)
                Thread.sleep(1_000L * (attempt + 1))
            } finally {
                connection.disconnect()
                partial.delete()
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

val notoSansScSource = providers.gradleProperty("wasmCjkResourceBaseUrl")
    .orElse("https://raw.githubusercontent.com/google/fonts/a85815a42757630ce188fdad368c2dfc444d4773/ofl/notosanssc/")
    .get().trimEnd('/') + "/"
val prepareWasmCjkResources by tasks.registering(PrepareWasmCjkResources::class) {
    group = "build setup"
    description = "Download and verify the pinned OFL Noto Sans SC font for the Wasm preview."
    fontUrl.set(notoSansScSource + "NotoSansSC%5Bwght%5D.ttf")
    fontSha256.set("a3041811a78c361b1de50f953c805e0244951c21c5bd412f7232ef0d899af0da")
    licenseUrl.set(notoSansScSource + "OFL.txt")
    licenseSha256.set("1c05c68c34f9708415aada51f17e1b0092d2cea709bf4a94cd38114f9e73d7d9")
    offlineMode.set(gradle.startParameter.isOffline)
    outputDirectory.set(layout.buildDirectory.dir("generated/wasmCjk/composeResources"))
}

val wasmComposeResourcesDirectory = layout.buildDirectory.dir("generated/wasmComposeResources")
val assembleWasmComposeResources by tasks.registering(Sync::class) {
    group = "build setup"
    description = "Combine the shared Compose resources and verified CJK font without changing shared sources."
    from(layout.projectDirectory.dir("../composeApp/src/commonMain/composeResources"))
    from(prepareWasmCjkResources.flatMap { it.outputDirectory })
    into(wasmComposeResourcesDirectory)
    duplicatesStrategy = org.gradle.api.file.DuplicatesStrategy.FAIL
}

// Gradle --offline does not propagate to Yarn; keep this override local to the preview tooling.
val offlineWasmTooling = providers.gradleProperty("wasmToolingOffline").orNull == "true"
rootProject.tasks.withType<KotlinToolingSetupTask>().configureEach {
    if (name == "kotlinWasmToolingSetup") {
        args.addAll("--non-interactive", "--network-timeout", "30000")
        if (offlineWasmTooling) args.add("--offline")
    }
}

val appBuild = rootProject.file("composeApp/build.gradle.kts").readText()
val previewVersionName = Regex("""versionName\s*=\s*\"([^\"]+)\"""").find(appBuild)?.groupValues?.get(1) ?: "dev"
val previewVersionCode = Regex("""versionCode\s*=\s*(\d+)""").find(appBuild)?.groupValues?.get(1)?.toInt() ?: 0
val generateWasmVersion by tasks.registering {
    inputs.property("versionName", previewVersionName)
    inputs.property("versionCode", previewVersionCode)
    val output = layout.buildDirectory.dir("generated/wasmVersion")
    outputs.dir(output)
    doLast {
        val dir = output.get().asFile.resolve("io/github/lswlc33/maibms/data")
        dir.mkdirs()
        dir.resolve("WasmVersion.kt").writeText(
            "package io.github.lswlc33.maibms.data\n" +
                "internal const val WASM_VERSION_NAME: String = \"$previewVersionName-wasm-preview\"\n" +
                "internal const val WASM_VERSION_CODE: Int = $previewVersionCode\n"
        )
    }
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("maibms-wasm-preview")
        browser {
            commonWebpackConfig { outputFileName = "maibms-wasm-preview.js" }
        }
        binaries.executable()
    }
    sourceSets {
        commonMain {
            // Compile the same screens and read-only preview pipeline, with browser actuals below.
            kotlin.srcDir("../composeApp/src/commonMain/kotlin")
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.animation)
                implementation(compose.components.resources)
                implementation("io.github.suqi8.coui.kmp:coui-ui:2.1.0")
                implementation("io.github.suqi8.coui.kmp:coui-preference:2.1.0")
                implementation("io.github.suqi8.coui.kmp:coui-icons:2.1.0")
                implementation("io.github.suqi8.coui.kmp:coui-blur:2.1.0")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.1")
                implementation("com.squareup.okio:okio:3.9.0")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1")
            }
        }
        wasmJsMain {
            kotlin.srcDir(generateWasmVersion.map { it.outputs.files.first() })
            languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
        }
    }
}

compose.resources {
    packageOfResClass = "ant_bms_open.composeapp.generated.resources"
    customDirectory(
        sourceSetName = "commonMain",
        directoryProvider = assembleWasmComposeResources.map { wasmComposeResourcesDirectory.get() }
    )
}

// Compose carries the generator dependency through its custom Directory provider to accessors/resources.
// Keep the process-resources edge explicit for packaging the independent static preview as well.
tasks.matching { it.name == "wasmJsProcessResources" }.configureEach {
    dependsOn(assembleWasmComposeResources)
}

tasks.register<Sync>("wasmPreviewDist") {
    group = "distribution"
    description = "Assemble the development Wasm runtime, host, Compose resources and font license in one static root."
    dependsOn("wasmJsBrowserDevelopmentWebpack", "wasmJsProcessResources")
    into(layout.buildDirectory.dir("dist/preview"))
    from(layout.buildDirectory.dir("kotlin-webpack/wasmJs/developmentExecutable"))
    from(layout.buildDirectory.dir("processedResources/wasmJs/main"))
    from(prepareWasmCjkResources.flatMap { it.outputDirectory.file("files/licenses/NotoSansSC-OFL.txt") }) {
        into("licenses")
    }
}

tasks.register<org.gradle.api.tasks.bundling.Zip>("wasmPreviewArchive") {
    group = "distribution"
    description = "Package the standalone preview so it can be served without a Kotlin toolchain."
    dependsOn("wasmPreviewDist")
    from(layout.buildDirectory.dir("dist/preview"))
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    archiveFileName.set("maibms-compose-wasm-preview.zip")
}
