package io.github.amplextro.akord

/**
 * 1つのフォーマットを定義する object につける。
 *
 * この object の中で [Rule] を返す関数は、すべて規則（非終端記号）として扱われる。
 *
 * - [Start] のついた規則をちょうど1つ持つ
 * - [Start] 以外の規則は、この文法の中からしか呼べない
 * - 他の文法からは [Start] の規則だけを参照できる（フォーマットの埋め込み）
 */
@Target(AnnotationTarget.CLASS)
public annotation class Grammar

/**
 * 複数のフォーマットで共有する規則の置き場になる object につける。
 *
 * この object の中で [Rule] を返す関数は、すべて規則として扱われる。
 * [Grammar] と違って入口（[Start]）を持たず、規則は Kotlin の可視性のとおりに外から呼べる。
 */
@Target(AnnotationTarget.CLASS)
public annotation class Ruleset

/** [Grammar] の開始規則。 */
@Target(AnnotationTarget.FUNCTION)
public annotation class Start
