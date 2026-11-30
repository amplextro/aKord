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

    private fun dsl(name: String) = CallableId(PACKAGE, Name.identifier(name))
}
