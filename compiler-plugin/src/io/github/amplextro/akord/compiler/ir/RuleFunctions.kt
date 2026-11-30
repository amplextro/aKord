package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.parentClassOrNull

/** @Grammar / @Ruleset のついたクラスか。 */
internal fun IrClass.isRuleContainer(): Boolean =
    hasAnnotation(AkordNames.GRAMMAR) || hasAnnotation(AkordNames.RULESET)

/**
 * 規則の関数か。FIR 側の判定（[io.github.amplextro.akord.compiler.fir.returnsRule] と `ruleContainer`）と同じ条件で、
 * @Grammar / @Ruleset のクラスのメンバーで `Rule` を返すもの。
 */
internal fun IrSimpleFunction.isRule(): Boolean =
    parentClassOrNull?.isRuleContainer() == true && returnType.classFqName == AkordNames.RULE.asSingleFqName()

/** モジュールの中のすべてのクラス。ネストしたクラス（object の中の object など）も含む。 */
internal fun IrModuleFragment.allClasses(): List<IrClass> {
    fun IrClass.withNested(): List<IrClass> = listOf(this) + declarations.filterIsInstance<IrClass>().flatMap { it.withNested() }
    return files.flatMap { file -> file.declarations.filterIsInstance<IrClass>() }.flatMap { it.withNested() }
}

/** 規則の本体の式。`fun f() = e` も `fun f(): Rule { return e }` も IR では「`return e` だけのブロック」になる。 */
internal fun IrSimpleFunction.ruleExpressionOrNull(): IrExpression? = when (val body = body) {
    is IrBlockBody -> (body.statements.singleOrNull() as? IrReturn)?.value
    is IrExpressionBody -> body.expression
    else -> null
}
