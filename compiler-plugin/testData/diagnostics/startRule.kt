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
