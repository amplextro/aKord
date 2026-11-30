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
 * 規則の本体の中の規則呼び出し `item()` を、`ruleRef("Json.item") { item() }` に書き換える。
 *
 * 規則の関数は呼ぶとすぐに `Rule` の木を組み立てるので、`expr()` の中で `factor()` を、`factor()` の中で
 * `expr()` を呼ぶような文法は、そのままだと組み立てるだけで無限に再帰する。呼び出しをラムダに包んで、
 * 判定の途中で本当に必要になるまで展開を遅らせる。
 *
 * 書き換えるのは規則の本体の中だけ。規則の外（`Json.value().matches(s)` など）から呼んだ規則は、
 * その本体の中の呼び出しがすでに遅延参照になっているので、そのまま呼んでいい。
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

    /** [rule] の本体の中を書き換える。作るラムダの親は [rule] になる。 */
    private inner class CallRewriter(private val rule: IrSimpleFunction) : IrElementTransformerVoid() {
        override fun visitCall(expression: IrCall): IrExpression {
            // 引数の中の規則呼び出しを先に書き換える。`many(item())` の `item()` もラムダに包まれる
            expression.transformChildrenVoid(this)
            val callee = expression.symbol.owner
            if (!callee.isRule()) return expression
            // ここで作った呼び出しはもう走査しない。走査すると、ラムダの中の `item()` をまた包み続けてしまう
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

            // 名前は判定には使わない。デバッグ時に、どの規則の参照かを見分けるため
            val name = listOfNotNull(callee.parentClassOrNull?.name?.asString(), callee.name.asString()).joinToString(".")
            val builder = DeclarationIrBuilder(context, rule.symbol, start, end)
            return builder.irCall(ruleRef).apply {
                arguments[0] = builder.irString(name)
                arguments[1] = lambdaExpression
            }
        }
    }
}
