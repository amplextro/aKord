package io.github.amplextro.akord

/**
 * Marks an object that defines one format.
 *
 * Every function in this object that returns [Rule] is treated as a rule (a nonterminal).
 *
 * - It has exactly one rule marked with [Start]
 * - Rules other than the [Start] rule can be called only from inside this grammar
 * - Other grammars can refer only to the [Start] rule (embedding the format)
 *
 * @param memoize makes every rule in it [Memoize] (the same mechanism as a packrat parser)
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
public annotation class Grammar(val memoize: Boolean = false)

/**
 * Marks an object that holds rules shared by several formats.
 *
 * Every function in this object that returns [Rule] is treated as a rule.
 * Unlike [Grammar], it has no start rule ([Start]), and its rules can be called from outside as Kotlin visibility allows.
 *
 * @param memoize makes every rule in it [Memoize]
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
public annotation class Ruleset(val memoize: Boolean = false)

/** The start rule of a [Grammar]. */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
public annotation class Start

/**
 * Memoizes the matching results of this rule.
 *
 * Within one matching run, however many times this rule is tried at the same position, it is actually matched only once.
 * In a grammar where an earlier alternative of a choice uses the same rule partway and then fails, matching can take exponential time
 * in the input length without memoization.
 * Memoization costs memory and table lookups, so put this only on such rules.
 * The rule is memoized even when used from another module (the library author decides whether a library rule is memoized).
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
public annotation class Memoize
