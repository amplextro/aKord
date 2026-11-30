// RUN_PIPELINE_TILL: FRONTEND
// README の「コンパイラが報告する間違い」の例。README を直したらこちらも合わせる
import io.github.amplextro.akord.*

@Ruleset
object Examples {
    fun expr(): Rule = <!LEFT_RECURSION!>expr()<!> + lit('+') + term() or term()
    fun term(): Rule = some(charIn('0'..'9'))

    fun list(): Rule = many(<!NULLABLE_REPETITION!>opt(item())<!>)
    fun item(): Rule = lit('x')
}

@Grammar
object Version {
    @Start
    fun version(): Rule = major() + lit('.') + minor()

    fun major(): Rule = number()
    fun minor(): Rule = number()
    fun number(): Rule = some(charIn('0'..'9'))

    interface Match {
        val number: <!CAPTURE_TYPE_TOO_NARROW!>String<!>
    }
}
