// Compiler API differences for Kotlin 2.3.20 up to (not including) 2.4.0. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler

import io.github.amplextro.akord.compiler.fir.AkordErrors
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar

abstract class CompatCompilerPluginRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String
        get() = BuildConfig.KOTLIN_PLUGIN_ID
}

abstract class CompatFirExtensionRegistrar : FirExtensionRegistrar() {
    // ExtensionRegistrarContext is protected, so this lives in a base class rather than in an extension function
    protected fun ExtensionRegistrarContext.registerAkordDiagnostics() {
        registerDiagnosticContainers(AkordErrors)
    }
}
