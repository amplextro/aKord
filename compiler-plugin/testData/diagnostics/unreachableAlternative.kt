// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Ruleset
object Dead {
    // The earlier string is a prefix of the later one
    fun prefix(): Rule = lit("a") or <!UNREACHABLE_ALTERNATIVE!>lit("ab")<!>

    // Even when the later one is written as a sequence, it is dead if it starts with the earlier one
    fun prefixSequence(): Rule = lit("ab") or <!UNREACHABLE_ALTERNATIVE!>lit('a') + lit('b') + many(lit('c'))<!>

    // The earlier one never fails
    fun optional(): Rule = opt(lit('x')) or <!UNREACHABLE_ALTERNATIVE!>lit('y')<!>

    fun repeated(): Rule = many(lit('x')) or <!UNREACHABLE_ALTERNATIVE!>lit('y')<!>

    // The earlier range covers the first character of the later one
    fun range(): Rule = charIn('a'..'z') or <!UNREACHABLE_ALTERNATIVE!>lit("xy")<!>

    fun any(): Rule = anyChar() or <!UNREACHABLE_ALTERNATIVE!>charIn('0'..'9')<!>

    // Looks through rule calls
    fun viaRule(): Rule = digit() or <!UNREACHABLE_ALTERNATIVE!>lit('5') + lit('0')<!>

    // Three or more alternatives are checked in order, regardless of how they are parenthesized
    fun chain(): Rule = (lit('a') or lit('b')) or <!UNREACHABLE_ALTERNATIVE!>lit('a')<!>

    fun nested(): Rule = lit('a') or (lit('b') or <!UNREACHABLE_ALTERNATIVE!>lit("ab")<!>)

    fun digit(): Rule = charIn('0'..'9')
}

// Cases that must not warn
@Ruleset
object Alive {
    // If the longer one comes first, both are used
    fun longestFirst(): Rule = lit("ab") or lit('a')

    // Can match empty, but can also fail
    fun lookahead(): Rule = ahead(lit('x')) or lit('y')

    fun end(): Rule = eof() or lit('a')

    // The ranges only partly overlap
    fun overlap(): Rule = charIn('a'..'m') or charIn('k'..'z')

    // Same start, but the earlier one does not cover all of the later one
    fun sameHead(): Rule = lit('a') + lit('b') or lit('a') + lit('c')

    // Not checked when the earlier one is not a plain sequence (it contains a choice or repetition)
    fun notExact(): Rule = (lit('a') or lit('b')) + lit('c') or lit("ac")
}
