// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// object をまたいだ左再帰。それぞれ自分の側の呼び出しに印がつく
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

// 閉路は Loop の中で閉じているので、こっちには何も出ない（Loop 側で報告される）
@Grammar
object UsesLoop {
    @Start
    fun start(): Rule = Loop.a()
}
