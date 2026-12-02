// On the path that records captures (matchEntire) too, acceptance agrees with the interpreter
import io.github.amplextro.akord.*

@Grammar
object Rollback {
    @Start
    fun start(): Rule = word() + lit('!') or word() + lit('?') or many(lit('a') + opt(word()))

    fun word(): Rule = some(charIn('a'..'b'))

    interface Match {
        val word: List<String>
    }
}

@Grammar
object Nest {
    @Start
    fun group(): Rule = lit('(') + many(group() or atom()) + lit(')')

    fun atom(): Rule = ahead(lit('x')) + lit('x')

    interface Match {
        val group: List<String>
        val atom: List<String>
    }
}

fun box(): String = allOk(
    differential("Rollback", "ab!?x", 6, { Rollback.matchEntire(it) != null }, { Rollback.start().matches(it) }),
    differential("Nest", "()x", 8, { Nest.matchEntire(it) != null }, { Nest.group().matches(it) }),
)
