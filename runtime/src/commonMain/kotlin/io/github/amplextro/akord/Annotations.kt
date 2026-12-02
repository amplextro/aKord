package io.github.amplextro.akord

/**
 * 1つのフォーマットを定義する object につける。
 *
 * この object の中で [Rule] を返す関数は、すべて規則（非終端記号）として扱われる。
 *
 * - [Start] のついた規則をちょうど1つ持つ
 * - [Start] 以外の規則は、この文法の中からしか呼べない
 * - 他の文法からは [Start] の規則だけを参照できる（フォーマットの埋め込み）
 *
 * @param memoize 中の規則を全部 [Memoize] にする（packrat パーサーと同じ仕組み）
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
public annotation class Grammar(val memoize: Boolean = false)

/**
 * 複数のフォーマットで共有する規則の置き場になる object につける。
 *
 * この object の中で [Rule] を返す関数は、すべて規則として扱われる。
 * [Grammar] と違って入口（[Start]）を持たず、規則は Kotlin の可視性のとおりに外から呼べる。
 *
 * @param memoize 中の規則を全部 [Memoize] にする
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
public annotation class Ruleset(val memoize: Boolean = false)

/** [Grammar] の開始規則。 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
public annotation class Start

/**
 * この規則の判定結果を覚えておく。
 *
 * 1 回の判定の中で、同じ位置でこの規則が何度試されても、実際に判定するのは 1 回だけになる。
 * 選択の前の選択肢が途中まで同じ規則を使ってから失敗する文法では、覚えておかないと入力長に対して指数時間になりうる。
 * 覚えておくぶん、メモリと表を引く手間がかかるので、そういう規則にだけ付ける。
 * 別のモジュールからこの規則を使っても覚える（ライブラリの規則を覚えるかどうかは、ライブラリの作者が決める）。
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
public annotation class Memoize
