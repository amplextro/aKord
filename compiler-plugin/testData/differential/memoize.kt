// With memoization, results agree with the non-memoizing interpreter. The same holds on the path that records captures (matchEntire)
import io.github.amplextro.akord.*

@Grammar(memoize = true)
object Arithmetic {
    @Start
    fun expr(): Rule = term() + many((lit('+') or lit('-')) + term())

    fun term(): Rule = factor() + many(lit('*') + factor())
    fun factor(): Rule = number() or lit('(') + expr() + lit(')')
    fun number(): Rule = some(charIn('0'..'9'))
}

@Grammar
object Partial {
    @Start
    fun start(): Rule = group() + lit('a') or group() + lit('b') or ahead(group()) + group() + eof()

    @Memoize
    fun group(): Rule = lit('(') + many(group() or word()) + lit(')')

    fun word(): Rule = some(charIn('x'..'y'))

    interface Match {
        val group: List<String>
        val word: List<String>
    }
}

fun box(): String = allOk(
    differential("Arithmetic", "1+*()x", 7, Arithmetic::matches, { Arithmetic.expr().matches(it) }),
    differential("Partial", "()xab", 7, Partial::matches, { Partial.start().matches(it) }),
    differential("Partial.matchEntire", "()xab", 7, { Partial.matchEntire(it) != null }, { Partial.start().matches(it) }),
)
