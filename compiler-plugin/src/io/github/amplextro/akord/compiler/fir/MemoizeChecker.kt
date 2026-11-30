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
 * `@Memoize` の付け方を検査する。
 *
 * - 規則でない関数（`@Grammar` / `@Ruleset` の外、`Rule` を返さない）に付けたらエラー。覚えるものがない
 * - `memoize = true` の文法の中の規則に重ねて付けたら警告。もう覚えるので意味がない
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
        // 省略したら false（デフォルト値は引数の表に載らない）
        return annotation.getBooleanArgument(Name.identifier("memoize")) == true
    }
}
