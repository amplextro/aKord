// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
object Identifier {
    @Start
    fun identifier(): Rule = notAhead(keyword()) + some(letter())

    fun keyword(): Rule = (lit("if") or lit("else")) + notAhead(letter())

    fun letter(): Rule = charIn('a'..'z')
}

// 先読みは何も消費しないので、左再帰や無限ループの原因になる
@Grammar
object Stuck {
    @Start
    fun start(): Rule = ahead(<!LEFT_RECURSION!>start()<!>) + lit('x') + many(<!NULLABLE_REPETITION!>notAhead(lit('y'))<!>) + many(<!NULLABLE_REPETITION!>eof()<!>)
}
