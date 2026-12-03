package io.github.amplextro.akord

/**
 * State for one matching run. Generated matcher functions (`ruleName$match`) receive it and pass it on to the rules they call.
 *
 * It holds two things.
 *
 * - Capture records: each time a capturing rule matches, pushes "which rule, from where to where".
 *   When an earlier alternative of a choice fails, or the last iteration of a repetition fails, [reset] rolls back what was pushed in
 *   between. What remains after the whole matching succeeds is the match that was finally taken. `matches` does not record
 *   ([recording] is false)
 * - Memo: for [Memoize] rules, "the result of trying from this position". When tried again at the same position, the result is
 *   returned without matching
 *
 * Both are keyed by the rule's fully qualified name (`lib.Uri.authority`). It is unique on the classpath, so rules from other modules
 * do not collide.
 * The keys are string constants in generated code, so they are interned on the JVM and comparison is mostly a reference comparison.
 *
 * A rule pushes its record when it finishes, after the records of the rules it called. So the records pushed while a rule matched
 * are the ones right before its own, starting at the [mark] taken when the rule began. Each record remembers that mark, which makes
 * the records a tree: "what matched inside this match" is a range of records, with no need to compare positions in the input.
 * (Positions cannot tell: a match of length 0 at the boundary of two matches is inside both of their ranges.)
 *
 * While matching, the records of a memoized result are kept as one entry, a group, and the memo of an enclosing rule refers to
 * that group instead of copying its records (see [memoize]). [finish] replaces the groups with their records, once, when the
 * matching is over. Only then can the records be read.
 */
@AkordInternalApi
public class MatchState(private val recording: Boolean) {
    /**
     * For a record, its rule. While matching, an entry can also be a group: the [Memoized] it stands for.
     *
     * `matches` creates a state for every call and never records, so that state gets no room for records.
     */
    private var keys = arrayOfNulls<Any>(if (recording) INITIAL_CAPACITY else 0)
    private var starts = IntArray(keys.size)
    private var ends = IntArray(keys.size)

    /** For each record, the index of the first entry pushed inside it (its own index if there is none). */
    private var firsts = IntArray(keys.size)

    /** Number of pushed entries. */
    private var size = 0

    /**
     * Whether a group has been pushed, even one that was rolled back since. Then the entries may not all be records, and
     * [finish] has to run before they are read.
     */
    private var grouped = false

    /** The position to roll back to. */
    public fun mark(): Int = size

    public fun reset(mark: Int) {
        size = mark
    }

    /** Pushes that rule [key] matched [start]..[end]. [mark] is the [mark] taken when the rule began to match. */
    public fun record(key: String, start: Int, end: Int, mark: Int) {
        if (!recording) return
        push(key, start, end, mark)
    }

    private fun push(entry: Any, start: Int, end: Int, first: Int) {
        if (size == keys.size) {
            // Not just twice the size: arrays without any room would stay that way
            val capacity = maxOf(INITIAL_CAPACITY, size * 2)
            keys = keys.copyOf(capacity)
            starts = starts.copyOf(capacity)
            ends = ends.copyOf(capacity)
            firsts = firsts.copyOf(capacity)
        }
        keys[size] = entry
        starts[size] = start
        ends[size] = end
        firsts[size] = first
        size++
    }

    /** Rule -> position -> result. */
    private val memo = HashMap<String, HashMap<Int, Memoized>>()

    /**
     * The end position, and the entries pushed while the rule matched: records, and the groups of the memoized rules it called.
     * Positions in the input are absolute. [firsts] cannot be indexes, because the records land somewhere else each time the
     * result is used: they count records from the first record of this result, with every group inside replaced by its records.
     *
     * @param length the number of records, with every group inside replaced by its records
     */
    private class Memoized(
        val end: Int,
        val keys: Array<Any?>,
        val starts: IntArray,
        val ends: IntArray,
        val firsts: IntArray,
        val length: Int,
    )

    /** Every failure is the same: it ends nowhere and has no records. Not created for a state that never memoizes one. */
    private var failure: Memoized? = null

    /**
     * If the result of trying rule [key] from [pos] is memoized, returns the end position (-1 on failure) and pushes the records
     * pushed at that time, as one group.
     * Otherwise returns [NOT_MEMOIZED].
     */
    public fun recall(key: String, pos: Int): Int {
        val memoized = memo[key]?.get(pos) ?: return NOT_MEMOIZED
        if (memoized.length > 0) pushGroup(memoized)
        return memoized.end
    }

