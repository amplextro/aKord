// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
<!MISSING_START_RULE!>object NoStart<!> {
    fun a(): Rule = lit('a')
}

@Grammar
object TwoStarts {
    @Start
    fun <!MULTIPLE_START_RULES!>a<!>(): Rule = lit('a')

    @Start
    fun <!MULTIPLE_START_RULES!>b<!>(): Rule = lit('b')
}

// Without @Grammar the object is not a grammar and gets no matches(). The forgotten annotation is pointed out at @Start
object Forgotten {
    <!START_OUTSIDE_GRAMMAR!>@Start<!>
    fun start(): Rule = lit('a')
}

<!START_OUTSIDE_GRAMMAR!>@Start<!>
fun topLevel(): Rule = lit('a')
