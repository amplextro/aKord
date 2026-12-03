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

@Grammar
object Pair {
    @Start
    fun pair(): Rule = key() + lit('=') + value()

    fun key(): Rule = some(charIn('a'..'z'))
    fun value(): Rule = many(charIn('a'..'z'))

    interface Match {
        val key: String
        val value: String
    }
}

// The second alternative pushes the record of mark before it uses the memoized result for pairs, so the records of pairs
// land somewhere else than where they were memoized. Each entry must still find its own key and value
@Grammar(memoize = true)
object ReplayNested {
    @Start
    fun start(): Rule = pairs() + lit('!') or mark() + pairs() + lit('?')

    fun mark(): Rule = ahead(Pair.pair())
    fun pairs(): Rule = entry() + many(lit(',') + entry())
    fun entry(): Rule = Pair.pair()

    interface Match {
        val mark: String?
        val entry: List<Pair.Match>
    }
}

// A recursive rule, memoized at every position. The result of each level refers to the result of the level inside it instead of
// holding its records again, and the second alternative gets the whole list from the memo as one result. When the matching is
// finished they all come out as records, in order, and each `list` still has the rest of the list inside it
@Grammar(memoize = true)
object Chain {
    @Start
    fun start(): Rule = list() + lit('!') or list() + lit('?')

    fun list(): Rule = item() + opt(lit(',') + list())
    fun item(): Rule = some(charIn('a'..'z'))

    interface Match {
        val list: List<String>
        val item: List<String>
    }
}

private fun expect(name: String, actual: Any?, expected: Any?): String? =
    if (actual == expected) null else "$name: expected $expected but was $actual"

fun box(): String {
    val depth = 200
    val deep = "(".repeat(depth) + "x" + ")b".repeat(depth)
    val replay = Replay.matchEntire("ab,cd?") ?: return "Replay should match"
    val items = (1..500).map { "item".take(1 + it % 4) }
    val chain = Chain.matchEntire(items.joinToString(",") + "?") ?: return "Chain should match"
    val problems = listOfNotNull(
        expect("deep", Nested.matches(deep), true),
        expect("deep mismatch", Nested.matches(deep.dropLast(1) + "c"), false),
        expect("item", replay.item, "ab,cd"),
        expect("word", replay.word, listOf("ab", "cd")),
        expect("first alternative", Replay.matchEntire("ab!")?.word, listOf("ab")),
        expect("nested", ReplayNested.matchEntire("a=,b=c?")?.entry?.map { it.key to it.value }, listOf("a" to "", "b" to "c")),
        expect("nested mark", ReplayNested.matchEntire("a=,b=c?")?.mark, ""),
        expect("nested first alternative", ReplayNested.matchEntire("a=b!")?.entry?.map { it.key to it.value }, listOf("a" to "b")),
        expect("chain items", chain.item, items),
        expect("chain lists", chain.list, items.indices.map { items.drop(it).joinToString(",") }),
        expect("chain first alternative", Chain.matchEntire("a,b!")?.list, listOf("a,b", "b")),
    )
    return problems.joinToString("\n").ifEmpty { "OK" }
}
