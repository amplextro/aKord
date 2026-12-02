package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirDeclarationChecker
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.getAnnotationByClassId
import org.jetbrains.kotlin.fir.declarations.getBooleanArgument
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.name.Name

/**
 * Checks how `@Memoize` is used.
 *
 * - Error on a function that is not a rule (outside `@Grammar` / `@Ruleset`, or not returning `Rule`). There is nothing to memoize
 * - Warning on a rule inside a `memoize = true` grammar. It is already memoized, so it has no effect
 */
internal object MemoizeChecker : FirDeclarationChecker<FirNamedFunction>(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirNamedFunction) {
        val session = context.session
        val memoize = declaration.getAnnotationByClassId(AkordNames.MEMOIZE, session) ?: return
        val container = declaration.symbol.ruleContainer(session)
        when {
            container == null || !declaration.symbol.returnsRule() ->
                reporter.reportOn(memoize.source, AkordErrors.MEMOIZE_ON_NON_RULE)
            container.memoizesAll() ->
                reporter.reportOn(memoize.source, AkordErrors.REDUNDANT_MEMOIZE)
        }
    }

    context(context: CheckerContext)
    private fun FirRegularClassSymbol.memoizesAll(): Boolean {
        val annotation = getAnnotationByClassId(AkordNames.GRAMMAR, context.session)
            ?: getAnnotationByClassId(AkordNames.RULESET, context.session)
            ?: return false
        // false when omitted (default values do not appear in the argument mapping)
        return annotation.getBooleanArgument(Name.identifier("memoize")) == true
    }
}
