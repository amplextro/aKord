package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirFunctionCallChecker
import org.jetbrains.kotlin.fir.analysis.checkers.findClosestClassOrObject
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.hasAnnotation
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.references.toResolvedNamedFunctionSymbol
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol

/**
 * `@Grammar` の中の `@Start` 以外の規則を、その文法の外から呼んでいたらエラーにする。
 *
 * Kotlin 的には public な関数だけど、文法の外に見せるのは `@Start` だけ、という決まりをここで守らせる。
 * （`@Ruleset` の規則は Kotlin の可視性にそのまま従うので、ここでは何もしない）
 */
internal object RuleAccessChecker : FirFunctionCallChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(expression: FirFunctionCall) {
        val session = context.session
        val symbol = expression.calleeReference.toResolvedNamedFunctionSymbol() ?: return
        // モジュール内のすべての関数呼び出しで走るので、まず安い条件で大半を落とす
        val ownerTag = symbol.containingClassLookupTag() ?: return
        if (!symbol.returnsRule() || symbol.hasAnnotation(AkordNames.START, session)) return

        val owner = ownerTag.toRegularClassSymbol(session) ?: return
        if (!owner.hasAnnotation(AkordNames.GRAMMAR, session)) return
        if (context.findClosestClassOrObject() == owner) return

        reporter.reportOn(
            expression.source,
            AkordErrors.INACCESSIBLE_RULE,
            symbol.name.asString(),
            owner.name.asString(),
        )
    }
}
