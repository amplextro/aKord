// 規則同士が再帰する文法を、生成された matches で判定する
import io.github.amplextro.akord.*

@Grammar
object Arithmetic {
    @Start
    fun expr(): Rule = term() + many((lit('+') or lit('-')) + term())

    fun term(): Rule = factor() + many((lit('*') or lit('/')) + factor())

    // factor -> expr -> term -> factor と再帰している。書き換えがないとここでスタックオーバーフローする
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
