package io.github.amplextro.akord.compiler

import io.github.amplextro.akord.compiler.ir.AkordIrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrarAdapter

class AkordCompilerPluginRegistrar : CompatCompilerPluginRegistrar() {
    override val supportsK2: Boolean
        get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        FirExtensionRegistrarAdapter.registerExtension(AkordFirExtensionRegistrar())
        IrGenerationExtension.registerExtension(AkordIrGenerationExtension())
    }
}
