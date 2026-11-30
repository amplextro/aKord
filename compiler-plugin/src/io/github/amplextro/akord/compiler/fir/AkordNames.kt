package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/** runtime 側（io.github.amplextro.akord）の宣言の名前。 */
internal object AkordNames {
    private val PACKAGE = FqName("io.github.amplextro.akord")

    val GRAMMAR = ClassId(PACKAGE, Name.identifier("Grammar"))
    val RULESET = ClassId(PACKAGE, Name.identifier("Ruleset"))
    val START = ClassId(PACKAGE, Name.identifier("Start"))
    val RULE = ClassId(PACKAGE, Name.identifier("Rule"))

    val LIT = dsl("lit")
    val CHAR_IN = dsl("charIn")
    val ANY_CHAR = dsl("anyChar")
    val EOF = dsl("eof")
    val PLUS = dsl("plus")
    val OR = dsl("or")
    val MANY = dsl("many")
    val SOME = dsl("some")
    val OPT = dsl("opt")
    val TIMES = dsl("times")
    val AHEAD = dsl("ahead")
    val NOT_AHEAD = dsl("notAhead")

    /** 判定。`Rule.matches(input)` と、@Grammar の object に生やす `matches(input)` の両方の名前。 */
    val MATCHES = dsl("matches")

    /** IR が規則呼び出しを書き換える先の、遅延参照。 */
    val RULE_REF = dsl("ruleRef")

    /** 判定 1 回分の状態（キャプチャの記録とメモ）。生成した判定関数が受け渡す。 */
    val MATCH_STATE = ClassId(PACKAGE, Name.identifier("MatchState"))

    /** 規則の判定結果を覚える。`@Grammar(memoize = true)` / `@Ruleset(memoize = true)` は中の規則全部に付けたのと同じ。 */
    val MEMOIZE = ClassId(PACKAGE, Name.identifier("Memoize"))

    /** 生成コード専用の API の印（RequiresOptIn）。 */
    val INTERNAL_API = ClassId(PACKAGE, Name.identifier("AkordInternalApi"))

    /** ライブラリの規則の性質。ライブラリ側のコンパイル時に IR で付けて、利用側の FIR で読む。 */
    val RULE_INFO = ClassId(PACKAGE, Name.identifier("AkordRuleInfo"))

    /** ライブラリの規則をインタプリタで途中の位置から判定する。 */
    val MATCH_AT = dsl("matchAt")

    private fun dsl(name: String) = CallableId(PACKAGE, Name.identifier(name))
}
