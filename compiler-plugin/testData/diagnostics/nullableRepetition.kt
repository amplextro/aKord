// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
object Loops {
    @Start
    fun start(): Rule = many(<!NULLABLE_REPETITION!>opt(lit('a'))<!>) + some(<!NULLABLE_REPETITION!>spaces()<!>) + many(<!NULLABLE_REPETITION!>lit("")<!>) + fine()

    fun spaces(): Rule = many(lit(' '))

    // こっちは必ず1文字以上消費するので OK
    fun fine(): Rule = many(lit('a') + spaces())
}
