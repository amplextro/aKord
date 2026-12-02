package io.github.amplextro.akord.compiler.runners

import io.github.amplextro.akord.compiler.services.configurePlugin
import io.github.amplextro.akord.compiler.services.isPrimaryKotlin
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.test.services.EnvironmentBasedStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.KotlinStandardLibrariesPathProvider

open class AbstractJvmBoxTest : BlackBoxTestBase() {
    override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider {
        return EnvironmentBasedStandardLibrariesPathProvider
    }

    override fun configure(builder: TestConfigurationBuilder) = with(builder) {
        super.configure(this)
        // The holders of directives usable in tests are in the org.jetbrains.kotlin.test.directives package
        // (ModuleStructureDirectives, LanguageSettingsDirectives, DiagnosticsDirectives, FirDiagnosticsDirectives,
        // CodegenTestDirectives, JvmEnvironmentConfigurationDirectives, and so on)
        defaultDirectives {
            if (isPrimaryKotlin) {
                +CodegenTestDirectives.DUMP_IR
                +FirDiagnosticsDirectives.FIR_DUMP
            }
            +JvmEnvironmentConfigurationDirectives.FULL_JDK

            +CodegenTestDirectives.IGNORE_DEXING // Do not load R8 from the classpath
        }

        configurePlugin()
    }
}
