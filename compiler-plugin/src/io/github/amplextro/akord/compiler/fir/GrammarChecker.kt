package io.github.amplextro.akord.compiler.fir

import io.github.amplextro.akord.compiler.grammar.GrammarAnalysis
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirRegularClassChecker
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.hasAnnotation
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId

/** `@Grammar` / `@Ruleset` のついたクラスを見つけて、文法として正しいかを検査する。 */
internal object GrammarChecker : FirRegularClassChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirRegularClass) {
        val session = context.session
        val isGrammar = declaration.hasAnnotation(AkordNames.GRAMMAR, session)
        val isRuleset = declaration.hasAnnotation(AkordNames.RULESET, session)
        if (!isGrammar && !isRuleset) return

        if (isGrammar && isRuleset) {
            reporter.reportOn(declaration.source, AkordErrors.GRAMMAR_AND_RULESET)
            return
        }
        if (declaration.classKind != ClassKind.OBJECT) {
            reporter.reportOn(declaration.source, AkordErrors.NOT_AN_OBJECT)
            return
        }

        if (isGrammar) checkGeneratedNamesNotDeclared(declaration)

        val extractor = GrammarExtractor(session, declaration)
        val captures = if (isGrammar) {
            CaptureChecker.checkDeclaration(declaration, extractor.ruleFunctions.map { it.name }.toSet())
        } else {
            emptyList()
        }

        // 入口の数: @Grammar はちょうど1つ、@Ruleset は0
        val startRules = extractor.ruleFunctions.filter { it.hasAnnotation(AkordNames.START, session) }
        when {
            isRuleset -> startRules.forEach { reporter.reportOn(it.source, AkordErrors.START_IN_RULESET) }
            startRules.isEmpty() -> reporter.reportOn(declaration.source, AkordErrors.MISSING_START_RULE)
            startRules.size > 1 -> startRules.forEach { reporter.reportOn(it.source, AkordErrors.MULTIPLE_START_RULES) }
        }

        val grammar = extractor.extractModel() ?: return
        val analysis = GrammarAnalysis(grammar)
        val ownClassId = declaration.symbol.classId

        for (recursion in analysis.findLeftRecursions()) {
            val path = recursion.cycle.joinToString(" -> ") { it.render(ownClassId) }
            reporter.reportOn(recursion.call.source, AkordErrors.LEFT_RECURSION, path)
        }
        for (repetition in analysis.findNullableRepetitions()) {
            reporter.reportOn(repetition.body.source, AkordErrors.NULLABLE_REPETITION)
        }
        for (alternative in analysis.findUnreachableAlternatives()) {
            reporter.reportOn(alternative.source, AkordErrors.UNREACHABLE_ALTERNATIVE)
        }
        if (isGrammar && startRules.size == 1) {
            val start = startRules.single().symbol.callableId
            CaptureChecker.checkAgainstGrammar(
                captures,
                ruleIdOf = { name -> extractor.ruleFunctions.firstOrNull { it.name == name }?.symbol?.callableId },
                bodyOf = { grammar.rules[it]?.body },
                counts = analysis.matchCounts(start),
            )
            for (rule in analysis.findUnreachableRules(start)) {
                reporter.reportOn(rule.source, AkordErrors.UNREACHABLE_RULE)
            }
        }
    }

    /**
     * `matches` と `matchEntire` は [MatchesGenerator] が生やすので、ユーザーは書けない。
     * 生成側は名前だけ見て譲るので、オーバーロード（`matches(String)` など）もここで止めないと、生成版が黙って消える。
     */
    @OptIn(DirectDeclarationsAccess::class)
    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkGeneratedNamesNotDeclared(declaration: FirRegularClass) {
        for (function in declaration.declarations.filterIsInstance<FirNamedFunction>()) {
            when (function.name) {
                MatchesGenerator.MATCHES_NAME -> reporter.reportOn(function.source, AkordErrors.MATCHES_IS_GENERATED)
                MatchesGenerator.MATCH_ENTIRE_NAME -> reporter.reportOn(function.source, AkordErrors.MATCH_ENTIRE_IS_GENERATED)
            }
        }
    }

    /** 自分の規則は `expr`、他の object の規則は `Lit.digit` のように表示する。 */
    private fun CallableId.render(ownClassId: ClassId): String =
        if (classId == ownClassId) callableName.asString() else "${classId?.shortClassName}.$callableName"
}
