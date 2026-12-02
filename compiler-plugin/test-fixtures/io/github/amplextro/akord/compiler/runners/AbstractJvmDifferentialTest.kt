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
 * Differential test. Checks that generated code (`matches` of a `@Grammar`) and the interpreter (`Rule.matches`) give the same results
 * on many inputs.
 *
 * Like a box test, it passes if `box()` returns "OK". Only the behavior matters here, so no IR / FIR dumps are taken.
 * The functions that compare over a list of inputs (`testData/helpers/differential.kt`) are added to each test as an extra source.
 */
open class AbstractJvmDifferentialTest : AbstractJvmBlackBoxCodegenTestBase(FirParser.LightTree) {
    override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider {
        return EnvironmentBasedStandardLibrariesPathProvider
    }

    override fun configure(builder: TestConfigurationBuilder) = with(builder) {
        super.configure(this)
        defaultDirectives {
            +JvmEnvironmentConfigurationDirectives.FULL_JDK
            +CodegenTestDirectives.IGNORE_DEXING // Do not load R8 from the classpath
        }
        useAdditionalSourceProviders(::DifferentialHelperProvider)
        configurePlugin()
    }
}
