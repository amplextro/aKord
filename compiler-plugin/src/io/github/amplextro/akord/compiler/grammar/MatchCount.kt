package io.github.amplextro.akord.compiler.grammar

/**
 * 1 回の判定で、ある規則が何回マッチするかの範囲 `[min, max]`。
 *
 * キャプチャの型（`String` / `String?` / `List<String>`）を決めるには 0、1、2 以上の区別があれば足りるので、
 * 2 以上はすべて [MANY] にまとめる。値が有限個になるので、再帰する文法でも不動点の計算が必ず止まる。
 */
internal data class MatchCount(val min: Int, val max: Int) {
    /** 続けてマッチする（`a + b`）。 */
    operator fun plus(other: MatchCount) = MatchCount(saturate(min + other.min), saturate(max + other.max))

    /** どちらか一方（`a or b`）。 */
    fun join(other: MatchCount) = MatchCount(minOf(min, other.min), maxOf(max, other.max))

    /** 本体を [repeatMin]〜[repeatMax] 回（null なら上限なし）繰り返す。 */
    fun repeated(repeatMin: Int, repeatMax: Int?) = MatchCount(
        saturate(min * repeatMin),
        when {
            max == 0 -> 0
            repeatMax == null -> MANY
            else -> saturate(max * repeatMax)
        },
    )

    /** この回数を受け止められるいちばん狭い型。 */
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

    /** 診断メッセージ用。 */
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
    }
}

/** キャプチャのプロパティの型の形。要素は `String` か、入れ子にする文法の `Match`。 */
internal enum class CaptureType {
    SINGLE,
    OPTIONAL,
    LIST;

    /** 診断メッセージ用。[element] は `String` や `Uri.Match`。 */
    fun render(element: String): String = when (this) {
        SINGLE -> element
        OPTIONAL -> "$element?"
        LIST -> "List<$element>"
    }
}
