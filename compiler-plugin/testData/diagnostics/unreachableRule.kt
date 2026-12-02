// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
object Unreachable {
    @Start
    fun start(): Rule = used()

    fun used(): Rule = lit('u')

    // Even if they call each other, they are unused if not reachable from the start rule
    fun <!UNREACHABLE_RULE!>unused<!>(): Rule = lit('x') + alsoUnused()

    fun <!UNREACHABLE_RULE!>alsoUnused<!>(): Rule = lit('y') + opt(unused())
}
