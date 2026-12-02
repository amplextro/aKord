package io.github.amplextro.akord.compiler

import io.github.amplextro.akord.compiler.fir.AkordCheckersExtension
import io.github.amplextro.akord.compiler.fir.MatchesGenerator

class AkordFirExtensionRegistrar : CompatFirExtensionRegistrar() {
    override fun ExtensionRegistrarContext.configurePlugin() {
        +::AkordCheckersExtension
        +::MatchesGenerator
        registerAkordDiagnostics()
    }
}
