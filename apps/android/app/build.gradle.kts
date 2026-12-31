import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Test-only opt-in. Never produce Profile or release artifacts on this path.
val emulatorAbi = providers.gradleProperty("graphdeskEmulatorAbi").orNull
require(emulatorAbi == null || emulatorAbi == "x86_64") {
    "graphdeskEmulatorAbi only accepts x86_64 (Debug/instrumentation only)"
}
val graphAbi = emulatorAbi ?: "arm64-v8a"
val graphMinSdk = 26
if (emulatorAbi != null) layout.buildDirectory.set(layout.projectDirectory.dir("build/emulator-$graphAbi"))

android {
    namespace = "org.graphdesk.android"
    compileSdk = 36
    buildToolsVersion = "35.0.0"
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        applicationId = "org.graphdesk.android"
        minSdk = graphMinSdk
        targetSdk = 35
        versionCode = 25
        versionName = "0.1.0"
        ndk.abiFilters.add(graphAbi)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures.compose = true
    buildTypes {
        // Release-like measurement variant: no debug flag or debuggable ART,
        // same applicationId/versionCode/data model. R8 stays off until keep
        // rules for UniFFI/JNA are validated; the CI signs the unsigned APK
        // with the existing test certificate. Manifest adds profileable.
        create("profile") {
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.jniLibs.useLegacyPackaging = false
}

kotlin.compilerOptions.jvmTarget.set(JvmTarget.JVM_17)

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.coroutines.android)
    // The jar alone does not package Android's libjnidispatch.so as JNI libs.
    implementation(variantOf(libs.jna) { artifactType("aar") })

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test.junit)
    debugImplementation(libs.compose.test.manifest)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.core)
}

abstract class BuildGraphNative : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations
    @get:Internal abstract val repository: DirectoryProperty
    @get:Internal abstract val ndk: DirectoryProperty
    @get:Input abstract val abi: Property<String>
    @get:Input abstract val minSdk: Property<Int>
    @get:Internal abstract val cargoTarget: DirectoryProperty
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun buildNative() {
        val ndkPath = ndk.get().asFile.absolutePath
        exec.exec {
            workingDir(repository.get().asFile)
            // Honor AGP's exact side-by-side version instead of finding the newest NDK.
            environment(listOf("ANDROID_NDK_HOME", "ANDROID_NDK_ROOT", "ANDROID_NDK_PATH", "NDK_HOME")
                .associateWith { ndkPath })
            cargoTarget.orNull?.let { environment("CARGO_TARGET_DIR", it.asFile.absolutePath) }
            // cargo-ndk maps x86_64 to the Rust target x86_64-linux-android.
            commandLine(
                "cargo", "ndk", "--target", abi.get(), "--platform", minSdk.get().toString(),
                "-o", outputDirectory.get().asFile.absolutePath,
                "build", "--release", "--locked", "--jobs", "1", "-p", "graph-ffi", "--lib",
            )
        }
    }
}

abstract class GenerateGraphBindings : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations
    @get:Inject abstract val files: FileSystemOperations
    @get:Internal abstract val repository: DirectoryProperty
    @get:Internal abstract val cargoTarget: DirectoryProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val library: RegularFileProperty
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val generatorInputs: ConfigurableFileCollection
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val bindingConfig: RegularFileProperty
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val output = outputDirectory.get().asFile
        files.delete { delete(output) }
        exec.exec {
            workingDir(repository.get().asFile)
            // The host generator does not need full debug symbols.
            environment("CARGO_PROFILE_DEV_DEBUG", "0")
            cargoTarget.orNull?.let { environment("CARGO_TARGET_DIR", it.asFile.absolutePath) }
            commandLine(
                "cargo", "run", "--locked", "--jobs", "1", "-p", "graph-ffi", "--features", "bindgen",
                "--bin", "graphdesk-bindgen", "--", "generate", "--language", "kotlin", "--no-format",
                "--crate", "graph_ffi", "--config", bindingConfig.get().asFile.absolutePath,
                "--out-dir", output.absolutePath, library.get().asFile.absolutePath,
            )
        }
    }
}

val repo = layout.projectDirectory.dir("../../..")
val emulatorCargoTarget = emulatorAbi?.let { repo.dir("target/android-emulator-$it") }
val native = tasks.register<BuildGraphNative>("buildGraphNative") {
    repository.set(repo)
    ndk.set(androidComponents.sdkComponents.ndkDirectory)
    abi.set(graphAbi)
    minSdk.set(graphMinSdk)
    emulatorCargoTarget?.let { cargoTarget.set(it) }
    outputDirectory.set(layout.buildDirectory.dir("generated/graphdesk/jniLibs"))
    // Cargo tracks Rust/SQLite inputs, toolchain and compiler env; let it do
    // its own incremental check instead of partially duplicating it in Gradle.
    outputs.upToDateWhen { false }
}
val bindings = tasks.register<GenerateGraphBindings>("generateGraphBindings") {
    repository.set(repo)
    emulatorCargoTarget?.let { cargoTarget.set(it) }
    library.set(native.flatMap { it.outputDirectory.file("$graphAbi/libgraph_ffi.so") })
    generatorInputs.from(
        listOf("Cargo.toml", "Cargo.lock", "rust-toolchain.toml", "crates/graph-ffi/Cargo.toml",
            "crates/graph-ffi/src/bin/bindgen.rs").map { repo.file(it) },
    )
    bindingConfig.set(repo.file("crates/graph-ffi/uniffi.toml"))
    outputDirectory.set(layout.buildDirectory.dir("generated/graphdesk/kotlin"))
}

// The Kotlin Android plugin compiles these generated sources for both variants.
kotlin.sourceSets.named("main") {
    kotlin.srcDir(bindings.flatMap { it.outputDirectory })
}

androidComponents.beforeVariants { variant ->
    if (emulatorAbi != null && variant.buildType != "debug") variant.enable = false
}

androidComponents.onVariants { variant ->
    // Both Android variants use the same optimized Rust artifact. Producers
    // are wired into AGP; clean builds don't require copying libraries or sources.
    checkNotNull(variant.sources.jniLibs).addGeneratedSourceDirectory(native, BuildGraphNative::outputDirectory)
}
