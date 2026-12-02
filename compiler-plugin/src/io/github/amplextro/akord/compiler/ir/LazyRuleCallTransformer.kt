package io.github.amplextro.akord.compiler.ir

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.builders.irString
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionExpressionImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.parentClassOrNull
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.SpecialNames

/**
 * Rewrites a rule call `item()` inside a rule body into `ruleRef("Json.item") { item() }`.
 *
 * Calling a rule function builds its `Rule` tree right away. So a grammar where `expr()` calls `factor()` and `factor()`
 * calls `expr()` would recurse forever just by being built. Wrapping the call in a lambda delays the expansion
 * until matching actually needs it.
 *
 * Only rule bodies are rewritten. A rule called from outside a rule (`Json.value().matches(s)` and so on) can be called as is,
 * because the calls inside its body are already lazy references.
 */
internal class LazyRuleCallTransformer(
    private val context: IrPluginContext,
    private val ruleRef: IrSimpleFunctionSymbol,
) : IrElementTransformerVoid() {

    override fun visitSimpleFunction(declaration: IrSimpleFunction): IrSimpleFunction {
        if (declaration.isRule()) {
            declaration.body?.transformChildrenVoid(CallRewriter(declaration))
            return declaration
        }
        return super.visitSimpleFunction(declaration) as IrSimpleFunction
    }

    /** Rewrites inside the body of [rule]. The lambdas created here get [rule] as their parent. */
    private inner class CallRewriter(private val rule: IrSimpleFunction) : IrElementTransformerVoid() {
        override fun visitCall(expression: IrCall): IrExpression {
            // Rewrite rule calls in the arguments first. The `item()` in `many(item())` is wrapped in a lambda too
            expression.transformChildrenVoid(this)
            val callee = expression.symbol.owner
            if (!callee.isRule()) return expression
            // Do not traverse the call created here. Traversing it would keep wrapping the `item()` inside the lambda again and again
            return wrapInRuleRef(expression, callee)
        }

        private fun wrapInRuleRef(call: IrCall, callee: IrSimpleFunction): IrExpression {
            val start = call.startOffset
            val end = call.endOffset
            val lambda = context.irFactory.buildFun {
                startOffset = start
                endOffset = end
                origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
                name = SpecialNames.ANONYMOUS
                visibility = DescriptorVisibilities.LOCAL
                returnType = call.type
            }
            lambda.parent = rule
            lambda.body = DeclarationIrBuilder(context, lambda.symbol, start, end).irBlockBody {
                +irReturn(call)
            }
            val lambdaType = context.irBuiltIns.functionN(0).typeWith(call.type)
            val lambdaExpression = IrFunctionExpressionImpl(start, end, lambdaType, lambda, IrStatementOrigin.LAMBDA)

            // The name is not used for matching. It is there to tell which rule a reference points to when debugging
            val name = listOfNotNull(callee.parentClassOrNull?.name?.asString(), callee.name.asString()).joinToString(".")
            val builder = DeclarationIrBuilder(context, rule.symbol, start, end)
            return builder.irCall(ruleRef).apply {
                arguments[0] = builder.irString(name)
                arguments[1] = lambdaExpression
            }
        }
    }
}
