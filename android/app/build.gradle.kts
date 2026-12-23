import com.android.build.api.artifact.SingleArtifact
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.testing.Test
import org.gradle.process.ExecOperations
import java.nio.file.Files
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val nativeAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")
val nativeApi = 26
val nativeNdkVersion = "27.2.12479018"
val sdkBuildTools = "35.0.0"

android {
    namespace = "com.desir.music"
    compileSdk = 35
    buildToolsVersion = sdkBuildTools
    ndkVersion = nativeNdkVersion

    defaultConfig {
        applicationId = "com.desir.music"
        minSdk = nativeApi
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk.abiFilters.addAll(nativeAbis)
    }

    packaging {
        jniLibs.useLegacyPackaging = false
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencyLocking {
    lockAllConfigurations()
}

// The Android classpath uses the AAR. Desktop tests extract only the host
// jnidispatch binary from the desktop JAR, not a second copy of JNA classes.
val hostJna by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(variantOf(libs.jna) { artifactType("aar") })
    hostJna(variantOf(libs.jna) { artifactType("jar") })
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

abstract class NativeOutputTask @Inject constructor(
    private val execOps: ExecOperations,
    private val fileOps: FileSystemOperations,
) : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val script: RegularFileProperty

    @get:Input
    abstract val stageName: Property<String>

    @get:Input
    abstract val arguments: ListProperty<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val stage = Files.createTempDirectory(temporaryDir.toPath(), "stage-").toFile()
        try {
            execOps.exec {
                commandLine(
                    listOf("sh", script.get().asFile.absolutePath, stageName.get(), stage.absolutePath) +
                        arguments.get(),
                )
            }
            fileOps.sync {
                from(stage)
                into(outputDirectory.get().asFile)
            }
        } finally {
            fileOps.delete { delete(stage) }
        }
    }
}

val repoDir = rootDir.parentFile
val rustDir = repoDir.resolve("rust")
val nativeScript = repoDir.resolve("scripts/native.sh")
val environmentScript = repoDir.resolve("scripts/environment.sh")
val rustSources = fileTree(rustDir) {
    include("Cargo.toml", "Cargo.lock", ".cargo/config.toml", "crates/**")
}
val rustVersion = providers.exec {
    workingDir(rustDir)
    commandLine("rustc", "-vV")
}.standardOutput.asText

fun NativeOutputTask.configureNativeStage(stage: String, outputPath: String) {
    group = "build"
    script.set(nativeScript)
    stageName.set(stage)
    arguments.convention(emptyList())
    outputDirectory.convention(layout.buildDirectory.dir(outputPath))
    inputs.file(environmentScript).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.property("rustc", rustVersion)
    for (name in listOf("RUSTFLAGS", "CARGO_ENCODED_RUSTFLAGS", "RUSTC", "RUSTC_WRAPPER", "RUSTUP_TOOLCHAIN")) {
        inputs.property(name, providers.environmentVariable(name).orElse(""))
    }
}

val buildRustHost by tasks.registering(NativeOutputTask::class) {
    configureNativeStage("host", "desir/host")
    inputs.files(rustSources).withPathSensitivity(PathSensitivity.RELATIVE)
}

val generateDesirBindings by tasks.registering(NativeOutputTask::class) {
    configureNativeStage("bindings", "generated/uniffi/kotlin")
    val host = buildRustHost.flatMap { it.outputDirectory }
    inputs.dir(host)
    inputs.file(rustDir.resolve("crates/music-ffi/uniffi.toml"))
    inputs.files(rustDir.resolve("Cargo.toml"), rustDir.resolve("Cargo.lock"))
    arguments.add(host.map { it.asFile.absolutePath })
}

// KGP 2.1 does not read AGP 8.7's variant Kotlin source collection. Attach
// directly to the Kotlin source set, retaining the producing task dependency.
kotlin.sourceSets.named("main") {
    kotlin.srcDir(generateDesirBindings.flatMap { it.outputDirectory })
}

androidComponents {
    val sdk = sdkComponents.sdkDirectory
    val ndk = providers.environmentVariable("ANDROID_NDK_HOME")
        .filter { it.isNotBlank() }
        .map { file(it) }
        .orElse(sdk.map { it.dir("ndk/$nativeNdkVersion").asFile })

    onVariants { variant ->
        val variantName = variant.name.replaceFirstChar { it.uppercaseChar() }
        val jni = tasks.register<NativeOutputTask>("build${variantName}RustJni") {
            configureNativeStage("jni", "generated/desir/jniLibs/${variant.name}")
            val host = buildRustHost.flatMap { it.outputDirectory }
            val bindings = generateDesirBindings.flatMap { it.outputDirectory }
            inputs.dir(host)
            inputs.dir(bindings)
            inputs.files(rustSources).withPathSensitivity(PathSensitivity.RELATIVE)
            inputs.file(ndk.map { it.resolve("source.properties") })
            inputs.property("ndkRoot", ndk.map { it.absolutePath })
            inputs.property("cargoNdkVersion", providers.exec {
                workingDir(rustDir)
                commandLine("cargo", "ndk", "--version")
            }.standardOutput.asText)
            arguments.add(if (variant.buildType == "release") "release" else "dev")
            arguments.add(host.map { it.asFile.absolutePath })
            arguments.add(bindings.map { it.asFile.absolutePath })
            arguments.add(nativeApi.toString())
            arguments.addAll(nativeAbis)
        }
        checkNotNull(variant.sources.jniLibs).addGeneratedSourceDirectory(
            jni,
            NativeOutputTask::outputDirectory,
        )

        val apkDirectory = variant.artifacts.get(SingleArtifact.APK)
        tasks.register<Exec>("verify${variantName}Native") {
            group = "verification"
            inputs.dir(apkDirectory)
            val verifier = repoDir.resolve("scripts/verify-native.py")
            inputs.file(verifier)
            doFirst {
                val apk = fileTree(apkDirectory).matching { include("*.apk") }.singleFile
                val zipalign = sdk.get().file("build-tools/$sdkBuildTools/zipalign").asFile
                commandLine(
                    listOf(
                        "python3", verifier.absolutePath, apk.absolutePath,
                        "--ndk", ndk.get().absolutePath, "--zipalign", zipalign.absolutePath,
                    ) + nativeAbis.flatMap { listOf("--abi", it) },
                )
            }
        }
    }
}

val extractHostJna by tasks.registering(Sync::class) {
    val architecture = when (System.getProperty("os.arch")) {
        "aarch64", "arm64" -> "aarch64"
        "amd64", "x86_64" -> "x86-64"
        else -> error("Unsupported host JNA architecture.")
    }
    val os = System.getProperty("os.name")
    val prefix = when {
        os.startsWith("Mac") -> "darwin"
        os.startsWith("Linux") -> "linux"
        else -> error("Unsupported host OS for native tests: $os.")
    }
    from(hostJna.incoming.artifacts.resolvedArtifacts.map { zipTree(it.single().file) }) {
        include("com/sun/jna/$prefix-$architecture/libjnidispatch.*")
        eachFile { path = name }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("desir/host-jna"))
}

tasks.withType<Test>().configureEach {
    dependsOn(buildRustHost, extractHostJna)
    val host = buildRustHost.flatMap { it.outputDirectory }
    inputs.dir(host)
    inputs.dir(extractHostJna.map { it.destinationDir })
    doFirst {
        systemProperty("jna.boot.library.path", extractHostJna.get().destinationDir.absolutePath)
        systemProperty("jna.library.path", host.get().asFile.absolutePath)
        systemProperty("jna.nosys", "true")
        systemProperty("jna.nounpack", "true")
    }
}
