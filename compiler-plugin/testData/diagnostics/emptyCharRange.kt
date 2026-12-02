// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Ruleset
object Ranges {
    // A range written in the wrong direction matches no character
    fun reversed(): Rule = charIn(<!EMPTY_CHAR_RANGE!>'9'..'0'<!>)

    // A range of a single character is not empty
    fun single(): Rule = charIn('a'..'a')
}
