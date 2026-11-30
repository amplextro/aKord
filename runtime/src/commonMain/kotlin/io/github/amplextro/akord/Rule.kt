package io.github.amplextro.akord

/**
 * 解析表現（Parsing Expression）。
 *
 * DSL の関数はこの木を組み立てるだけで、判定は [matches] がこの木を解釈して行う。
 * コンパイラプラグインの FIR checker は、規則の本体をこの DSL の呼び出し木として読む。
 */
public sealed interface Rule

internal data class Literal(val text: String) : Rule
internal data class CharIn(val range: CharRange) : Rule
internal data object AnyChar : Rule
internal data object EndOfInput : Rule
internal data class Sequence(val first: Rule, val second: Rule) : Rule
internal data class Choice(val first: Rule, val second: Rule) : Rule
internal data class Repeat(val body: Rule, val min: Int, val max: Int?) : Rule
internal data class Lookahead(val body: Rule, val negated: Boolean) : Rule

/**
 * 規則の呼び出しを、判定で必要になるまで遅らせたもの。
 *
 * 規則の関数は呼ぶとすぐに木を組み立てるので、規則同士が再帰していると
 * そのまま呼んだだけで無限に組み立て続けてしまう。コンパイラプラグインが規則の本体の中の
 * 規則呼び出しを [ruleRef] に書き換えて、展開を判定の途中まで遅らせる。
 *
 * data class にしないのは、[body] の比較や文字列化で規則を展開してしまわないため。
 */
internal class RuleRef(val name: String, body: () -> Rule) : Rule {
    // 一度展開したらこの参照の中では使い回す。many の中から何度も呼ばれる規則を毎回組み立て直さない
    val resolved: Rule by lazy(body)

    override fun toString(): String = "RuleRef($name)"
}

// ---- 1文字・文字列 ----

/** 文字 [c] そのもの。 */
public fun lit(c: Char): Rule = Literal(c.toString())

/** 文字列 [s] そのもの。 */
public fun lit(s: String): Rule = Literal(s)

/** [range] に含まれる1文字。 */
public fun charIn(range: CharRange): Rule {
    // 逆向きの範囲はどの文字にもマッチしない。プラグインの EMPTY_CHAR_RANGE と同じ
    require(!range.isEmpty()) { "The range $range is empty, so it never matches anything." }
    return CharIn(range)
}

/** 任意の1文字。 */
public fun anyChar(): Rule = AnyChar

/** 入力の終わり。何も消費しない。 */
public fun eof(): Rule = EndOfInput

// ---- 組み合わせ ----

/** 連接: `a + b` */
public operator fun Rule.plus(other: Rule): Rule = Sequence(this, other)

/** 順序付き選択: `a or b`（a を先に試して、成功したら b は試さない） */
public infix fun Rule.or(other: Rule): Rule = Choice(this, other)

/** 0回以上の繰り返し */
public fun many(body: Rule): Rule = Repeat(body, min = 0, max = null)

/** 1回以上の繰り返し */
public fun some(body: Rule): Rule = Repeat(body, min = 1, max = null)

/** 省略可能 */
public fun opt(body: Rule): Rule = Repeat(body, min = 0, max = 1)

// 回数と範囲の検査は、コンパイラプラグインの checker（リテラルのとき）と同じ基準。
// プラグインを通さずに組み立てたときや、計算した値を渡したときのために、ここでも確かめる

/** ちょうど [count] 回の繰り返し: `digit() * 4` */
public operator fun Rule.times(count: Int): Rule {
    require(count >= 1) { "A repeat count must be positive, but was $count." }
    return Repeat(this, min = count, max = count)
}

/** [count] の範囲の回数の繰り返し: `digit() * (2..4)` */
public operator fun Rule.times(count: IntRange): Rule {
    require(count.first >= 0 && count.last >= count.first && count.last >= 1) {
        "A repeat range must be non-negative, non-empty and allow at least one repetition, but was $count."
    }
    return Repeat(this, min = count.first, max = count.last)
}

// ---- 先読み（入力を消費しない） ----

/**
 * 肯定先読み。ここから先が [body] にマッチすることだけを確かめる。
 *
 * `ahead(lit("https://")) + Uri.uri()` のように書くと「Uri のうち https:// で始まるもの」になる。
 * 後半が元のフォーマットそのものなので、必ず元のフォーマットのサブセットになる。
 */
public fun ahead(body: Rule): Rule = Lookahead(body, negated = false)

/** 否定先読み。ここから先が [body] にマッチ「しない」ことだけを確かめる。 */
public fun notAhead(body: Rule): Rule = Lookahead(body, negated = true)
