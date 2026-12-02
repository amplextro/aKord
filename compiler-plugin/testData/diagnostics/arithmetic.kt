// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// No errors are reported
@Grammar
object Arithmetic {
    @Start
    fun expr(): Rule = term() + many((lit('+') or lit('-')) + term())

    fun term(): Rule = factor() + many((lit('*') or lit('/')) + factor())

    fun factor(): Rule = number() or lit('(') + expr() + lit(')')

    fun number(): Rule = some(charIn('0'..'9'))
}
