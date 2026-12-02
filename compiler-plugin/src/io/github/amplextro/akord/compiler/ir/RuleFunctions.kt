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

/** Whether this is a class with @Grammar / @Ruleset. */
internal fun IrClass.isRuleContainer(): Boolean =
    hasAnnotation(AkordNames.GRAMMAR) || hasAnnotation(AkordNames.RULESET)

/**
 * Whether this is a rule function. Same condition as on the FIR side
 * ([io.github.amplextro.akord.compiler.fir.returnsRule] and `ruleContainer`): a member of an @Grammar / @Ruleset class
 * that returns `Rule`.
 */
internal fun IrSimpleFunction.isRule(): Boolean =
    parentClassOrNull?.isRuleContainer() == true && returnType.classFqName == AkordNames.RULE.asSingleFqName()

/** All classes in the module, including nested classes (an object inside an object, and so on). */
internal fun IrModuleFragment.allClasses(): List<IrClass> {
    fun IrClass.withNested(): List<IrClass> = listOf(this) + declarations.filterIsInstance<IrClass>().flatMap { it.withNested() }
    return files.flatMap { file -> file.declarations.filterIsInstance<IrClass>() }.flatMap { it.withNested() }
}

/** The expression of a rule body. In IR, both `fun f() = e` and `fun f(): Rule { return e }` become "a block with only `return e`". */
internal fun IrSimpleFunction.ruleExpressionOrNull(): IrExpression? = when (val body = body) {
    is IrBlockBody -> (body.statements.singleOrNull() as? IrReturn)?.value
    is IrExpressionBody -> body.expression
    else -> null
}