    /**
     * Memoizes the result [end] of trying rule [key] from [pos], together with the entries pushed since [mark].
     *
     * Those entries move into the memoized result, and one group takes their place. So when an enclosing rule is memoized in
     * turn, it keeps a reference to this result, and each entry is copied once. Copying the records themselves instead would
     * copy them again at every level of a recursive rule: memory, and the time to push them again, would grow with the square
     * of the depth.
     *
     * After a failure nothing is kept. What the rule pushed before it failed is still there, as it is for a rule that is not
     * memoized, and whatever handles the failure (a choice, a repetition, a lookahead) rolls it back.
     */
    public fun memoize(key: String, pos: Int, end: Int, mark: Int) {
        val memoized = when {
            end < 0 -> failure ?: Memoized(end, NOTHING, NO_INTS, NO_INTS, NO_INTS, 0).also { failure = it }
            size == mark -> Memoized(end, NOTHING, NO_INTS, NO_INTS, NO_INTS, 0)
            else -> collect(end, mark).also {
                size = mark
                pushGroup(it)
            }
        }
        memo.getOrPut(key) { HashMap() }[pos] = memoized
    }

    private fun pushGroup(group: Memoized) {
        // A group has no position and nothing inside it, but `collect` looks up the first entry of every entry
        push(group, 0, 0, size)
        grouped = true
    }

    /** Copies the entries pushed since [mark] into a result. */
    private fun collect(end: Int, mark: Int): Memoized {
        val count = size - mark
        // How many records come before each entry, with the groups replaced by their records
        val offsets = IntArray(count)
        var length = 0
        for (i in 0 until count) {
            offsets[i] = length
            val entry = keys[mark + i]
            length += if (entry is Memoized) entry.length else 1
        }
        return Memoized(
            end,
            keys.copyOfRange(mark, size),
            starts.copyOfRange(mark, size),
            ends.copyOfRange(mark, size),
            IntArray(count) { offsets[firsts[mark + it] - mark] },
            length,
        )
    }

    /**
     * Ends the matching: replaces every group with its records, and returns the number of records. `matchEntire` calls it when
     * the start rule has matched, and the `Match` reads the records `0` until that number.
     *
     * The memo is dropped here. The `Match` holds this state for as long as it lives, and must not keep alive the results of
     * everything that was tried.
     */
    public fun finish(): Int {
        memo.clear()
        failure = null
        if (!grouped) return size
        grouped = false
        // The groups that were rolled back are still in the array, after the entries in use. They are results too
        keys.fill(null, size, keys.size)
        // Often every group was pushed by something that was rolled back (a lookahead, an alternative that failed): the entries
        // are all records then, and stay where they are
        if ((0 until size).none { keys[it] is Memoized }) return size
        val all = collect(0, 0)
        keys = arrayOfNulls(all.length)
        starts = IntArray(all.length)
        ends = IntArray(all.length)
        firsts = IntArray(all.length)
        size = 0
        expand(all)
        return size
    }

    /**
     * Pushes the records of [all], with the records of every group inside it in the place of that group.
     *
     * A loop with its own stack, not a recursive function: groups are nested as deep as the rules recursed, and running out of
     * stack here would fail a match that has already succeeded.
     */
    private fun expand(all: Memoized) {
        var groups = arrayOfNulls<Memoized>(INITIAL_CAPACITY)
        // For each group being copied: the next entry to copy, and the index its first record got
        var nexts = IntArray(INITIAL_CAPACITY)
        var bases = IntArray(INITIAL_CAPACITY)
        var depth = 0
        groups[0] = all
        while (depth >= 0) {
            val group = groups[depth]!!
            val next = nexts[depth]
            if (next == group.keys.size) {
                depth--
                continue
            }
            nexts[depth] = next + 1
            val entry = group.keys[next]
            if (entry is Memoized) {
                depth++
                if (depth == groups.size) {
                    groups = groups.copyOf(depth * 2)
                    nexts = nexts.copyOf(depth * 2)
                    bases = bases.copyOf(depth * 2)
                }
                groups[depth] = entry
                nexts[depth] = 0
                bases[depth] = size
            } else {
                keys[size] = entry
                starts[size] = group.starts[next]
                ends[size] = group.ends[next]
                firsts[size] = bases[depth] + group.firsts[next]
                size++
            }
        }
    }

