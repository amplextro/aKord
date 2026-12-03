package io.github.amplextro.akord.compiler.grammar

/**
 * The range `[min, max]` of how many times a rule matches in one matching run.
 *
 * Deciding the capture type (`String` / `String?` / `List<String>`) only needs to distinguish 0, 1, and 2 or more,
 * so everything 2 or more is folded into [MANY]. With finitely many values, the fixed-point computation always terminates,
 * even for recursive grammars.
 */
internal data class MatchCount(val min: Int, val max: Int) {
    /** Match one after the other (`a + b`). */
    operator fun plus(other: MatchCount) = MatchCount(saturate(min + other.min), saturate(max + other.max))

    /** Either one (`a or b`). */
    fun join(other: MatchCount) = MatchCount(minOf(min, other.min), maxOf(max, other.max))

    /** Repeat the body [repeatMin] to [repeatMax] times (no upper bound if null). */
    fun repeated(repeatMin: Int, repeatMax: Int?) = MatchCount(
        saturate(min.toLong() * repeatMin),
        when {
            max == 0 -> 0
            repeatMax == null -> MANY
            else -> saturate(max.toLong() * repeatMax)
        },
    )

    /** The narrowest type that can hold this count. */
    val narrowestType: CaptureType
        get() = when {
            min == 1 && max == 1 -> CaptureType.SINGLE
            max <= 1 -> CaptureType.OPTIONAL
            else -> CaptureType.LIST
        }

    fun fitsIn(type: CaptureType): Boolean = when (type) {
        CaptureType.SINGLE -> min == 1 && max == 1
        CaptureType.OPTIONAL -> max <= 1
        CaptureType.LIST -> true
    }

    /** For diagnostic messages. */
    fun describe(): String = when {
        max == 0 -> "0 times"
        min == 1 && max == 1 -> "exactly once"
        max == 1 -> "at most once"
        min == 0 -> "any number of times"
        min == 1 -> "at least once"
        else -> "more than once"
    }

    companion object {
        const val MANY = 2
        val ZERO = MatchCount(0, 0)
        val ONCE = MatchCount(1, 1)

        private fun saturate(n: Int) = minOf(n, MANY)

        // A count written in a grammar can be as large as an Int, and a product that wraps around would look like a small count
        private fun saturate(n: Long) = minOf(n, MANY.toLong()).toInt()
    }
}

/** Shape of a capture property's type. The element is `String` or the `Match` of a nested grammar. */
internal enum class CaptureType {
    SINGLE,
    OPTIONAL,
    LIST;

    /** For diagnostic messages. [element] is e.g. `String` or `Uri.Match`. */
    fun render(element: String): String = when (this) {
        SINGLE -> element
        OPTIONAL -> "$element?"
        LIST -> "List<$element>"
    }
}
