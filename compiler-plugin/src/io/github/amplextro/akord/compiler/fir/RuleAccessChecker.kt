package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirExpressionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirFunctionCallChecker
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.hasAnnotation
import org.jetbrains.kotlin.fir.expressions.FirCallableReferenceAccess
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.references.toResolvedNamedFunctionSymbol
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol

/**
 * `@Grammar` の中の `@Start` 以外の規則を、その文法の外から呼んでいたらエラーにする。
 *
 * Kotlin 的には public な関数だけど、文法の外に見せるのは `@Start` だけ、という決まりをここで守らせる。
 * （`@Ruleset` の規則は Kotlin の可視性にそのまま従うので、ここでは何もしない）
 */
internal object RuleAccessChecker : FirFunctionCallChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(expression: FirFunctionCall) {
        val symbol = expression.calleeReference.toResolvedNamedFunctionSymbol() ?: return
        checkRuleAccess(symbol, expression.source)
    }
}

/** 関数参照（`Inner::part`）も同じ。参照を経由して呼べば、呼び出しの検査をすり抜けられてしまうので。 */
internal object RuleReferenceAccessChecker : FirExpressionChecker<FirCallableReferenceAccess>(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(expression: FirCallableReferenceAccess) {
        val symbol = expression.calleeReference.toResolvedNamedFunctionSymbol() ?: return
        checkRuleAccess(symbol, expression.source)
    }
}

context(context: CheckerContext, reporter: DiagnosticReporter)
private fun checkRuleAccess(symbol: FirNamedFunctionSymbol, source: KtSourceElement?) {
    val session = context.session
    // モジュール内のすべての関数呼び出しで走るので、まず安い条件で大半を落とす
    val ownerTag = symbol.containingClassLookupTag() ?: return
    if (!symbol.returnsRule() || symbol.hasAnnotation(AkordNames.START, session)) return

    val owner = ownerTag.toRegularClassSymbol(session) ?: return
    if (!owner.hasAnnotation(AkordNames.GRAMMAR, session)) return
    // 文法の中なら、入れ子の object や無名 object の中からでも呼べる。いちばん近いクラスだけでなく、囲んでいる宣言を全部見る
    if (context.containingDeclarations.any { it == owner }) return

    reporter.reportOn(source, AkordErrors.INACCESSIBLE_RULE, symbol.name.asString(), owner.name.asString())
}