    // Every read is made for one `Match`, and looks only at the records [from] until [to] (indexes of records, not positions in
    // the input): the records pushed inside one match. The result of `matchEntire` looks at all of them, and a nested `Match`
    // (`val uri: Uri.Match`) at the records pushed inside the match of its rule.
    //
    // `nested` are the keys of the rules that this `Match` captures as a nested `Match`. What was pushed inside a match of one of
    // them belongs to that nested `Match`, so the read skips it. Otherwise a grammar that nests its own `Match` (a tree) would see
    // the captures of every level at once: the same keys appear at every level.

    /**
     * The parts that rule [key] matched, in order of position in the input. A match comes before the matches inside it
     * (a recursive rule).
     */
    public fun all(key: String, input: CharSequence, from: Int, to: Int, vararg nested: String): List<String> =
        texts(key, input, from, to, nested)

    /** Zero or one. The count has been checked at compile time. */
    public fun optional(key: String, input: CharSequence, from: Int, to: Int, vararg nested: String): String? =
        atMostOne(key, texts(key, input, from, to, nested))

    /** Exactly one. The count has been checked at compile time. */
    public fun single(key: String, input: CharSequence, from: Int, to: Int, vararg nested: String): String =
        atMostOne(key, texts(key, input, from, to, nested)) ?: error("aKord: capture $key did not match")

    /** Nested `Match`es. Creates one with [create] for each match of rule [key], from the range of the records pushed inside it. */
    public fun <T> nestedAll(key: String, from: Int, to: Int, vararg nested: String, create: (Int, Int) -> T): List<T> =
        matches(key, from, to, nested, create)

    public fun <T> nestedOptional(key: String, from: Int, to: Int, vararg nested: String, create: (Int, Int) -> T): T? =
        atMostOne(key, matches(key, from, to, nested, create))

    public fun <T> nestedSingle(key: String, from: Int, to: Int, vararg nested: String, create: (Int, Int) -> T): T =
        atMostOne(key, matches(key, from, to, nested, create)) ?: error("aKord: capture $key did not match")

    // The readers share these two instead of calling each other: passing a vararg on would copy the array each time

    private fun texts(key: String, input: CharSequence, from: Int, to: Int, nested: Array<out String>): List<String> =
        spans(key, from, to, nested).map { input.substring(starts[it], ends[it]) }

    private fun <T> matches(key: String, from: Int, to: Int, nested: Array<out String>, create: (Int, Int) -> T): List<T> =
        spans(key, from, to, nested).map { create(firsts[it], it) }

    /**
     * The records of rule [key] in [from] until [to] that are not inside a record of one of [nested].
     *
     * Walks backwards: a record comes after the records pushed inside it, and knows where they begin ([firsts]), so the inside
     * of a nested one is jumped over in one step.
     */
    private fun spans(key: String, from: Int, to: Int, nested: Array<out String>): List<Int> {
        // A group is not a record of any rule: reading now would leave out what is inside the groups, without any sign of it
        check(!grouped) { "aKord: captures were read before the match was finished" }
        val found = ArrayList<Int>()
        var i = to - 1
        while (i >= from) {
            val recorded = keys[i]
            if (recorded == key) found.add(i)
            // `firsts[i]` is `i` itself when nothing is inside, so this always moves on
            i = if (nested.any { it == recorded }) firsts[i] - 1 else i - 1
        }
        return found.sortedWith(Comparator { a, b -> outerFirst(a, b) })
    }

    /**
     * Records are in the order the matches finished: in order of position, but an enclosing match after the ones inside it.
     * This order moves each enclosing match before them (the tree in pre-order), and leaves the rest as it is.
     */
    private fun outerFirst(a: Int, b: Int): Int = when {
        a == b -> 0
        a < b -> if (firsts[b] <= a) 1 else -1
        else -> if (firsts[a] <= b) -1 else 1
    }

    private fun <T> atMostOne(key: String, found: List<T>): T? {
        check(found.size <= 1) { "aKord: capture $key matched ${found.size} times" }
        return found.singleOrNull()
    }
}

// Top level and not in a companion object: a companion, even a private one, would show up in the public ABI of MatchState
private const val INITIAL_CAPACITY = 16

// Shared by every memoized result without records. Most results are like that: failures, and rules that capture nothing
private val NOTHING = arrayOfNulls<Any>(0)
private val NO_INTS = IntArray(0)

/** The value [MatchState.recall] returns for "not memoized". It overlaps neither success (0 or more) nor failure (-1). */
@AkordInternalApi
public const val NOT_MEMOIZED: Int = -2
