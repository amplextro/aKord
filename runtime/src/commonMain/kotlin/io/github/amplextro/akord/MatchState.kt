package io.github.amplextro.akord

/**
 * 判定 1 回分の状態。生成された判定関数（`規則名$match`）が受け取って、呼ぶ規則にそのまま渡す。
 *
 * 持っているのは 2 つ。
 *
 * - キャプチャの記録: キャプチャする規則がマッチするたびに「どの規則が、どこからどこまで」を積む。
 *   選択の前の選択肢が失敗したときや、繰り返しの最後の 1 回が失敗したときは、その間に積んだ分を [reset] で巻き戻す。
 *   判定が全体で成功したあとに残っているものが、最終的に採用されたマッチ。`matches` は記録しない（[recording] が false）
 * - メモ: [Memoize] の規則の「この位置から試した結果」。同じ位置でもう一度試されたら、判定せずに結果を返す
 *
 * キーはどちらも規則の完全修飾名（`lib.Uri.authority`）。クラスパスの中で一意なので、別モジュールの規則が混ざってもぶつからない。
 * 生成コードの文字列定数なので JVM で intern されていて、比較はほぼ参照の比較で済む。
 */
@AkordInternalApi
public class MatchState(private val recording: Boolean) {
    private var keys = arrayOfNulls<String>(16)
    private var starts = IntArray(16)
    private var ends = IntArray(16)

    /** 積んである記録の数。 */
    public var size: Int = 0
        private set

    /** 巻き戻す位置。 */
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

    /** 規則 → 位置 → 結果。 */
    private val memo = HashMap<String, HashMap<Int, Memoized>>()

    /** 終わりの位置と、そのとき積んだ記録。記録は位置が絶対値なので、そのまま積み直せる。 */
    private class Memoized(val end: Int, val keys: Array<String?>, val starts: IntArray, val ends: IntArray)

    /**
     * 規則 [key] を [pos] から試した結果を覚えていれば、終わりの位置（失敗なら -1）を返し、そのとき積んだ記録を積み直す。
     * 覚えていなければ [NOT_MEMOIZED]。
     */
    public fun recall(key: String, pos: Int): Int {
        val memoized = memo[key]?.get(pos) ?: return NOT_MEMOIZED
        for (i in memoized.keys.indices) record(memoized.keys[i]!!, memoized.starts[i], memoized.ends[i])
        return memoized.end
    }

    /** 規則 [key] を [pos] から試した結果 [end] と、[mark] 以降に積んだ記録を覚える。 */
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

    // 読み出しはどれも [from]〜[to] の範囲の中の記録だけを見る。
    // `matchEntire` の結果は入力全体を、入れ子の `Match`（`val uri: Uri.Match`）はその規則がマッチした範囲を見る。
    // 記録は 1 本にまとまっているので、範囲で絞れば「その呼び出しの中で起きたマッチ」になる。

    /** 規則 [key] がマッチした部分を、入力の中の位置の順に。同じ位置から始まるなら長いほう（外側）が先。 */
    public fun all(key: String, input: CharSequence, from: Int, to: Int): List<String> =
        spans(key, from, to).map { input.substring(starts[it], ends[it]) }

    /** 0 回か 1 回。回数はコンパイル時に検査済み。 */
    public fun optional(key: String, input: CharSequence, from: Int, to: Int): String? =
        atMostOne(key, all(key, input, from, to))

    /** ちょうど 1 回。回数はコンパイル時に検査済み。 */
    public fun single(key: String, input: CharSequence, from: Int, to: Int): String =
        optional(key, input, from, to) ?: error("aKord: capture $key did not match")

    /** 入れ子の `Match`。規則 [key] がマッチした範囲ごとに [create] で作る。 */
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

/** [MatchState.recall] が「覚えていない」を表す値。成功（0 以上）とも失敗（-1）とも重ならない。 */
@AkordInternalApi
public const val NOT_MEMOIZED: Int = -2
