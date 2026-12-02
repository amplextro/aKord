// For each DSL construct, compares the results of generated code and the interpreter
import io.github.amplextro.akord.*

@Grammar
object Literals {
    @Start
    fun start(): Rule = lit("ab") or lit('a') + lit("cb")
}

// Both ends of a range and just outside them
@Grammar
object Ranges {
    @Start
    fun start(): Rule = some(charIn('b'..'d')) + opt(anyChar())
}

@Grammar
object Repeats {
    @Start
    fun start(): Rule = lit('a') * 2 + lit('b') * (1..3) + many(lit('c')) + opt(lit('a'))
}

// `..<` excludes the end: 'a' 1 to 2 times, 'b' 0 to 1 times
@Grammar
object RepeatsUntil {
    @Start
    fun start(): Rule = lit('a') * (1..<3) + lit('b') * (0..<2)
}

// A repetition whose body matches empty. Goes through the branch that stops when nothing was consumed (the checker only rejects many / some)
@Grammar
object NullableBody {
    @Start
    fun start(): Rule = opt(lit('a')) * (2..3) + opt(opt(lit('b'))) + lit('c') * (0..2)
}

// Repetition is greedy and does not give back: the left side matches no input
@Grammar
object Greedy {
    @Start
    fun start(): Rule = many(lit('a')) + lit('a') or some(lit('a')) + lit('b')
}

// Choice tries in order: for "abc", lit('a') succeeds first and matching stops at lit('b'), so it does not match
@Grammar
object Ordered {
    @Start
    fun start(): Rule = (lit('a') or lit("ab")) + lit('c') or lit("ba")
}

@Grammar
object Lookaheads {
    @Start
    fun start(): Rule = ahead(lit("ab")) + anyChar() + anyChar() + many(notAhead(lit('a')) + anyChar()) + opt(lit('a') + eof())
}

// eof can also be used before the end of the whole match: after an "a" that is not at the end, more input is required
@Grammar
object EndOfInput {
    @Start
    fun start(): Rule = some(lit('a') + (eof() or lit('b')))
}

fun box(): String = allOk(
    differential("Literals", "abcx", 5, Literals::matches, { Literals.start().matches(it) }),
    differential("Ranges", "abdex", 4, Ranges::matches, { Ranges.start().matches(it) }),
    differential("Repeats", "abcx", 7, Repeats::matches, { Repeats.start().matches(it) }),
    differential("RepeatsUntil", "abx", 5, RepeatsUntil::matches, { RepeatsUntil.start().matches(it) }),
    differential("NullableBody", "abcx", 6, NullableBody::matches, { NullableBody.start().matches(it) }),
    differential("Greedy", "abx", 6, Greedy::matches, { Greedy.start().matches(it) }),
    differential("Ordered", "abcx", 5, Ordered::matches, { Ordered.start().matches(it) }),
    differential("Lookaheads", "abcx", 6, Lookaheads::matches, { Lookaheads.start().matches(it) }),
    differential("EndOfInput", "abx", 7, EndOfInput::matches, { EndOfInput.start().matches(it) }),
)
