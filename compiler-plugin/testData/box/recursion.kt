// Rules that call themselves, and rules that recurse across objects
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
    // Calls itself directly. Also deferred when another grammar embeds a @Grammar's @Start
    @Start
    fun list(): Rule = lit('[') + opt(item() + many(lit(',') + item())) + lit(']')

    fun item(): Rule = Parens.balanced() + opt(list())
}

fun box(): String {
    val cases = listOf(
        Triple("Parens", Parens::matches, listOf("", "()", "(())()", "(()(()))") to listOf("(", ")(", "(()")),
        // item can match empty, so "[,]" is accepted too
        Triple("Nested", Nested::matches, listOf("[]", "[()]", "[[]]", "[,]", "[(),[[()]]]") to listOf("[", "[[]", "[)]", "[]]")),
    )
    for ((name, matches, inputs) in cases) {
        val (accepted, rejected) = inputs
        accepted.firstOrNull { !matches(it) }?.let { return "$name should match: \"$it\"" }
        rejected.firstOrNull { matches(it) }?.let { return "$name should not match: \"$it\"" }
    }
    return "OK"
}
