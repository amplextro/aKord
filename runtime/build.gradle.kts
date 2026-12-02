import java.util.Properties
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootExtension

plugins {
    kotlin("multiplatform")
    `maven-publish`
}

// The same group and version as the root build (version: akord.version in ../gradle.properties)
group = "io.github.amplextro.akord"
version = Properties().apply { file("../gradle.properties").inputStream().use(::load) }.getProperty("akord.version")

kotlin {
    explicitApi()

    // Catch public API changes in CI. `@AkordInternalApi` declarations are included too, because generated code already compiled into
    // other libraries calls them.
    // When changing them on purpose, update the dump in runtime/api/ with `./gradlew :akord-runtime:updateLegacyAbi`
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation {
        enabled.set(true)
    }

    // Java 8, like the Kotlin standard library: the runtime runs in users' applications
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_1_8)
        }
    }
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
            implementation(kotlin("test"))
        }
    }
}

// In the Kotlin Gradle plugin of the oldest supported version, the ABI check is named checkLegacyAbi and is not part of check
tasks.named("check") {
    dependsOn("checkLegacyAbi")
}

publishing {
    repositories {
        // A local repository (in the root build's build directory) for sample/, which uses the published artifacts the way users do
        maven(file("../build/test-repo")) {
            name = "test"
        }
    }
}

// The JS tests run on mocha, whose version comes with the Kotlin Gradle plugin of the oldest supported Kotlin. Its dependency
// serialize-javascript 6.x has known vulnerabilities (GHSA-5c6j-r48x-rmvq and others), so pin a fixed version
plugins.withType<YarnPlugin> {
    the<YarnRootExtension>().resolution("serialize-javascript", "^7.1.3")
}
