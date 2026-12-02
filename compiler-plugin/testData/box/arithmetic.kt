// A grammar whose rules recurse into each other, matched by the generated matches
import io.github.amplextro.akord.*

@Grammar
object Arithmetic {
    @Start
    fun expr(): Rule = term() + many((lit('+') or lit('-')) + term())

    fun term(): Rule = factor() + many((lit('*') or lit('/')) + factor())

    // Recurses through factor -> expr -> term -> factor. Without the rewrite this overflows the stack here
    fun factor(): Rule = number() or lit('(') + expr() + lit(')')

    fun number(): Rule = some(charIn('0'..'9'))
}

fun box(): String {
    val accepted = listOf("1", "42", "1+2*3", "(1+2)*3", "((4))", "10/(2-3)")
    val rejected = listOf("", "1+", "(1", "1)", "()", "+1", "1 + 2")
    accepted.firstOrNull { !Arithmetic.matches(it) }?.let { return "should match: \"$it\"" }
    rejected.firstOrNull { Arithmetic.matches(it) }?.let { return "should not match: \"$it\"" }
    return "OK"
}
