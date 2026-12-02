// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// Left recursion across objects. Each object gets the mark on its own calls
@Grammar
object Ping {
    @Start
    fun ping(): Rule = <!LEFT_RECURSION!>Pong.pong()<!> + lit('!')
}

@Grammar
object Pong {
    @Start
    fun pong(): Rule = opt(lit('?')) + <!LEFT_RECURSION!>Ping.ping()<!>
}

@Ruleset
object Loop {
    fun a(): Rule = <!LEFT_RECURSION!>b()<!> or lit('a')

    fun b(): Rule = <!LEFT_RECURSION!>a()<!> + lit('b')
}

// The cycle closes inside Loop, so nothing is reported here (it is reported in Loop)
@Grammar
object UsesLoop {
    @Start
    fun start(): Rule = Loop.a()
}
