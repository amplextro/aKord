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
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol

/**
 * Reports an error when a non-`@Start` rule of a `@Grammar` is called from outside that grammar.
 *
 * To Kotlin these are public functions, but this enforces the rule that only `@Start` is visible outside the grammar.
 * (`@Ruleset` rules follow Kotlin visibility as is, so nothing is done for them here.)
 */
internal object RuleAccessChecker : FirFunctionCallChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(expression: FirFunctionCall) {
        val symbol = expression.calleeReference.toResolvedNamedFunctionSymbol() ?: return
        checkRuleAccess(symbol, expression.source)
    }
}

/** Same for function references (`Inner::part`). Calling through a reference would otherwise slip past the call check. */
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
    // This runs on every function call in the module, so cheap conditions filter out most calls first
    val ownerTag = symbol.containingClassLookupTag() ?: return
    if (!symbol.returnsRule() || !symbol.isWrittenInItsClass() || symbol.hasAnnotation(AkordNames.START, session)) return

    // Not `toRegularClassSymbol`: in Kotlin 2.3.0 and 2.3.10 a context-parameter overload makes the call ambiguous
    val owner = session.symbolProvider.getClassLikeSymbolByClassId(ownerTag.classId) as? FirRegularClassSymbol ?: return
    if (!owner.hasAnnotation(AkordNames.GRAMMAR, session)) return
    // Inside the grammar, calls are allowed even from nested or anonymous objects.
    // Check all enclosing declarations, not just the nearest class
    if (context.isInside(owner)) return

    reporter.reportOn(source, AkordErrors.INACCESSIBLE_RULE, symbol.name.asString(), owner.name.asString())
}
