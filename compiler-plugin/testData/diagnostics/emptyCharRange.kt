// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Ruleset
object Ranges {
    // 向きを間違えた範囲はどの文字にもマッチしない
    fun reversed(): Rule = charIn(<!EMPTY_CHAR_RANGE!>'9'..'0'<!>)

    // 1 文字だけの範囲は空ではない
    fun single(): Rule = charIn('a'..'a')
}
