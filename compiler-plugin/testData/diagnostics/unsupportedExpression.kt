// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

fun helper(): Rule = lit('h')

val flag = true
val text = "abc"
val digits = '0'..'9'
val zero = '0'

@Grammar
object NotDsl {
    @Start
    fun start(): Rule = conditional() + viaHelper() + nonLiteral() + nonLiteralRange()

    fun conditional(): Rule = lit('a') + <!UNSUPPORTED_GRAMMAR_EXPRESSION!>if (flag) lit('b') else lit('c')<!>

    // 文法の外の関数は Rule を返していても規則ではない
    fun viaHelper(): Rule = <!UNSUPPORTED_GRAMMAR_EXPRESSION!>helper()<!> or lit('v')

    fun nonLiteral(): Rule = lit(<!NON_LITERAL_ARGUMENT!>text<!>) + lit("ok")

    // charIn の範囲も、両端ともリテラルの `'a'..'z'` に限る
    fun nonLiteralRange(): Rule = charIn(<!NON_LITERAL_ARGUMENT!>digits<!>) + charIn(<!NON_LITERAL_ARGUMENT!>zero..'9'<!>) + charIn('a'..'z')

    fun <!INVALID_RULE_DECLARATION!>withParameter<!>(n: Int): Rule = lit('p')

    fun <!INVALID_RULE_DECLARATION!>withStatements<!>(): Rule {
        val x = lit('x')
        return x
    }
}
