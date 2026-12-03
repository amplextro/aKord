package io.github.amplextro.akord.compiler.fir

import io.github.amplextro.akord.compiler.grammar.GrammarAnalysis
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirRegularClassChecker
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.hasAnnotation
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name

/** Finds classes annotated with `@Grammar` / `@Ruleset` and checks that they are valid grammars. */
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

        // Number of start rules: exactly one for @Grammar, zero for @Ruleset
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
            val ruleIdOf = { name: Name -> extractor.ruleFunctions.firstOrNull { it.name == name }?.symbol?.callableId }
            // Decided by the declared types alone, like the generated `Match` implementation, which reads the same properties
            val nested = captures.filter { it.nestedGrammar != null }.mapNotNullTo(HashSet()) { ruleIdOf(it.property.name) }
            CaptureChecker.checkAgainstGrammar(
                captures,
                ruleIdOf = ruleIdOf,
                bodyOf = { grammar.rules[it]?.body },
                counts = analysis.matchCounts(start, nested),
            )
            for (rule in analysis.findUnreachableRules(start)) {
                reporter.reportOn(rule.source, AkordErrors.UNREACHABLE_RULE)
            }
        }
    }

    /**
     * [MatchesGenerator] generates `matches` and `matchEntire`, so the user cannot declare them.
     * The generator steps aside by name alone, so overloads (`matches(String)` etc.) must also be stopped here,
     * or the generated version silently disappears.
     */
    @OptIn(DirectDeclarationsAccess::class)
    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkGeneratedNamesNotDeclared(declaration: FirRegularClass) {
        for (function in declaration.declarations.filterIsInstance<CompatNamedFunction>()) {
            when (function.name) {
                MatchesGenerator.MATCHES_NAME -> reporter.reportOn(function.source, AkordErrors.MATCHES_IS_GENERATED)
                MatchesGenerator.MATCH_ENTIRE_NAME -> reporter.reportOn(function.source, AkordErrors.MATCH_ENTIRE_IS_GENERATED)
            }
        }
    }

    /** Renders own rules as `expr` and rules of other objects as `Lit.digit`. */
    private fun CallableId.render(ownClassId: ClassId): String =
        if (classId == ownClassId) callableName.asString() else "${classId?.shortClassName}.$callableName"
}
