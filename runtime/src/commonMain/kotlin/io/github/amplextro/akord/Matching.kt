package io.github.amplextro.akord

/**
 * Returns whether the whole of [input] matches this expression.
 *
 * Like `Regex.matches`, it matches the entire input, not just a prefix.
 */
public fun Rule.matches(input: CharSequence): Boolean = Interpreter(input).match(this, 0) == input.length

/**
 * Tries this expression on [input] from [pos]. Returns the position where it stopped consuming on success, or -1 on failure.
 *
 * Generated matcher functions use this to match rules from another module (a compiled library).
 * They normally call the library's matcher function directly, but when it is missing or has a different signature (compiled with an
 * older aKord),
 * only that rule is matched by the interpreter.
 */
@AkordInternalApi
public fun Rule.matchAt(input: CharSequence, pos: Int): Int = Interpreter(input).match(this, pos)

/**
 * A naive recursive-descent matcher that interprets the [Rule] tree as is.
 *
 * Following PEG semantics, a choice tries alternatives in order and takes the first that succeeds, and repetition is greedy and never
 * gives back.
 * So every expression only needs to return a single "how far it consumed", and backtracking happens only inside choices and lookaheads.
 * Results are not memoized (this is not packrat), so a grammar where failing choices pile up can take exponential time in the input length.
 */
private class Interpreter(private val input: CharSequence) {

    /** Tries [rule] from [pos]. Returns the position where it stopped consuming on success, or [FAIL] on failure. */
    fun match(rule: Rule, pos: Int): Int = when (rule) {
        is Literal -> if (input.startsWith(rule.text, pos)) pos + rule.text.length else FAIL
        is CharIn -> if (pos < input.length && input[pos] in rule.range) pos + 1 else FAIL
        AnyChar -> if (pos < input.length) pos + 1 else FAIL
        EndOfInput -> if (pos == input.length) pos else FAIL
        is Sequence -> match(rule.first, pos).let { if (it == FAIL) FAIL else match(rule.second, it) }
        is Choice -> match(rule.first, pos).let { if (it == FAIL) match(rule.second, pos) else it }
        is Repeat -> repeat(rule, pos)
        is Lookahead -> {
            val matched = match(rule.body, pos) != FAIL
            if (matched != rule.negated) pos else FAIL
        }
        is RuleRef -> match(rule.resolved, pos)
    }

    private fun repeat(rule: Repeat, start: Int): Int {
        var pos = start
        var count = 0
        while (rule.max == null || count < rule.max) {
            val next = match(rule.body, pos)
            if (next == FAIL) break
            count++
            // The checker rejects repeating an expression that matches the empty string (NULLABLE_REPETITION),
            // but a tree built without the plugin must not loop forever either
            if (next == pos) {
                count = maxOf(count, rule.min)
                break
            }
            pos = next
        }
        return if (count >= rule.min) pos else FAIL
    }

    private companion object {
        const val FAIL = -1
    }
}
