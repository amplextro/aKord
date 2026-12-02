// Compiler API differences for Kotlin 2.3.0 up to (not including) 2.3.20. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler.runners

import org.jetbrains.kotlin.test.builders.RegisteredDirectivesBuilder
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives

/** Keeps the test infrastructure from appending generated FIR tags to test files. */
fun RegisteredDirectivesBuilder.disableGeneratedFirTags() {
    +FirDiagnosticsDirectives.DISABLE_GENERATED_FIR_TAGS
}
