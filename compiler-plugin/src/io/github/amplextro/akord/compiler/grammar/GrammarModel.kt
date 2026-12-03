package io.github.amplextro.akord.compiler.grammar

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name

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
 * Body of a rule that comes compiled: a rule of a library, or, in an incremental build, a rule of this module in a file that is
 * not compiled again. Its contents cannot be read, so it only holds the `@AkordRuleInfo` properties that the plugin attached
 * when the rule was compiled.
 *
 * A library rule never calls a rule of the module that uses it (module dependencies are acyclic), but a compiled rule of this
 * module can. [leftCalls] keeps left recursion through such a rule visible.
 *
 * @param leftCalls the rules it can call at the position where it started, before consuming any input
 */
internal data class LibraryRuleBody(
    val nullable: Boolean,
    val alwaysSucceeds: Boolean,
    val leftCalls: List<CallableId>,
    override val source: KtSourceElement?,
) : RuleExpr

/**
 * How [LibraryRuleBody.leftCalls] is written into `@AkordRuleInfo`: the class id and the name of each rule, all separated by a
 * backtick. A backtick cannot occur in a Kotlin name, not even in a quoted one.
 */
internal fun encodeLeftCalls(calls: List<CallableId>): String =
    calls.joinToString(LEFT_CALL_SEPARATOR) { it.classId!!.asString() + LEFT_CALL_SEPARATOR + it.callableName.asString() }

/** Reads what [encodeLeftCalls] wrote. Entries that cannot be read are left out: the info may come from another version of aKord. */
internal fun decodeLeftCalls(text: String): List<CallableId> {
    if (text.isEmpty()) return emptyList()
    return text.split(LEFT_CALL_SEPARATOR).chunked(2).mapNotNull { parts ->
        val (classId, name) = parts.takeIf { it.size == 2 } ?: return@mapNotNull null
        if (name.isEmpty() || !isClassIdText(classId)) return@mapNotNull null
        CallableId(ClassId.fromString(classId), Name.identifier(name))
    }
}

/**
 * Whether [text] has the shape of `a/b/Outer.Inner`: package names separated by `/`, then class names separated by `.`, none
 * of them empty. `ClassId.fromString` does not check this itself and would build an id without a class name.
 */
private fun isClassIdText(text: String): Boolean =
    text.split('/').none(String::isEmpty) && text.substringAfterLast('/').split('.').none(String::isEmpty)

private const val LEFT_CALL_SEPARATOR = "`"

/**
 * @param isOwn whether this is a rule of the object currently being checked. false for rules of other objects loaded by
 *              following references. Diagnostics are reported only for own rules (those of other objects come from their own check).
 */
internal class RuleDef(val id: CallableId, val body: RuleExpr, val isOwn: Boolean, val source: KtSourceElement?)

/** The rules of the object being checked, together with the rules of other objects reachable from them through references. */
internal class GrammarModel(val rules: Map<CallableId, RuleDef>)
