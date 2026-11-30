package io.github.amplextro.akord.compiler.runners

import io.github.amplextro.akord.compiler.services.DifferentialHelperProvider
import io.github.amplextro.akord.compiler.services.configurePlugin
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.test.runners.codegen.AbstractJvmBlackBoxCodegenTestBase
import org.jetbrains.kotlin.test.services.EnvironmentBasedStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.KotlinStandardLibrariesPathProvider

/**
 * 差分テスト。生成コード（`@Grammar` の `matches`）とインタプリタ（`Rule.matches`）の結果が、
 * たくさんの入力で一致するかを見る。
 *
 * box テストと同じく `box()` が "OK" を返せば成功。ただし見たいのは振る舞いだけなので、IR / FIR のダンプは取らない。
 * 入力を並べて比べる関数（`testData/helpers/differential.kt`）を、各テストに追加のソースとして差し込む。
 */
open class AbstractJvmDifferentialTest : AbstractJvmBlackBoxCodegenTestBase(FirParser.LightTree) {
    override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider {
        return EnvironmentBasedStandardLibrariesPathProvider
    }

    override fun configure(builder: TestConfigurationBuilder) = with(builder) {
        super.configure(this)
        defaultDirectives {
            +JvmEnvironmentConfigurationDirectives.FULL_JDK
            +CodegenTestDirectives.IGNORE_DEXING // Avoids loading R8 from the classpath.
        }
        useAdditionalSourceProviders(::DifferentialHelperProvider)
        configurePlugin()
    }
}
