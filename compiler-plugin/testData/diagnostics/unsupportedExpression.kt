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

    // A function outside the grammar is not a rule, even if it returns Rule
    fun viaHelper(): Rule = <!UNSUPPORTED_GRAMMAR_EXPRESSION!>helper()<!> or lit('v')

    fun nonLiteral(): Rule = lit(<!NON_LITERAL_ARGUMENT!>text<!>) + lit("ok")

    // charIn ranges are also limited to the form `'a'..'z'`, with literals at both ends
    fun nonLiteralRange(): Rule = charIn(<!NON_LITERAL_ARGUMENT!>digits<!>) + charIn(<!NON_LITERAL_ARGUMENT!>zero..'9'<!>) + charIn('a'..'z')

    fun <!INVALID_RULE_DECLARATION!>withParameter<!>(n: Int): Rule = lit('p')

    // The generated code calls rules from places that cannot suspend
    suspend fun <!INVALID_RULE_DECLARATION!>suspending<!>(): Rule = lit('s') + suspendingToo()

    suspend fun <!INVALID_RULE_DECLARATION!>suspendingToo<!>(): Rule = lit('t')

    fun <!INVALID_RULE_DECLARATION!>withStatements<!>(): Rule {
        val x = lit('x')
        return x
    }
}
