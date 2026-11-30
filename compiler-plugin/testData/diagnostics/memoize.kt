// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Ruleset
object Parts {
    @Memoize
    fun word(): Rule = some(charIn('a'..'z'))

    // 規則でない関数には付けられない
    <!MEMOIZE_ON_NON_RULE!>@Memoize<!>
    fun helper(): Int = 1
}

@Grammar(memoize = true)
object All {
    @Start
    fun start(): Rule = item()

    // memoize = true の中では付けても意味がない
    <!REDUNDANT_MEMOIZE!>@Memoize<!>
    fun item(): Rule = Parts.word()
}

<!MEMOIZE_ON_NON_RULE!>@Memoize<!>
fun outside(): Rule = lit('a')
