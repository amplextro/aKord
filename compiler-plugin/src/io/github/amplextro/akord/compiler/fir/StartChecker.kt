package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirDeclarationChecker
import org.jetbrains.kotlin.fir.declarations.getAnnotationByClassId

/**
 * Reports `@Start` on a function that is not in a `@Grammar` / `@Ruleset` object.
 *
 * [GrammarChecker] looks only at annotated objects, so without this an object whose `@Grammar` was forgotten would get no
 * diagnostic of aKord at all: the only sign would be that `matches` does not exist. (`@Start` in a `@Ruleset` and the number of
 * `@Start` rules in a `@Grammar` are checked there.)
 */
internal object StartChecker : FirDeclarationChecker<CompatNamedFunction>(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: CompatNamedFunction) {
        val session = context.session
        val start = declaration.getAnnotationByClassId(AkordNames.START, session) ?: return
        if (declaration.symbol.ruleContainer(session) == null) {
            reporter.reportOn(start.source, AkordErrors.START_OUTSIDE_GRAMMAR)
        }
    }
}
