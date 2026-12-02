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
 */
@AkordInternalApi
public class MatchState(private val recording: Boolean) {
    private var keys = arrayOfNulls<String>(16)
    private var starts = IntArray(16)
    private var ends = IntArray(16)

    /** Number of pushed records. */
    private var size = 0

    /** The position to roll back to. */
    public fun mark(): Int = size

    public fun reset(mark: Int) {
        size = mark
    }

    public fun record(key: String, start: Int, end: Int) {
        if (!recording) return
        if (size == keys.size) {
            keys = keys.copyOf(size * 2)
            starts = starts.copyOf(size * 2)
            ends = ends.copyOf(size * 2)
        }
        keys[size] = key
        starts[size] = start
        ends[size] = end
        size++
    }

    /** Rule -> position -> result. */
    private val memo = HashMap<String, HashMap<Int, Memoized>>()

    /** The end position and the records pushed at that time. Record positions are absolute, so they can be pushed again as is. */
    private class Memoized(val end: Int, val keys: Array<String?>, val starts: IntArray, val ends: IntArray)

    /**
     * If the result of trying rule [key] from [pos] is memoized, returns the end position (-1 on failure) and pushes again the records
     * pushed at that time.
     * Otherwise returns [NOT_MEMOIZED].
     */
    public fun recall(key: String, pos: Int): Int {
        val memoized = memo[key]?.get(pos) ?: return NOT_MEMOIZED
        for (i in memoized.keys.indices) record(memoized.keys[i]!!, memoized.starts[i], memoized.ends[i])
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
        )
        memo.getOrPut(key) { HashMap() }[pos] = memoized
    }

    // Every read looks only at the records within [from] to [to].
    // The result of `matchEntire` looks at the whole input, and a nested `Match` (`val uri: Uri.Match`) at the range that its rule matched.
    // The records are kept in a single list, so narrowing by range gives "the matches that happened inside that call".

    /**
     * The parts that rule [key] matched, in order of position in the input. Of those starting at the same position, the longer (outer)
     * one comes first.
     */
    public fun all(key: String, input: CharSequence, from: Int, to: Int): List<String> =
        spans(key, from, to).map { input.substring(starts[it], ends[it]) }

    /** Zero or one. The count has been checked at compile time. */
    public fun optional(key: String, input: CharSequence, from: Int, to: Int): String? =
        atMostOne(key, all(key, input, from, to))

    /** Exactly one. The count has been checked at compile time. */
    public fun single(key: String, input: CharSequence, from: Int, to: Int): String =
        optional(key, input, from, to) ?: error("aKord: capture $key did not match")

    /** Nested `Match`es. Creates one with [create] for each range that rule [key] matched. */
    public fun <T> nestedAll(key: String, from: Int, to: Int, create: (Int, Int) -> T): List<T> =
        spans(key, from, to).map { create(starts[it], ends[it]) }

    public fun <T> nestedOptional(key: String, from: Int, to: Int, create: (Int, Int) -> T): T? =
        atMostOne(key, nestedAll(key, from, to, create))

    public fun <T> nestedSingle(key: String, from: Int, to: Int, create: (Int, Int) -> T): T =
        nestedOptional(key, from, to, create) ?: error("aKord: capture $key did not match")

    private fun spans(key: String, from: Int, to: Int): List<Int> =
        (0 until size).filter { keys[it] == key && from <= starts[it] && ends[it] <= to }
            .sortedWith(compareBy<Int> { starts[it] }.thenByDescending { ends[it] })

    private fun <T> atMostOne(key: String, found: List<T>): T? {
        check(found.size <= 1) { "aKord: capture $key matched ${found.size} times" }
        return found.singleOrNull()
    }
}

/** The value [MatchState.recall] returns for "not memoized". It overlaps neither success (0 or more) nor failure (-1). */
@AkordInternalApi
public const val NOT_MEMOIZED: Int = -2
