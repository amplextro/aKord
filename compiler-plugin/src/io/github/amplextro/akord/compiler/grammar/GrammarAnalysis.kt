package io.github.amplextro.akord.compiler.grammar

import org.jetbrains.kotlin.name.CallableId

/** A left-recursive call. [cycle] is the path back to the start, like `expr, term, expr`. */
internal class LeftRecursion(val call: RuleRef, val cycle: List<CallableId>)

/**
 * Analysis of properties that need the whole grammar to determine. Does not depend on FIR.
 *
 * - nullable: whether the expression can succeed without consuming a single char of input
 * - left recursion: whether there is a call path that returns to itself without consuming input
 * - reachability: whether a rule can be reached from the start rule
 * - dead alternatives: alternatives that are never chosen because an earlier alternative always succeeds first
 * - match counts: how many times each rule matches in one matching run (used to check capture types)
 */
internal class GrammarAnalysis(private val grammar: GrammarModel) {

    /**
     * The set of rules that can match the empty string.
     *
     * Rules are mutually recursive, so this cannot be decided in one pass. Grow the set of "rules known to be nullable"
     * from the empty set until it stops growing (least fixed point).
     */
    private val nullableRules: Set<CallableId> = buildSet {
        do {
            var changed = false
            for (rule in grammar.rules.values) {
                if (rule.id !in this && isNullable(rule.body, this)) {
                    add(rule.id)
                    changed = true
                }
            }
        } while (changed)
    }

    fun isNullable(expr: RuleExpr): Boolean = isNullable(expr, nullableRules)

    private fun isNullable(expr: RuleExpr, nullableRules: Set<CallableId>): Boolean = when (expr) {
        is Literal -> expr.text.isEmpty()
        is SingleChar -> false
        is EndOfInput -> true
        is LibraryRuleBody -> expr.nullable
        is RuleRef -> expr.rule in nullableRules
        is Sequence -> isNullable(expr.first, nullableRules) && isNullable(expr.second, nullableRules)
        is Choice -> isNullable(expr.first, nullableRules) || isNullable(expr.second, nullableRules)
        is Repetition -> expr.min == 0 || isNullable(expr.body, nullableRules)
        is Lookahead -> true
    }

    /**
     * Rule calls that can be made at the same input position where matching of [expr] started.
     *
     * For `a + b` this is normally just the start of a, but if a is nullable, the start of b is also
     * "a position where nothing has been consumed yet".
     */
    private fun leftCalls(expr: RuleExpr): List<RuleRef> = when (expr) {
        is Literal, is SingleChar, is EndOfInput -> emptyList()
        // Computed when that rule was compiled
        is LibraryRuleBody -> expr.leftCalls.map { RuleRef(it, expr.source) }
        is RuleRef -> listOf(expr)
        is Sequence -> leftCalls(expr.first) + if (isNullable(expr.first)) leftCalls(expr.second) else emptyList()
        is Choice -> leftCalls(expr.first) + leftCalls(expr.second)
        is Repetition -> leftCalls(expr.body)
        is Lookahead -> leftCalls(expr.body)
    }

    /** Graph of rule -> rules it can call without consuming input. */
    private val leftCallGraph: Map<CallableId, List<RuleRef>> =
        grammar.rules.mapValues { (_, rule) -> leftCalls(rule.body) }

    /** The rules that [rule] can call without consuming input (only the calls in its own body, not what those call in turn). */
    fun leftCallsOf(rule: CallableId): List<CallableId> = leftCallGraph[rule].orEmpty().map { it.rule }.distinct()

    /** Lists the calls in own rules that lie on a cycle in [leftCallGraph], with their paths. */
    fun findLeftRecursions(): List<LeftRecursion> = buildList {
        for (rule in ownRules()) {
            for (call in leftCallGraph.getValue(rule.id)) {
                val wayBack = shortestLeftPath(from = call.rule, to = rule.id) ?: continue
                add(LeftRecursion(call, cycle = listOf(rule.id) + wayBack))
            }
        }
    }

