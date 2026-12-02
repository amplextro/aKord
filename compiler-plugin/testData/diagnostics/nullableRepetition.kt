// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
object Loops {
    @Start
    fun start(): Rule = many(<!NULLABLE_REPETITION!>opt(lit('a'))<!>) + some(<!NULLABLE_REPETITION!>spaces()<!>) + many(<!NULLABLE_REPETITION!>lit("")<!>) + fine()

    fun spaces(): Rule = many(lit(' '))

    // This one always consumes at least one character, so it is OK
    fun fine(): Rule = many(lit('a') + spaces())
}
