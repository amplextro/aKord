import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    explicitApi()

    // Catch public API changes in CI. `@AkordInternalApi` declarations are included too, because generated code already compiled into
    // other libraries calls them.
    // When changing them on purpose, update the dump in runtime/api/ with `./gradlew :akord-runtime:updateKotlinAbi`
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    jvm()
    js {
        nodejs()
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmWasi {
        nodejs()
    }
    // Native: tests can run only on targets for the host OS. The others are cross-compiled to build klibs
    linuxX64()
    linuxArm64()
    mingwX64()
    macosArm64()
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
