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
 * - 死んだ選択肢: 前の選択肢が必ず先に成功するので、決して選ばれない選択肢
 * - マッチの回数: 1 回の判定で各規則が何回マッチするか（キャプチャの型の検査に使う）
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
        is LibraryRuleBody -> expr.nullable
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
        is Literal, is SingleChar, is EndOfInput, is LibraryRuleBody -> emptyList()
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

    /**
     * 決して選ばれない選択肢。`lit("a") or lit("ab")` の `lit("ab")` など。
     *
     * PEG の選択は前から試して最初に成功したものを使い、あとで続きが失敗しても戻ってこない。
     * だから「後ろが成功するどんな位置でも、前も必ず成功する」なら、後ろは死んでいる。
     * 完全な判定はできないので、確実に言える形（[covers]）だけを拾う。誤検出はしない。
     *
     * `a or b or c` は `(a or b) or c` という木になるので、平らにして並びとして見る。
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
     * [later] が成功する位置では、[earlier] も必ず成功するか。
     *
     * - [earlier] が失敗しない（`many(a)`、`opt(a)` など）
     * - [earlier] が固定の文字の並び（`lit("a")`、`charIn('a'..'z')` …）で、[later] が成功するなら入力の先頭がその並びを満たしている
     */
    private fun covers(earlier: RuleExpr, later: RuleExpr): Boolean {
        if (alwaysSucceeds(earlier)) return true
        val shape = exactShape(earlier, emptySet()) ?: return false
        val prefix = requiredPrefix(later, emptySet())
        return shape.size <= prefix.size && shape.indices.all { shape[it].contains(prefix[it]) }
    }

    /**
     * 必ず成功する（失敗しえない）規則の集合。nullable と同じく最小不動点で求める。
     *
     * nullable とは違う。`ahead(a)` や `eof()` は空にマッチしうるが、失敗もする。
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
     * [expr] が「入力の先頭がこの文字の並びを満たすときだけ成功し、ちょうどその長さを消費する」形なら、その並び。
     * 文字と範囲を `+` でつないだもの（規則の呼び出しをはさんでもいい）だけが対象。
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
     * [expr] が成功するなら、入力の先頭が必ず満たしている文字の並び（先頭から分かる分だけ。空でもいい）。
     * 実際より広く見積もるぶんには、[covers] の判定は安全側（死んでいると言わない側）に倒れる。
     */
    private fun requiredPrefix(expr: RuleExpr, visiting: Set<CallableId>): List<CharClass> = when (expr) {
        is Literal, is SingleChar -> exactShape(expr, visiting).orEmpty()
        is EndOfInput, is LibraryRuleBody -> emptyList()
        is Sequence -> exactShape(expr.first, visiting)?.let { it + requiredPrefix(expr.second, visiting) }
            ?: requiredPrefix(expr.first, visiting)
        // どちらが成功しても満たす条件: 位置ごとに 2 つの範囲を覆う範囲
        is Choice -> requiredPrefix(expr.first, visiting).zip(requiredPrefix(expr.second, visiting), CharClass::hull)
        is RuleRef -> grammar.rules[expr.rule]?.takeIf { expr.rule !in visiting }
            ?.let { requiredPrefix(it.body, visiting + expr.rule) }.orEmpty()
        // 1 回目は必ず本体がマッチする
        is Repetition -> if (expr.min > 0) requiredPrefix(expr.body, visiting) else emptyList()
        // `ahead(a)` が成功するなら、その位置から a がマッチする
        is Lookahead -> if (expr.negated) emptyList() else requiredPrefix(expr.body, visiting)
    }

    /**
     * [start] から判定したとき、各規則が何回マッチするか。載っていない規則は 0 回。
     *
     * 先読みの中のマッチは数えない（キャプチャしないので）。選択は、実際には前が必ず勝つ場合も両方ありうるものとして数える。
     * 回数は少なめ・多めに見積もることはあっても、実際の回数が範囲から外れることはない。
     */
    fun matchCounts(start: CallableId): Map<CallableId, MatchCount> =
        add(ruleCounts[start].orEmpty(), mapOf(start to MatchCount.ONCE))

    /**
     * 規則 → その本体が 1 回成功する間に、各規則が何回マッチするか。
     *
     * 規則どうしが再帰しているので、nullable と同じく不動点で求める。まだ成功しうると分かっていない規則は表に載せず、
     * 成功の仕方が見つかるたびに範囲を広げていく。[MatchCount] の値は有限個なので必ず止まる。
     */
    private val ruleCounts: Map<CallableId, Map<CallableId, MatchCount>> by lazy {
        val known = mutableMapOf<CallableId, Map<CallableId, MatchCount>>()
        do {
            var changed = false
            for (rule in grammar.rules.values) {
                val counts = countsOf(rule.body, known) ?: continue
                if (known[rule.id] != counts) {
                    known[rule.id] = counts
                    changed = true
                }
            }
        } while (changed)
        known
    }

    /** [expr] が 1 回成功する間の回数。まだ成功しうると分かっていなければ null。 */
    private fun countsOf(
        expr: RuleExpr,
        known: Map<CallableId, Map<CallableId, MatchCount>>,
    ): Map<CallableId, MatchCount>? = when (expr) {
        // ライブラリの規則の中に、この文法のキャプチャする規則が出てくることはない
        is Literal, is SingleChar, is EndOfInput, is LibraryRuleBody -> emptyMap()
        is RuleRef -> known[expr.rule]?.let { add(it, mapOf(expr.rule to MatchCount.ONCE)) }
        is Sequence -> countsOf(expr.first, known)?.let { first -> countsOf(expr.second, known)?.let { add(first, it) } }
        is Choice -> {
            val first = countsOf(expr.first, known)
            val second = countsOf(expr.second, known)
            when {
                first == null -> second
                second == null -> first
                else -> combine(first, second, MatchCount::join)
            }
        }
        is Repetition -> when (val body = countsOf(expr.body, known)) {
            // 本体が成功しえなくても、0 回でいい繰り返しは成功する
            null -> if (expr.min == 0) emptyMap() else null
            else -> body.mapValues { (_, count) -> count.repeated(expr.min, expr.max) }
        }
        // 先読みの中はキャプチャしないので数えない。ただし ahead は中身が成功しないと成功しない
        is Lookahead -> if (expr.negated) emptyMap() else countsOf(expr.body, known)?.let { emptyMap() }
    }

    private fun add(a: Map<CallableId, MatchCount>, b: Map<CallableId, MatchCount>) = combine(a, b, MatchCount::plus)

    /** 片方にしかない規則は、もう片方では 0 回として合わせる。 */
    private fun combine(
        a: Map<CallableId, MatchCount>,
        b: Map<CallableId, MatchCount>,
        operation: (MatchCount, MatchCount) -> MatchCount,
    ): Map<CallableId, MatchCount> = (a.keys + b.keys).associateWith {
        operation(a[it] ?: MatchCount.ZERO, b[it] ?: MatchCount.ZERO)
    }

    private fun ownRules(): List<RuleDef> = grammar.rules.values.filter { it.isOwn }
}

/** 1 文字ぶんの条件。[range] が null ならどの文字でもいい。 */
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
