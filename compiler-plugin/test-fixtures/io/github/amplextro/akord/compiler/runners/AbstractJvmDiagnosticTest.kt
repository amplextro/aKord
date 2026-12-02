package io.github.amplextro.akord.compiler.runners

import io.github.amplextro.akord.compiler.services.configurePlugin
import io.github.amplextro.akord.compiler.services.isPrimaryKotlin
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives
import org.jetbrains.kotlin.test.directives.DiagnosticsDirectives
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.test.directives.TestPhaseDirectives
import org.jetbrains.kotlin.test.runners.AbstractFirPhasedDiagnosticTest
import org.jetbrains.kotlin.test.services.EnvironmentBasedStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.KotlinStandardLibrariesPathProvider

open class AbstractJvmDiagnosticTest : AbstractFirPhasedDiagnosticTest(FirParser.LightTree) {
    override fun createKotlinStandardLibrariesPathProvider(): KotlinStandardLibrariesPathProvider {
        return EnvironmentBasedStandardLibrariesPathProvider
    }

    override fun configure(builder: TestConfigurationBuilder) = with(builder) {
        super.configure(builder)
        // The holders of directives usable in tests are in the org.jetbrains.kotlin.test.directives package
        // (ModuleStructureDirectives, LanguageSettingsDirectives, DiagnosticsDirectives, FirDiagnosticsDirectives,
        // CodegenTestDirectives, JvmEnvironmentConfigurationDirectives, and so on)
        defaultDirectives {
            if (isPrimaryKotlin) {
                // Write the full text of diagnostic messages to *.diag.txt, so tests pin the wording too
                +DiagnosticsDirectives.RENDER_DIAGNOSTICS_FULL_TEXT
            } else {
                // Before 2.4.20 the test infrastructure asks to run tests with only warnings up to the backend
                TestPhaseDirectives.DISABLE_NEXT_PHASE_SUGGESTION with "aKord's diagnostic tests stop at the frontend"
            }
            disableGeneratedFirTags()
            +JvmEnvironmentConfigurationDirectives.FULL_JDK

            +CodegenTestDirectives.IGNORE_DEXING // Do not load R8 from the classpath
        }

        configurePlugin()
    }
}
