// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
object Unreachable {
    @Start
    fun start(): Rule = used()

    fun used(): Rule = lit('u')

    // お互いを呼び合っていても、入口から届かなければ使われていない
    fun <!UNREACHABLE_RULE!>unused<!>(): Rule = lit('x') + alsoUnused()

    fun <!UNREACHABLE_RULE!>alsoUnused<!>(): Rule = lit('y') + opt(unused())
}
