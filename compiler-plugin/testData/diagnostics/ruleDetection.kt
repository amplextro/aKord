// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// A function returning Rule is a rule without any annotation
@Grammar
object Detected {
    @Start
    fun start(): Rule = digit() + letter()

    // Even with the return type omitted, it is a rule if the inferred type is Rule
    fun digit() = charIn('0'..'9')

    private fun letter(): Rule = charIn('a'..'z')

    // It is also warned about if unreachable
    fun <!UNREACHABLE_RULE!>unused<!>(): Rule = lit('u')

    // A function that does not return Rule is not a rule, so anything can be written
    fun describe(): String {
        val name = "detected"
        return name
    }
}

@Grammar
object WrongStart {
    @Start
    fun <!INVALID_RULE_DECLARATION!>start<!>(): String = "not a rule"
}

// It is a rule, so it cannot be called from outside
fun outside() = <!INACCESSIBLE_RULE!>Detected.digit()<!>
