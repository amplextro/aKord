// Compiler API differences for Kotlin 2.2.20 up to (not including) 2.3.0. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler

import io.github.amplextro.akord.compiler.fir.AkordErrors
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar

/** There is no `pluginId` before 2.3.0. */
abstract class CompatCompilerPluginRegistrar : CompilerPluginRegistrar()

abstract class CompatFirExtensionRegistrar : FirExtensionRegistrar() {
    // ExtensionRegistrarContext is protected, so this lives in a base class rather than in an extension function
    protected fun ExtensionRegistrarContext.registerAkordDiagnostics() {
        registerDiagnosticContainers(AkordErrors)
    }
}
