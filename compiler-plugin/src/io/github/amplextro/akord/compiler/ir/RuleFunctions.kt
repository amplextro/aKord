package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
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
