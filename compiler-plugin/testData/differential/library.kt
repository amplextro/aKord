// ライブラリの規則の部分はインタプリタ、それ以外は生成コード。混ざっても結果はインタプリタだけのときと一致する
// MODULE: lib
// FILE: lib.kt
package lib

import io.github.amplextro.akord.*

@Ruleset
object Parts {
    // 覚えるかどうかはライブラリ側が決める。利用側の生成コードから呼ばれても覚える
    @Memoize
    fun digit(): Rule = charIn('0'..'9')
    fun sign(): Rule = opt(lit('-') or lit('+'))
    fun word(): Rule = some(charIn('a'..'b')) + notAhead(lit('!'))
}

@Grammar
object Integer {
    @Start
    fun integer(): Rule = Parts.sign() + some(Parts.digit())
}

// MODULE: main(lib)
// FILE: main.kt
import io.github.amplextro.akord.*
import lib.Integer
import lib.Parts

@Grammar
object Mixed {
    @Start
    fun start(): Rule = many(item() + lit(',')) + item()

    fun item(): Rule = Integer.integer() or Parts.word() + opt(lit('!')) or lit('(') + start() + lit(')')

    interface Match {
        val item: List<String>
    }
}

fun box(): String = allOk(
    differential("Mixed", "1-ab!,()", 6, Mixed::matches, { Mixed.start().matches(it) }),
    differential("Mixed.matchEntire", "1-ab!,()", 6, { Mixed.matchEntire(it) != null }, { Mixed.start().matches(it) }),
)
