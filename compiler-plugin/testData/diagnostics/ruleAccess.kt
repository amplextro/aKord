// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
object Inner {
    @Start
    fun start(): Rule = part() + part()

    fun part(): Rule = lit('p')
}

@Grammar
object Outer {
    // @Start は外から使えるが、それ以外の規則は使えない
    @Start
    fun start(): Rule = Inner.start() + <!INACCESSIBLE_RULE!>Inner.part()<!>
}

// 文法の外の普通のコードからでも同じ
fun allowed(): Rule = Inner.start()
fun forbidden(): Rule = <!INACCESSIBLE_RULE!>Inner.part()<!>

@Ruleset
object Shared {
    fun visible(): Rule = hidden()

    private fun hidden(): Rule = lit('h')
}

@Grammar
object UsesShared {
    // @Ruleset の規則は Kotlin の可視性にそのまま従う（private はコンパイラ本体がエラーにする）
    @Start
    fun start(): Rule = Shared.visible() + Shared.<!INVISIBLE_REFERENCE!>hidden<!>()
}
