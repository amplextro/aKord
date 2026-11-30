package io.github.amplextro.akord.compiler.grammar

import org.jetbrains.kotlin.name.CallableId

/** 左再帰している呼び出し。[cycle] は `expr, term, expr` のように始点に戻ってくる経路。 */
internal class LeftRecursion(val call: RuleRef, val cycle: List<CallableId>)

/**
 * 文法全体を見ないと分からない性質の解析。FIR には依存しない。
 *
 * - nullable: その式が入力を1文字も消費せずに成功しうるか
 * - 左再帰: 入力を消費しないまま自分自身に戻ってくる呼び出し経路があるか
 * - 到達可能性: 開始規則からたどり着けるか
 */
internal class GrammarAnalysis(private val grammar: GrammarModel) {

    /**
     * 空文字列にマッチしうる規則の集合。
     *
     * 規則どうしが再帰しているので一発では決まらない。「nullable だと確定した規則」を
     * 空集合から増やしていって、増えなくなったら終わり（最小不動点）。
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
        is RuleRef -> expr.rule in nullableRules
        is Sequence -> isNullable(expr.first, nullableRules) && isNullable(expr.second, nullableRules)
        is Choice -> isNullable(expr.first, nullableRules) || isNullable(expr.second, nullableRules)
        is Repetition -> expr.min == 0 || isNullable(expr.body, nullableRules)
        is Lookahead -> true
    }

    /**
     * [expr] の解析を始めたのと同じ入力位置で呼ばれうる規則呼び出し。
     *
     * `a + b` なら基本は a の先頭だけだが、a が nullable なら b の先頭も
     * 「まだ1文字も消費していない位置」になる。
     */
    private fun leftCalls(expr: RuleExpr): List<RuleRef> = when (expr) {
        is Literal, is SingleChar, is EndOfInput -> emptyList()
        is RuleRef -> listOf(expr)
        is Sequence -> leftCalls(expr.first) + if (isNullable(expr.first)) leftCalls(expr.second) else emptyList()
        is Choice -> leftCalls(expr.first) + leftCalls(expr.second)
        is Repetition -> leftCalls(expr.body)
        is Lookahead -> leftCalls(expr.body)
    }

    /** 規則 → その規則が入力を消費せずに呼びうる規則、のグラフ。 */
    private val leftCallGraph: Map<CallableId, List<RuleRef>> =
        grammar.rules.mapValues { (_, rule) -> leftCalls(rule.body) }

    /** 自分の規則の中にある、[leftCallGraph] 上の閉路に乗っている呼び出しを、経路つきで列挙する。 */
    fun findLeftRecursions(): List<LeftRecursion> = buildList {
        for (rule in ownRules()) {
            for (call in leftCallGraph.getValue(rule.id)) {
                val wayBack = shortestLeftPath(from = call.rule, to = rule.id) ?: continue
                add(LeftRecursion(call, cycle = listOf(rule.id) + wayBack))
            }
        }
    }

    /** 幅優先探索。[from] から [to] までの経路（両端を含む）を返す。 */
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
     * `many(opt(a))` のように、空にマッチしうる式の上限なしの繰り返し（実行すると無限ループ）。
     * `opt(a) * 3` のように上限があれば必ず止まるので対象外。
     */
    fun findNullableRepetitions(): List<Repetition> = buildList {
        for (rule in ownRules()) {
            rule.body.forEachSubexpression { expr ->
                if (expr is Repetition && expr.max == null && isNullable(expr.body)) add(expr)
            }
        }
    }

    /** [start] からどう呼び出しをたどっても届かない、自分の規則。 */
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

    private fun ownRules(): List<RuleDef> = grammar.rules.values.filter { it.isOwn }
}

private fun RuleExpr.forEachSubexpression(action: (RuleExpr) -> Unit) {
    action(this)
    when (this) {
        is Literal, is SingleChar, is EndOfInput, is RuleRef -> {}
        is Sequence -> { first.forEachSubexpression(action); second.forEachSubexpression(action) }
        is Choice -> { first.forEachSubexpression(action); second.forEachSubexpression(action) }
        is Repetition -> body.forEachSubexpression(action)
        is Lookahead -> body.forEachSubexpression(action)
    }
}
