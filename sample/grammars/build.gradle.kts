import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// The grammars, as a library. app uses them from another module
plugins {
    kotlin("multiplatform")
    id("io.github.amplextro.akord")
}

kotlin {
    jvm()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmWasi {
        nodejs()
    }
    linuxX64()
    linuxArm64()
    mingwX64()
    macosArm64()
    iosArm64()
    iosSimulatorArm64()
    js {
        nodejs()
    }
}
