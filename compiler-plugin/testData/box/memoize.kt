// 覚えておかないと指数時間になる文法と、覚えた結果からキャプチャを積み直すこと
import io.github.amplextro.akord.*

// 前の選択肢が expr を最後まで使ってから 'a' で失敗し、後ろの選択肢が同じ位置で expr をやり直す。
// 覚えておかないと入れ子 1 段ごとに倍になり、200 段では終わらない
@Grammar
object Nested {
    @Start
    fun start(): Rule = expr()

    @Memoize
    fun expr(): Rule = lit('(') + expr() + lit(')') + lit('a') or lit('(') + expr() + lit(')') + lit('b') or lit('x')
}

// 文法全体を覚える。後ろの選択肢で item を覚えた結果が使われ、中の word の記録も積み直される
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
