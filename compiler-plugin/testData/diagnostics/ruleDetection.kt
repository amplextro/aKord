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

    // Rule? is not Rule: a function that may return no rule is an ordinary function too
    fun byName(name: String): Rule? = if (name == "digit") digit() else null
}

@Grammar
object WrongStart {
    @Start
    fun <!INVALID_RULE_DECLARATION!>start<!>(): String = "not a rule"
}

// It is a rule, so it cannot be called from outside
fun outside() = <!INACCESSIBLE_RULE!>Detected.digit()<!>

// It is not a rule, so it can
fun lookup() = Detected.byName("digit")

interface Described {
    fun describe(): Rule = lit("x")
}

interface Shared {
    fun space(): Rule
}

object SharedImpl : Shared {
    override fun space(): Rule = lit(' ')
}

// Only the functions written in the object are rules. Inherited and delegated members are not, even when they return Rule:
// they are not reported as unused, and they cannot be used in a rule body
@Grammar
object Inherits : Described, Shared by SharedImpl {
    @Start
    fun start(): Rule = lit('a') + inherited() + delegated()

    fun inherited(): Rule = <!UNSUPPORTED_GRAMMAR_EXPRESSION!>describe()<!>
    fun delegated(): Rule = <!UNSUPPORTED_GRAMMAR_EXPRESSION!>space()<!>
}

fun inheritedFromOutside() = Inherits.describe()
fun delegatedFromOutside() = Inherits.space()
