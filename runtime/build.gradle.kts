plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    explicitApi()

    // TODO: JS / Native ターゲットはあとで戻す（テンプレ元は全ターゲット対応）
    jvm()
}
