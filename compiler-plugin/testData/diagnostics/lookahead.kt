// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
object Identifier {
    @Start
    fun identifier(): Rule = notAhead(keyword()) + some(letter())

    fun keyword(): Rule = (lit("if") or lit("else")) + notAhead(letter())

    fun letter(): Rule = charIn('a'..'z')
}

// Lookahead consumes nothing, so it can cause left recursion or infinite loops
@Grammar
object Stuck {
    @Start
    fun start(): Rule = ahead(<!LEFT_RECURSION!>start()<!>) + lit('x') + many(<!NULLABLE_REPETITION!>notAhead(lit('y'))<!>) + many(<!NULLABLE_REPETITION!>eof()<!>)
}
