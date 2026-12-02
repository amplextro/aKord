import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    explicitApi()

    // 公開 API の変化を CI で止める。`@AkordInternalApi` の宣言も、ほかのライブラリにコンパイル済みの生成コードが呼ぶので含める。
    // 意図して変えたときは `./gradlew :akord-runtime:updateKotlinAbi` で runtime/api/ の記録を更新する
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
    // Native: テストを動かせるのはホストと同じ OS のターゲットだけ。ほかはクロスコンパイルで klib を作る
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
