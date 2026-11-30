// 自分自身を呼ぶ規則、別の object とまたいで再帰する規則
import io.github.amplextro.akord.*

@Grammar
object Parens {
    // balanced -> group -> balanced
    @Start
    fun balanced(): Rule = many(group())

    fun group(): Rule = lit('(') + balanced() + lit(')')
}

@Grammar
object Nested {
    // 自分自身を直接呼ぶ。@Grammar の @Start を別の文法から埋め込むときも遅延される
    @Start
    fun list(): Rule = lit('[') + opt(item() + many(lit(',') + item())) + lit(']')

    fun item(): Rule = Parens.balanced() + opt(list())
}

fun box(): String {
    val cases = listOf(
        Triple("Parens", Parens::matches, listOf("", "()", "(())()", "(()(()))") to listOf("(", ")(", "(()")),
        // item は空にもマッチするので "[,]" も受理される
        Triple("Nested", Nested::matches, listOf("[]", "[()]", "[[]]", "[,]", "[(),[[()]]]") to listOf("[", "[[]", "[)]", "[]]")),
    )
    for ((name, matches, inputs) in cases) {
        val (accepted, rejected) = inputs
        accepted.firstOrNull { !matches(it) }?.let { return "$name should match: \"$it\"" }
        rejected.firstOrNull { matches(it) }?.let { return "$name should not match: \"$it\"" }
    }
    return "OK"
}
