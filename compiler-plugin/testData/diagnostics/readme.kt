// RUN_PIPELINE_TILL: FRONTEND
// The README's example of mistakes reported by the compiler. Keep this in sync when changing the README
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
