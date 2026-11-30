package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.KtDiagnosticRenderers.TO_STRING
import org.jetbrains.kotlin.diagnostics.KtDiagnosticsContainer
import org.jetbrains.kotlin.diagnostics.SourceElementPositioningStrategies
import org.jetbrains.kotlin.diagnostics.error0
import org.jetbrains.kotlin.diagnostics.error1
import org.jetbrains.kotlin.diagnostics.error2
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.warning0
import org.jetbrains.kotlin.psi.KtElement

internal object AkordErrors : KtDiagnosticsContainer() {
    // object の形
    val NOT_AN_OBJECT by error0<KtElement>(SourceElementPositioningStrategies.DECLARATION_NAME)
    val GRAMMAR_AND_RULESET by error0<KtElement>(SourceElementPositioningStrategies.DECLARATION_NAME)
    val MISSING_START_RULE by error0<KtElement>(SourceElementPositioningStrategies.DECLARATION_NAME)
    val MULTIPLE_START_RULES by error0<KtElement>(SourceElementPositioningStrategies.DECLARATION_NAME)
    val START_IN_RULESET by error0<KtElement>(SourceElementPositioningStrategies.DECLARATION_NAME)

    // 規則の形
    val INVALID_RULE_DECLARATION by error1<KtElement, String>(SourceElementPositioningStrategies.DECLARATION_NAME)
    val UNSUPPORTED_GRAMMAR_EXPRESSION by error0<KtElement>()
    val NON_LITERAL_ARGUMENT by error0<KtElement>()
    val INVALID_REPEAT_COUNT by error0<KtElement>()
    val INACCESSIBLE_RULE by error2<KtElement, String, String>()
    val RULE_FROM_LIBRARY by error0<KtElement>()

    // 文法全体の性質
    val LEFT_RECURSION by error1<KtElement, String>()
    val NULLABLE_REPETITION by error0<KtElement>()
    val UNREACHABLE_RULE by warning0<KtElement>(SourceElementPositioningStrategies.DECLARATION_NAME)

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = Renderers

    // 引数のあるメッセージは MessageFormat を通るので、シングルクォートは '' と書く
    object Renderers : BaseDiagnosticRendererFactory() {
        override val MAP: KtDiagnosticFactoryToRendererMap by KtDiagnosticFactoryToRendererMap("Akord") {
            it.put(NOT_AN_OBJECT, "@Grammar and @Ruleset can only be applied to objects.")
            it.put(GRAMMAR_AND_RULESET, "An object cannot be both a @Grammar and a @Ruleset.")
            it.put(MISSING_START_RULE, "A grammar needs exactly one rule marked with @Start.")
            it.put(MULTIPLE_START_RULES, "A grammar needs exactly one rule marked with @Start, but several were found.")
            it.put(START_IN_RULESET, "A ruleset has no entry point, so @Start is not allowed here.")
            it.put(INVALID_RULE_DECLARATION, "Invalid rule declaration: {0}.", TO_STRING)
            it.put(
                UNSUPPORTED_GRAMMAR_EXPRESSION,
                "Only grammar DSL calls and calls to rules are allowed in a rule body.",
            )
            it.put(NON_LITERAL_ARGUMENT, "The argument of 'lit' must be a character or string literal.")
            it.put(
                INVALID_REPEAT_COUNT,
                "A repeat count must be a positive integer literal or a range of non-negative integer literals like 2..4.",
            )
            it.put(
                INACCESSIBLE_RULE,
                "Rule ''{0}'' is internal to grammar ''{1}''. Only the @Start rule of a grammar can be used from outside.",
                TO_STRING,
                TO_STRING,
            )
            it.put(RULE_FROM_LIBRARY, "Rules from compiled libraries are not supported yet.")
            it.put(LEFT_RECURSION, "Left recursion: {0}. This call is reached without consuming any input.", TO_STRING)
            it.put(
                NULLABLE_REPETITION,
                "This expression can match the empty string, so repeating it would never terminate.",
            )
            it.put(UNREACHABLE_RULE, "This rule is never used: it cannot be reached from the @Start rule.")
        }
    }
}
