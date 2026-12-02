package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/** Names of declarations on the runtime side (io.github.amplextro.akord). */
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

    /** Matching. The name of both `Rule.matches(input)` and the `matches(input)` generated on @Grammar objects. */
    val MATCHES = dsl("matches")

    /** The lazy reference that IR rewrites rule calls into. */
    val RULE_REF = dsl("ruleRef")

    /** State for one matching run (capture records and memo). Generated matcher functions pass it along. */
    val MATCH_STATE = ClassId(PACKAGE, Name.identifier("MatchState"))

    /**
     * Memoizes a rule's matching results.
     * `@Grammar(memoize = true)` / `@Ruleset(memoize = true)` is the same as putting it on every rule inside.
     */
    val MEMOIZE = ClassId(PACKAGE, Name.identifier("Memoize"))

    /** Marker for API meant only for generated code (RequiresOptIn). */
    val INTERNAL_API = ClassId(PACKAGE, Name.identifier("AkordInternalApi"))

    /** Properties of a library rule. Added in IR when the library is compiled, and read in FIR on the consumer side. */
    val RULE_INFO = ClassId(PACKAGE, Name.identifier("AkordRuleInfo"))

    /** Matches a library rule with the interpreter, starting from a position in the middle of the input. */
    val MATCH_AT = dsl("matchAt")

    private fun dsl(name: String) = CallableId(PACKAGE, Name.identifier(name))
}
