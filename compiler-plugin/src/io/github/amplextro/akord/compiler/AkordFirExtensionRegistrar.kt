package io.github.amplextro.akord.compiler

import io.github.amplextro.akord.compiler.fir.AkordCheckersExtension
import io.github.amplextro.akord.compiler.fir.AkordErrors
import io.github.amplextro.akord.compiler.fir.MatchesGenerator
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar

class AkordFirExtensionRegistrar : FirExtensionRegistrar() {
    override fun ExtensionRegistrarContext.configurePlugin() {
        +::AkordCheckersExtension
        +::MatchesGenerator
        registerDiagnosticContainers(AkordErrors)
    }
}
