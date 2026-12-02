package io.github.amplextro.akord

/**
 * A parsing expression.
 *
 * The DSL functions only build this tree. [matches] does the matching by interpreting it.
 * The compiler plugin's FIR checker reads a rule's body as a call tree of this DSL.
 */
public sealed interface Rule

internal data class Literal(val text: String) : Rule
internal data class CharIn(val range: CharRange) : Rule
internal data object AnyChar : Rule
internal data object EndOfInput : Rule
internal data class Sequence(val first: Rule, val second: Rule) : Rule
internal data class Choice(val first: Rule, val second: Rule) : Rule
internal data class Repeat(val body: Rule, val min: Int, val max: Int?) : Rule
internal data class Lookahead(val body: Rule, val negated: Boolean) : Rule

/**
 * A rule call deferred until matching needs it.
 *
 * Calling a rule function builds its tree right away, so when rules recurse into each other,
 * just calling one would keep building forever. The compiler plugin rewrites the rule calls
 * in a rule's body into [ruleRef], deferring the expansion until matching reaches it.
 *
 * Not a data class, so that comparing or printing it does not expand the rule through [body].
 */
internal class RuleRef(val name: String, body: () -> Rule) : Rule {
    // Once expanded, reuse it within this reference, so a rule called many times from inside `many` is not rebuilt every time
    val resolved: Rule by lazy(body)

    override fun toString(): String = "RuleRef($name)"
}

// ---- Characters and strings ----

/** Matches the character [c]. */
public fun lit(c: Char): Rule = Literal(c.toString())

/** Matches the string [s]. */
public fun lit(s: String): Rule = Literal(s)

/** Matches one character in [range]. */
public fun charIn(range: CharRange): Rule {
    // A reversed range matches no character. Same as the plugin's EMPTY_CHAR_RANGE
    require(!range.isEmpty()) { "The range $range is empty, so it never matches anything." }
    return CharIn(range)
}

/** Matches any one character. */
public fun anyChar(): Rule = AnyChar

/** Matches the end of the input. Consumes nothing. */
public fun eof(): Rule = EndOfInput

// ---- Combinators ----

/** Sequence: `a + b` */
public operator fun Rule.plus(other: Rule): Rule = Sequence(this, other)

/** Ordered choice: `a or b` (tries `a` first; if it succeeds, `b` is not tried) */
public infix fun Rule.or(other: Rule): Rule = Choice(this, other)

/** Zero or more repetitions */
public fun many(body: Rule): Rule = Repeat(body, min = 0, max = null)

/** One or more repetitions */
public fun some(body: Rule): Rule = Repeat(body, min = 1, max = null)

/** Optional */
public fun opt(body: Rule): Rule = Repeat(body, min = 0, max = 1)

// The checks on counts and ranges use the same criteria as the compiler plugin's checker (for literals).
// They are checked here too, for trees built without the plugin and for computed values

/** Exactly [count] repetitions: `digit() * 4` */
public operator fun Rule.times(count: Int): Rule {
    require(count >= 1) { "A repeat count must be positive, but was $count." }
    return Repeat(this, min = count, max = count)
}

/** Repeats a number of times within [count]: `digit() * (2..4)` */
public operator fun Rule.times(count: IntRange): Rule {
    require(count.first >= 0 && count.last >= count.first && count.last >= 1) {
        "A repeat range must be non-negative, non-empty and allow at least one repetition, but was $count."
    }
    return Repeat(this, min = count.first, max = count.last)
}

// ---- Lookahead (consumes no input) ----

/**
 * Positive lookahead. Only checks that the input from here matches [body].
 *
 * `ahead(lit("https://")) + Uri.uri()` means "the `Uri`s that start with `https://`".
 * The second half is the original format itself, so the result is always a subset of the original format.
 */
public fun ahead(body: Rule): Rule = Lookahead(body, negated = false)

/** Negative lookahead. Only checks that the input from here does *not* match [body]. */
public fun notAhead(body: Rule): Rule = Lookahead(body, negated = true)
