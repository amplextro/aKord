import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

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
    macosArm64 {
        binaries.executable { entryPoint = "sample.app.main" }
    }
    iosArm64()
    iosSimulatorArm64()
    js {
        nodejs()
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":grammars"))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
