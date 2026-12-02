// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Ruleset
object Parts {
    @Memoize
    fun word(): Rule = some(charIn('a'..'z'))

    // Cannot be put on a function that is not a rule
    <!MEMOIZE_ON_NON_RULE!>@Memoize<!>
    fun helper(): Int = 1
}

@Grammar(memoize = true)
object All {
    @Start
    fun start(): Rule = item()

    // Inside memoize = true, adding it has no effect
    <!REDUNDANT_MEMOIZE!>@Memoize<!>
    fun item(): Rule = Parts.word()
}

<!MEMOIZE_ON_NON_RULE!>@Memoize<!>
fun outside(): Rule = lit('a')
