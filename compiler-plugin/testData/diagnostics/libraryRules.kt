// RUN_PIPELINE_TILL: FRONTEND
// MODULE: lib
// FILE: lib.kt
package lib

import io.github.amplextro.akord.*

// コンパイル済みライブラリになる。規則の本体は利用側から読めず、プラグインが付けた @AkordRuleInfo の性質だけが渡る
@Ruleset
object Lib {
    fun digit(): Rule = charIn('0'..'9')
    fun maybe(): Rule = opt(lit('a'))
    fun anything(): Rule = many(anyChar())
}

@Grammar
object Word {
    @Start
    fun word(): Rule = some(charIn('a'..'z'))

    interface Match {
        val word: String
    }
}

// MODULE: main(lib)
// FILE: main.kt
import io.github.amplextro.akord.*
import lib.Lib
import lib.Word

@Ruleset
object Uses {
    // ライブラリの規則が空にマッチしうることが分かるので、その後ろの呼び出しも左再帰になる
    fun expr(): Rule = Lib.maybe() + <!LEFT_RECURSION!>expr()<!> + lit('x') or lit('y')

    fun repeated(): Rule = many(<!NULLABLE_REPETITION!>Lib.maybe()<!>)

    // ライブラリの規則が失敗しないことも分かる
    fun dead(): Rule = Lib.anything() or <!UNREACHABLE_ALTERNATIVE!>lit('x')<!>

    // 中身の文字までは渡らないので、範囲の包含は判定できない（同じモジュールなら警告が出る形）
    fun opaque(): Rule = Lib.digit() or lit('5')
}

@Grammar
object Sentence {
    @Start
    fun sentence(): Rule = word() + lit('.')

    fun word(): Rule = Word.word()

    interface Match {
        // ライブラリの文法の Match はまだ入れ子にできない
        val word: <!NESTED_CAPTURE_FROM_LIBRARY!>Word.Match<!>
    }
}

// ライブラリの判定関数はメタデータに載っているが、@Deprecated(HIDDEN) で利用者からは見えない
fun direct(): Int = Lib.<!UNRESOLVED_REFERENCE!>`digit$match`<!>("1", 0, null)
