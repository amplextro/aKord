// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Ruleset
object Dead {
    // 前の文字列が後ろの接頭辞
    fun prefix(): Rule = lit("a") or <!UNREACHABLE_ALTERNATIVE!>lit("ab")<!>

    // 後ろが並びで書かれていても、先頭が前と同じなら死んでいる
    fun prefixSequence(): Rule = lit("ab") or <!UNREACHABLE_ALTERNATIVE!>lit('a') + lit('b') + many(lit('c'))<!>

    // 前が失敗しない
    fun optional(): Rule = opt(lit('x')) or <!UNREACHABLE_ALTERNATIVE!>lit('y')<!>

    fun repeated(): Rule = many(lit('x')) or <!UNREACHABLE_ALTERNATIVE!>lit('y')<!>

    // 前の範囲が後ろの先頭の 1 文字を覆う
    fun range(): Rule = charIn('a'..'z') or <!UNREACHABLE_ALTERNATIVE!>lit("xy")<!>

    fun any(): Rule = anyChar() or <!UNREACHABLE_ALTERNATIVE!>charIn('0'..'9')<!>

    // 規則の呼び出しの先まで見る
    fun viaRule(): Rule = digit() or <!UNREACHABLE_ALTERNATIVE!>lit('5') + lit('0')<!>

    // 3 つ以上の選択肢は、括弧の付き方によらず前から並べて見る
    fun chain(): Rule = (lit('a') or lit('b')) or <!UNREACHABLE_ALTERNATIVE!>lit('a')<!>

    fun nested(): Rule = lit('a') or (lit('b') or <!UNREACHABLE_ALTERNATIVE!>lit("ab")<!>)

    fun digit(): Rule = charIn('0'..'9')
}

// 警告が出てはいけないもの
@Ruleset
object Alive {
    // 長いほうが先なら両方使われる
    fun longestFirst(): Rule = lit("ab") or lit('a')

    // 空にマッチしうるが、失敗もする
    fun lookahead(): Rule = ahead(lit('x')) or lit('y')

    fun end(): Rule = eof() or lit('a')

    // 範囲が一部しか重ならない
    fun overlap(): Rule = charIn('a'..'m') or charIn('k'..'z')

    // 先頭は同じだが、前が後ろの全部を覆わない
    fun sameHead(): Rule = lit('a') + lit('b') or lit('a') + lit('c')

    // 前が並びでない（選択や繰り返しを含む）ときは判定しない
    fun notExact(): Rule = (lit('a') or lit('b')) + lit('c') or lit("ac")
}
