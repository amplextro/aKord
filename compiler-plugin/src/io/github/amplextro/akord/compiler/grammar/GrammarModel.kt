package io.github.amplextro.akord.compiler.grammar

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.name.CallableId

/**
 * Parsing expression read from a rule body.
 *
 * Instead of carrying FIR expressions around as is, they are first lowered into this small tree and then analyzed.
 * [source] is kept for the position of diagnostics (which expression gets the red underline).
 */
internal sealed interface RuleExpr {
    val source: KtSourceElement?
}

/** `lit('a')` / `lit("abc")` */
internal data class Literal(val text: String, override val source: KtSourceElement?) : RuleExpr

/** `charIn('0'..'9')` / `anyChar()` — always consumes one char. If [range] is null, it is `anyChar()` (any char). */
internal data class SingleChar(val range: CharRange?, override val source: KtSourceElement?) : RuleExpr

/** `eof()` — consumes nothing */
internal data class EndOfInput(override val source: KtSourceElement?) : RuleExpr

/** Rule call: `term()` / `Lit.digit()`. Same shape for rules of another object. */
internal data class RuleRef(val rule: CallableId, override val source: KtSourceElement?) : RuleExpr

/** `a + b` */
internal data class Sequence(val first: RuleExpr, val second: RuleExpr, override val source: KtSourceElement?) : RuleExpr

/** `a or b` */
internal data class Choice(val first: RuleExpr, val second: RuleExpr, override val source: KtSourceElement?) : RuleExpr

/** `many(a)`(0..∞) / `some(a)`(1..∞) / `opt(a)`(0..1) / `a * 3` / `a * (2..4)`. No upper bound if [max] is null. */
internal data class Repetition(
    val body: RuleExpr,
    val min: Int,
    val max: Int?,
    override val source: KtSourceElement?,
) : RuleExpr

/** `ahead(a)` / `notAhead(a)` ([negated]) — consumes nothing */
internal data class Lookahead(val body: RuleExpr, val negated: Boolean, override val source: KtSourceElement?) : RuleExpr

/**
 * Body of a rule from another module (compiled library). Its contents cannot be read, so it only holds the
 * `@AkordRuleInfo` properties that the plugin attached when the library was compiled.
 * Library rules do not call consumer-side rules (module dependencies are acyclic), so this is enough for analysis.
 */
internal data class LibraryRuleBody(
    val nullable: Boolean,
    val alwaysSucceeds: Boolean,
    override val source: KtSourceElement?,
) : RuleExpr

/**
 * @param isOwn whether this is a rule of the object currently being checked. false for rules of other objects loaded by
 *              following references. Diagnostics are reported only for own rules (those of other objects come from their own check).
 */
internal class RuleDef(val id: CallableId, val body: RuleExpr, val isOwn: Boolean, val source: KtSourceElement?)

/** The rules of the object being checked, together with the rules of other objects reachable from them through references. */
internal class GrammarModel(val rules: Map<CallableId, RuleDef>)
