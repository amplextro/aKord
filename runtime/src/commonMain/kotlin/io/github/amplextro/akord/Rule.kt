package io.github.amplextro.akord

/**
 * 解析表現（Parsing Expression）。
 *
 * いまは DSL の「形」を置いてあるだけ。コンパイラプラグインの FIR checker は
 * 規則の本体をこの DSL の呼び出し木として読む。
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

// ---- 1文字・文字列 ----

/** 文字 [c] そのもの。 */
public fun lit(c: Char): Rule = Literal(c.toString())

/** 文字列 [s] そのもの。 */
public fun lit(s: String): Rule = Literal(s)

/** [range] に含まれる1文字。 */
public fun charIn(range: CharRange): Rule = CharIn(range)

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

/** ちょうど [count] 回の繰り返し: `digit() * 4` */
public operator fun Rule.times(count: Int): Rule = Repeat(this, min = count, max = count)

/** [count] の範囲の回数の繰り返し: `digit() * (2..4)` */
public operator fun Rule.times(count: IntRange): Rule = Repeat(this, min = count.first, max = count.last)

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
