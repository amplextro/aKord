// DSL の構文ごとに、生成コードとインタプリタの結果を比べる
import io.github.amplextro.akord.*

@Grammar
object Literals {
    @Start
    fun start(): Rule = lit("ab") or lit('a') + lit("cb")
}

// 範囲の両端とその外側
@Grammar
object Ranges {
    @Start
    fun start(): Rule = some(charIn('b'..'d')) + opt(anyChar())
}

@Grammar
object Repeats {
    @Start
    fun start(): Rule = lit('a') * 2 + lit('b') * (1..3) + many(lit('c')) + opt(lit('a'))
}

// `..<` は末尾を含まない: 'a' は 1〜2 回、'b' は 0〜1 回
@Grammar
object RepeatsUntil {
    @Start
    fun start(): Rule = lit('a') * (1..<3) + lit('b') * (0..<2)
}

// 本体が空にマッチする繰り返し。何も消費しなかったら打ち切る分岐を通る（checker が止めるのは many / some だけ）
@Grammar
object NullableBody {
    @Start
    fun start(): Rule = opt(lit('a')) * (2..3) + opt(opt(lit('b'))) + lit('c') * (0..2)
}

// 繰り返しは貪欲で戻らない: 左側はどの入力にもマッチしない
@Grammar
object Greedy {
    @Start
    fun start(): Rule = many(lit('a')) + lit('a') or some(lit('a')) + lit('b')
}

// 選択は前から: "abc" は lit('a') が先に成功して lit('b') で止まるので、マッチしない
@Grammar
object Ordered {
    @Start
    fun start(): Rule = (lit('a') or lit("ab")) + lit('c') or lit("ba")
}

@Grammar
object Lookaheads {
    @Start
    fun start(): Rule = ahead(lit("ab")) + anyChar() + anyChar() + many(notAhead(lit('a')) + anyChar()) + opt(lit('a') + eof())
}

// eof は全体一致の手前でも使える: 末尾以外で "a" を受け取ったら続きを要求する
@Grammar
object EndOfInput {
    @Start
    fun start(): Rule = some(lit('a') + (eof() or lit('b')))
}

fun box(): String = allOk(
    differential("Literals", "abcx", 5, Literals::matches, { Literals.start().matches(it) }),
    differential("Ranges", "abdex", 4, Ranges::matches, { Ranges.start().matches(it) }),
    differential("Repeats", "abcx", 7, Repeats::matches, { Repeats.start().matches(it) }),
    differential("RepeatsUntil", "abx", 5, RepeatsUntil::matches, { RepeatsUntil.start().matches(it) }),
    differential("NullableBody", "abcx", 6, NullableBody::matches, { NullableBody.start().matches(it) }),
    differential("Greedy", "abx", 6, Greedy::matches, { Greedy.start().matches(it) }),
    differential("Ordered", "abcx", 5, Ordered::matches, { Ordered.start().matches(it) }),
    differential("Lookaheads", "abcx", 6, Lookaheads::matches, { Lookaheads.start().matches(it) }),
    differential("EndOfInput", "abx", 7, EndOfInput::matches, { EndOfInput.start().matches(it) }),
)
