package io.github.amplextro.akord.compiler.grammar

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.name.CallableId

/**
 * 規則の本体から読み取った解析表現。
 *
 * FIR の式をそのまま持ち回らず、いったんこの小さな木に落としてから解析する。
 * [source] は診断を出す位置（どの式に赤線を引くか）のために持っている。
 */
internal sealed interface RuleExpr {
    val source: KtSourceElement?
}

/** `lit('a')` / `lit("abc")` */
internal data class Literal(val text: String, override val source: KtSourceElement?) : RuleExpr

/** `charIn('0'..'9')` / `anyChar()` — 必ず1文字消費する。[range] が null なら `anyChar()`（どの文字でもいい）。 */
internal data class SingleChar(val range: CharRange?, override val source: KtSourceElement?) : RuleExpr

/** `eof()` — 何も消費しない */
internal data class EndOfInput(override val source: KtSourceElement?) : RuleExpr

/** 規則の呼び出し: `term()` / `Lit.digit()`。別の object の規則でも同じ形。 */
internal data class RuleRef(val rule: CallableId, override val source: KtSourceElement?) : RuleExpr

/** `a + b` */
internal data class Sequence(val first: RuleExpr, val second: RuleExpr, override val source: KtSourceElement?) : RuleExpr

/** `a or b` */
internal data class Choice(val first: RuleExpr, val second: RuleExpr, override val source: KtSourceElement?) : RuleExpr

/** `many(a)`(0..∞) / `some(a)`(1..∞) / `opt(a)`(0..1) / `a * 3` / `a * (2..4)`。[max] が null なら上限なし。 */
internal data class Repetition(
    val body: RuleExpr,
    val min: Int,
    val max: Int?,
    override val source: KtSourceElement?,
) : RuleExpr

/** `ahead(a)` / `notAhead(a)`（[negated]）— 何も消費しない */
internal data class Lookahead(val body: RuleExpr, val negated: Boolean, override val source: KtSourceElement?) : RuleExpr

/**
 * 別モジュール（コンパイル済みライブラリ）の規則の本体。中身は読めないので、ライブラリのコンパイル時に
 * プラグインが付けた `@AkordRuleInfo` の性質だけを持つ。
 * ライブラリの規則は利用側の規則を呼ばない（モジュールの依存は循環しない）ので、解析にはこれで足りる。
 */
internal data class LibraryRuleBody(
    val nullable: Boolean,
    val alwaysSucceeds: Boolean,
    override val source: KtSourceElement?,
) : RuleExpr

/**
 * @param isOwn いま検査している object 自身の規則か。参照をたどって読み込んだ他の object の規則は false。
 *              診断は自分の規則についてだけ出す（他の object の分は、その object の検査で出る）。
 */
internal class RuleDef(val id: CallableId, val body: RuleExpr, val isOwn: Boolean, val source: KtSourceElement?)

/** 検査対象の object の規則と、そこから参照でたどれる他の object の規則をまとめたもの。 */
internal class GrammarModel(val rules: Map<CallableId, RuleDef>)