    /** Breadth-first search. Returns the path from [from] to [to] (both ends included). */
    private fun shortestLeftPath(from: CallableId, to: CallableId): List<CallableId>? {
        val cameFrom = mutableMapOf<CallableId, CallableId?>(from to null)
        val queue = ArrayDeque(listOf(from))
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current == to) {
                return generateSequence(current) { cameFrom[it] }.toList().asReversed()
            }
            for (next in leftCallGraph[current].orEmpty()) {
                if (next.rule !in cameFrom) {
                    cameFrom[next.rule] = current
                    queue.addLast(next.rule)
                }
            }
        }
        return null
    }

    /**
     * Repetitions without an upper bound of an expression that can match empty, like `many(opt(a))` (an infinite loop when run).
     * With an upper bound, like `opt(a) * 3`, it always terminates, so those are excluded.
     */
    fun findNullableRepetitions(): List<Repetition> = buildList {
        for (rule in ownRules()) {
            rule.body.forEachSubexpression { expr ->
                if (expr is Repetition && expr.max == null && isNullable(expr.body)) add(expr)
            }
        }
    }

    /** Own rules that cannot be reached from [start] through any chain of calls. */
    fun findUnreachableRules(start: CallableId): List<RuleDef> {
        val reached = mutableSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            grammar.rules[queue.removeFirst()]?.body?.forEachSubexpression { expr ->
                if (expr is RuleRef && reached.add(expr.rule)) queue.addLast(expr.rule)
            }
        }
        return ownRules().filter { it.id !in reached }
    }

    /**
     * Alternatives that are never chosen, such as `lit("ab")` in `lit("a") or lit("ab")`.
     *
     * A PEG choice tries alternatives in order and takes the first that succeeds; it does not come back even if what follows fails later.
     * So if "wherever the later one succeeds, the earlier one always succeeds too", the later one is dead.
     * A complete decision is not possible, so only the forms that can be stated for certain ([covers]) are picked up. No false positives.
     *
     * `a or b or c` becomes the tree `(a or b) or c`, so it is flattened and seen as a list.
     */
    fun findUnreachableAlternatives(): List<RuleExpr> = buildList {
        fun walk(expr: RuleExpr) {
            when (expr) {
                is Choice -> {
                    val alternatives = expr.alternatives()
                    alternatives.forEachIndexed { i, later ->
                        if (alternatives.subList(0, i).any { covers(it, later) }) add(later)
                    }
                    alternatives.forEach(::walk)
                }
                is Sequence -> { walk(expr.first); walk(expr.second) }
                is Repetition -> walk(expr.body)
                is Lookahead -> walk(expr.body)
                is Literal, is SingleChar, is EndOfInput, is RuleRef, is LibraryRuleBody -> {}
            }
        }
        ownRules().forEach { walk(it.body) }
    }

    private fun Choice.alternatives(): List<RuleExpr> =
        listOf(first, second).flatMap { if (it is Choice) it.alternatives() else listOf(it) }

    /**
     * Whether [earlier] always succeeds at every position where [later] succeeds.
     *
     * - [earlier] never fails (`many(a)`, `opt(a)` etc.)
     * - [earlier] is a fixed sequence of chars (`lit("a")`, `charIn('a'..'z')` ...), and whenever [later] succeeds,
     *   the start of the input satisfies that sequence
     */
    private fun covers(earlier: RuleExpr, later: RuleExpr): Boolean {
        if (alwaysSucceeds(earlier)) return true
        val shape = exactShape(earlier, emptySet()) ?: return false
        val prefix = requiredPrefix(later, emptySet())
        return shape.size <= prefix.size && shape.indices.all { shape[it].contains(prefix[it]) }
    }

    /**
     * The set of rules that always succeed (cannot fail). Computed as a least fixed point, like nullable.
     *
     * This is different from nullable. `ahead(a)` and `eof()` can match empty, but they can also fail.
     */
    private val alwaysSucceedingRules: Set<CallableId> = buildSet {
        do {
            var changed = false
            for (rule in grammar.rules.values) {
                if (rule.id !in this && alwaysSucceeds(rule.body, this)) {
                    add(rule.id)
                    changed = true
                }
            }
        } while (changed)
    }

    fun alwaysSucceeds(expr: RuleExpr): Boolean = alwaysSucceeds(expr, alwaysSucceedingRules)

    private fun alwaysSucceeds(expr: RuleExpr, rules: Set<CallableId>): Boolean = when (expr) {
        is Literal -> expr.text.isEmpty()
        is SingleChar, is EndOfInput -> false
        is LibraryRuleBody -> expr.alwaysSucceeds
        is RuleRef -> expr.rule in rules
        is Sequence -> alwaysSucceeds(expr.first, rules) && alwaysSucceeds(expr.second, rules)
        is Choice -> alwaysSucceeds(expr.first, rules) || alwaysSucceeds(expr.second, rules)
        is Repetition -> expr.min == 0 || alwaysSucceeds(expr.body, rules)
        is Lookahead -> !expr.negated && alwaysSucceeds(expr.body, rules)
    }

    /**
     * If [expr] has the form "succeeds only when the start of the input satisfies this sequence of chars, and consumes exactly
     * that length", that sequence. Only chars and ranges joined with `+` (rule calls in between are fine) qualify.
     */
    private fun exactShape(expr: RuleExpr, visiting: Set<CallableId>): List<CharClass>? = when (expr) {
        is Literal -> expr.text.map { CharClass(it..it) }
        is SingleChar -> listOf(CharClass(expr.range))
        is Sequence -> exactShape(expr.first, visiting)?.let { first ->
            exactShape(expr.second, visiting)?.let { second -> first + second }
        }
        is RuleRef -> grammar.rules[expr.rule]?.takeIf { expr.rule !in visiting }?.let { exactShape(it.body, visiting + expr.rule) }
        is Choice, is Repetition, is Lookahead, is EndOfInput, is LibraryRuleBody -> null
    }

    /**
     * The sequence of chars that the start of the input always satisfies if [expr] succeeds (only as far as known from the start;
     * may be empty). Estimating it wider than reality keeps [covers] on the safe side (not calling an alternative dead).
     */
    private fun requiredPrefix(expr: RuleExpr, visiting: Set<CallableId>): List<CharClass> = when (expr) {
        is Literal, is SingleChar -> exactShape(expr, visiting).orEmpty()
        is EndOfInput, is LibraryRuleBody -> emptyList()
        is Sequence -> exactShape(expr.first, visiting)?.let { it + requiredPrefix(expr.second, visiting) }
            ?: requiredPrefix(expr.first, visiting)
        // Condition satisfied whichever succeeds: per position, the range covering both ranges
        is Choice -> requiredPrefix(expr.first, visiting).zip(requiredPrefix(expr.second, visiting), CharClass::hull)
        is RuleRef -> grammar.rules[expr.rule]?.takeIf { expr.rule !in visiting }
            ?.let { requiredPrefix(it.body, visiting + expr.rule) }.orEmpty()
        // The body always matches on the first iteration
        is Repetition -> if (expr.min > 0) requiredPrefix(expr.body, visiting) else emptyList()
        // If `ahead(a)` succeeds, a matches from that position
        is Lookahead -> if (expr.negated) emptyList() else requiredPrefix(expr.body, visiting)
    }

    /**
     * How many times each rule matches when matching from [start], as the grammar's `Match` sees it. Rules not in the map
     * match 0 times.
     *
     * [nested] are the rules that the `Match` captures as a nested `Match` (`val uri: Uri.Match`). A match of one of them is
     * counted, but not what matches inside it: that belongs to the nested `Match`, and the `Match` of this grammar does not see it
     * (`MatchState` in runtime skips it the same way). So a grammar that nests its own `Match` counts one level of the tree.
     *
     * Matches inside lookaheads are not counted (they are not captured). A choice is counted as if both alternatives were possible,
     * even when the earlier one in fact always wins. The estimate may be loose on either side, but the actual count never falls
     * outside the range.
     */
    fun matchCounts(start: CallableId, nested: Set<CallableId>): Map<CallableId, MatchCount> =
        if (start in nested) mapOf(start to MatchCount.ONCE)
        else add(ruleCounts(nested)[start].orEmpty(), mapOf(start to MatchCount.ONCE))

    /**
     * Rule -> how many times each rule matches during one successful match of its body.
     *
     * Rules are mutually recursive, so this is computed as a fixed point, like nullable. Rules not yet known to be able to succeed
     * are left out of the table, and the ranges widen each time a way to succeed is found. [MatchCount] has finitely many values,
     * so this always terminates.
     */
    private fun ruleCounts(nested: Set<CallableId>): Map<CallableId, Map<CallableId, MatchCount>> {
        val known = mutableMapOf<CallableId, Map<CallableId, MatchCount>>()
        do {
            var changed = false
            for (rule in grammar.rules.values) {
                val counts = countsOf(rule.body, known, nested) ?: continue
                if (known[rule.id] != counts) {
                    known[rule.id] = counts
                    changed = true
                }
            }
        } while (changed)
        return known
    }

    /** Counts during one successful match of [expr]. null if it is not yet known to be able to succeed. */
    private fun countsOf(
        expr: RuleExpr,
        known: Map<CallableId, Map<CallableId, MatchCount>>,
        nested: Set<CallableId>,
    ): Map<CallableId, MatchCount>? = when (expr) {
        is Literal, is SingleChar, is EndOfInput -> emptyMap()
        // Rules captured by this grammar never appear inside a library rule. A compiled rule of this module (incremental build)
        // can call the grammar's `@Start` rule, and those matches are not counted: the rule info does not say what it calls.
        // A clean build counts them (a known limit, see Troubleshooting in the README)
        is LibraryRuleBody -> emptyMap()
        // The call matches only if the rule can, also when what is inside it is not counted
        is RuleRef -> known[expr.rule]?.let { inside ->
            val itself = mapOf(expr.rule to MatchCount.ONCE)
            if (expr.rule in nested) itself else add(inside, itself)
        }
        is Sequence -> countsOf(expr.first, known, nested)?.let { first -> countsOf(expr.second, known, nested)?.let { add(first, it) } }
        is Choice -> {
            val first = countsOf(expr.first, known, nested)
            val second = countsOf(expr.second, known, nested)
            when {
                first == null -> second
                second == null -> first
                else -> combine(first, second, MatchCount::join)
            }
        }
        is Repetition -> when (val body = countsOf(expr.body, known, nested)) {
            // Even if the body cannot succeed, a repetition that allows 0 times succeeds
            null -> if (expr.min == 0) emptyMap() else null
            else -> body.mapValues { (_, count) -> count.repeated(expr.min, expr.max) }
        }
        // Lookahead contents are not captured, so they are not counted. But ahead only succeeds if its contents succeed
        is Lookahead -> if (expr.negated) emptyMap() else countsOf(expr.body, known, nested)?.let { emptyMap() }
    }

    private fun add(a: Map<CallableId, MatchCount>, b: Map<CallableId, MatchCount>) = combine(a, b, MatchCount::plus)

    /** A rule present on only one side is treated as 0 times on the other. */
    private fun combine(
        a: Map<CallableId, MatchCount>,
        b: Map<CallableId, MatchCount>,
        operation: (MatchCount, MatchCount) -> MatchCount,
    ): Map<CallableId, MatchCount> = (a.keys + b.keys).associateWith {
        operation(a[it] ?: MatchCount.ZERO, b[it] ?: MatchCount.ZERO)
    }

    private fun ownRules(): List<RuleDef> = grammar.rules.values.filter { it.isOwn }
}

/** Condition on one char. Any char if [range] is null. */
private data class CharClass(val range: CharRange?) {
    fun contains(other: CharClass): Boolean =
        range == null || (other.range != null && range.first <= other.range.first && other.range.last <= range.last)

    fun hull(other: CharClass): CharClass =
        if (range == null || other.range == null) CharClass(null)
        else CharClass(minOf(range.first, other.range.first)..maxOf(range.last, other.range.last))
}

private fun RuleExpr.forEachSubexpression(action: (RuleExpr) -> Unit) {
    action(this)
    when (this) {
        is Literal, is SingleChar, is EndOfInput, is RuleRef, is LibraryRuleBody -> {}
        is Sequence -> { first.forEachSubexpression(action); second.forEachSubexpression(action) }
        is Choice -> { first.forEachSubexpression(action); second.forEachSubexpression(action) }
        is Repetition -> body.forEachSubexpression(action)
        is Lookahead -> body.forEachSubexpression(action)
    }
}
