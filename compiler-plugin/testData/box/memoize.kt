// A grammar that takes exponential time without memoization, and pushing captures again from memoized results
import io.github.amplextro.akord.*

// The first alternative uses expr to the end and then fails on 'a', and the second alternative redoes expr at the same position.
// Without memoization the work doubles with each nesting level, and 200 levels never finish
@Grammar
object Nested {
    @Start
    fun start(): Rule = expr()

    @Memoize
    fun expr(): Rule = lit('(') + expr() + lit(')') + lit('a') or lit('(') + expr() + lit(')') + lit('b') or lit('x')
}

// Memoizes the whole grammar. The second alternative uses the memoized result for item, and the word records inside are pushed again
@Grammar(memoize = true)
object Replay {
    @Start
    fun start(): Rule = item() + lit('!') or item() + lit('?')

    fun item(): Rule = word() + many(lit(',') + word())
    fun word(): Rule = some(charIn('a'..'z'))

    interface Match {
        val item: String
        val word: List<String>
    }
}

private fun expect(name: String, actual: Any?, expected: Any?): String? =
    if (actual == expected) null else "$name: expected $expected but was $actual"

fun box(): String {
    val depth = 200
    val deep = "(".repeat(depth) + "x" + ")b".repeat(depth)
    val replay = Replay.matchEntire("ab,cd?") ?: return "Replay should match"
    val problems = listOfNotNull(
        expect("deep", Nested.matches(deep), true),
        expect("deep mismatch", Nested.matches(deep.dropLast(1) + "c"), false),
        expect("item", replay.item, "ab,cd"),
        expect("word", replay.word, listOf("ab", "cd")),
        expect("first alternative", Replay.matchEntire("ab!")?.word, listOf("ab")),
    )
    return problems.joinToString("\n").ifEmpty { "OK" }
}
