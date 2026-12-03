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
 */
@AkordInternalApi
public class MatchState(private val recording: Boolean) {
    // `matches` creates a state for every call and never records, so that state gets no room for records
    private var keys = arrayOfNulls<String>(if (recording) INITIAL_CAPACITY else 0)
    private var starts = IntArray(keys.size)
    private var ends = IntArray(keys.size)

    /** For each record, the index of the first record pushed inside it (its own index if there is none). */
    private var firsts = IntArray(keys.size)

    /** Number of pushed records. */
    private var size = 0

    /** The position to roll back to. */
    public fun mark(): Int = size

    public fun reset(mark: Int) {
        size = mark
    }

    /** Pushes that rule [key] matched [start]..[end]. [mark] is the [mark] taken when the rule began to match. */
    public fun record(key: String, start: Int, end: Int, mark: Int) {
        if (!recording) return
        if (size == keys.size) {
            keys = keys.copyOf(size * 2)
            starts = starts.copyOf(size * 2)
            ends = ends.copyOf(size * 2)
            firsts = firsts.copyOf(size * 2)
        }
        keys[size] = key
        starts[size] = start
        ends[size] = end
        firsts[size] = mark
        size++
    }

    /** Rule -> position -> result. */
    private val memo = HashMap<String, HashMap<Int, Memoized>>()

    /**
     * The end position and the records pushed at that time. Positions in the input are absolute, so they can be pushed again as is.
     * [firsts] are relative to the first of these records, because the records land at another index when pushed again.
     */
    private class Memoized(val end: Int, val keys: Array<String?>, val starts: IntArray, val ends: IntArray, val firsts: IntArray)

    /**
     * If the result of trying rule [key] from [pos] is memoized, returns the end position (-1 on failure) and pushes again the records
     * pushed at that time.
     * Otherwise returns [NOT_MEMOIZED].
     */
    public fun recall(key: String, pos: Int): Int {
        val memoized = memo[key]?.get(pos) ?: return NOT_MEMOIZED
        val base = size
        for (i in memoized.keys.indices) {
            record(memoized.keys[i]!!, memoized.starts[i], memoized.ends[i], base + memoized.firsts[i])
        }
        return memoized.end
    }

    /** Memoizes the result [end] of trying rule [key] from [pos], together with the records pushed since [mark]. */
    public fun memoize(key: String, pos: Int, end: Int, mark: Int) {
        val count = size - mark
        val memoized = Memoized(
            end,
            keys.copyOfRange(mark, mark + count),
            starts.copyOfRange(mark, mark + count),
            ends.copyOfRange(mark, mark + count),
            IntArray(count) { firsts[mark + it] - mark },
        )
        memo.getOrPut(key) { HashMap() }[pos] = memoized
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

/** The value [MatchState.recall] returns for "not memoized". It overlaps neither success (0 or more) nor failure (-1). */
@AkordInternalApi
public const val NOT_MEMOIZED: Int = -2
