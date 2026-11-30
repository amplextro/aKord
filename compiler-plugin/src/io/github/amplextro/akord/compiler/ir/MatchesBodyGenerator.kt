package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import io.github.amplextro.akord.compiler.fir.MatchesGenerator
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid

/**
 * [MatchesGenerator] が生やした `matches(input)` に、本体 `return start().matches(input)` を入れる。
 *
 * `start` は `@Start` のついた規則。FIR の宣言生成の時点では分からなかったが、IR ではすべて解決済みなので探せる。
 */
internal class MatchesBodyGenerator(
    private val context: IrPluginContext,
    private val ruleMatches: IrSimpleFunctionSymbol,
) : IrElementTransformerVoid() {

    override fun visitSimpleFunction(declaration: IrSimpleFunction): IrSimpleFunction {
        val origin = declaration.origin
        if (origin !is IrDeclarationOrigin.GeneratedByPlugin || origin.pluginKey != MatchesGenerator.Key) {
            return super.visitSimpleFunction(declaration) as IrSimpleFunction
        }
        // @Start がない・複数あるときは checker がエラーにしていて、ここまで来ない
        val start = declaration.parentAsClass.functions.singleOrNull { it.hasAnnotation(AkordNames.START) } ?: return declaration
        val receiver = declaration.dispatchReceiverParameter ?: return declaration
        val input = declaration.parameters.single { it.kind == IrParameterKind.Regular }

        declaration.body = DeclarationIrBuilder(context, declaration.symbol).irBlockBody {
            val startCall = irCall(start.symbol).apply { arguments[0] = irGet(receiver) }
            +irReturn(irCall(ruleMatches).apply {
                arguments[0] = startCall
                arguments[1] = irGet(input)
            })
        }
        return declaration
    }
}
