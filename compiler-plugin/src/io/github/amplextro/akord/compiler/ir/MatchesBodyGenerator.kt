package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import io.github.amplextro.akord.compiler.fir.MatchesGenerator
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irEquals
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irInt
import org.jetbrains.kotlin.ir.builders.irBoolean
import org.jetbrains.kotlin.ir.builders.irCallConstructor
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid

/**
 * Fills in the body of the `matches(input)` that [MatchesGenerator] declared:
 * `return start$match(input, 0, MatchState(recording = false)) == input.length`.
 *
 * `start` is the rule with `@Start`, and `start$match` is the matcher function that [RuleMatcherGenerator] added.
 * At FIR declaration generation it was not known which rule has `@Start`, but in IR everything is resolved, so it can be found.
 * Like `Rule.matches` in runtime, this is true only when the whole input matches.
 */
internal class MatchesBodyGenerator(
    private val context: IrPluginContext,
    private val matchers: RuleMatcherGenerator,
    private val symbols: StateSymbols,
) : IrElementTransformerVoid() {
    private val charSequence = CharSequenceSymbols(context)

    override fun visitSimpleFunction(declaration: IrSimpleFunction): IrSimpleFunction {
        val origin = declaration.origin
        if (origin !is IrDeclarationOrigin.GeneratedByPlugin || origin.pluginKey != MatchesGenerator.Key) {
            return super.visitSimpleFunction(declaration) as IrSimpleFunction
        }
        // When `@Start` is missing or appears more than once, the checker has already reported an error, so we never get here
        val start = declaration.parentAsClass.functions.singleOrNull { it.hasAnnotation(AkordNames.START) } ?: return declaration
        val matcher = matchers.matcherOf(start) ?: return declaration
        val receiver = declaration.dispatchReceiverParameter ?: return declaration
        val input = declaration.parameters.single { it.kind == IrParameterKind.Regular }

        declaration.body = DeclarationIrBuilder(context, declaration.symbol).irBlockBody {
            val end = irCall(matcher.symbol).apply {
                arguments[0] = irGet(receiver)
                arguments[1] = irGet(input)
                arguments[2] = irInt(0)
                // Only matching, so captures are not recorded. Memos are still used
                arguments[3] = irCallConstructor(symbols.constructor.symbol, emptyList()).apply { arguments[0] = irBoolean(false) }
            }
            +irReturn(irEquals(end, charSequence.length(this, irGet(input))))
        }
        return declaration
    }
}
