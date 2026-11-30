// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// Rule を返す関数はアノテーションなしで規則になる
@Grammar
object Detected {
    @Start
    fun start(): Rule = digit() + letter()

    // 戻り値の型を省略しても、推論結果が Rule なら規則
    fun digit() = charIn('0'..'9')

    private fun letter(): Rule = charIn('a'..'z')

    // 届かなければ警告も出る
    fun <!UNREACHABLE_RULE!>unused<!>(): Rule = lit('u')

    // Rule を返さない関数は規則ではないので、何を書いてもいい
    fun describe(): String {
        val name = "detected"
        return name
    }
}

@Grammar
object WrongStart {
    @Start
    fun <!INVALID_RULE_DECLARATION!>start<!>(): String = "not a rule"
}

// 規則になったので、外からは呼べない
fun outside() = <!INACCESSIBLE_RULE!>Detected.digit()<!>
