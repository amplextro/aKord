package io.github.amplextro.akord

/**
 * キャプチャの記録。生成された `matchEntire` が使う。
 *
 * キャプチャする規則がマッチするたびに「どの規則が、どこからどこまで」を積む。選択の前の選択肢が失敗したときや、
 * 繰り返しの最後の 1 回が失敗したときは、その間に積んだ分を [truncate] で巻き戻す。
 * 判定が全体で成功したあとに残っているものが、最終的に採用されたマッチ。
 *
 * [key] はキャプチャする規則の完全修飾名（`lib.Uri.authority`）。クラスパスの中で一意なので、別モジュールの規則の記録が
 * 混ざってもぶつからない。生成コードの文字列定数なので JVM で intern されていて、比較はほぼ参照の比較で済む。
 */
@AkordInternalApi
public class CaptureLog {
    private var keys = arrayOfNulls<String>(16)
    private var starts = IntArray(16)
    private var ends = IntArray(16)

    public var size: Int = 0
        private set

    public fun add(key: String, start: Int, end: Int) {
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

    public fun truncate(size: Int) {
        this.size = size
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

// 生成された判定関数は、記録を取らない `matches` からも呼ばれる（そのときの記録は null）。
// 分岐を生成コードに書かずに済むよう、null なら何もしない版を用意している。

/** 巻き戻す位置。 */
@AkordInternalApi
public fun CaptureLog?.mark(): Int = this?.size ?: 0

@AkordInternalApi
public fun CaptureLog?.reset(mark: Int) {
    this?.truncate(mark)
}

@AkordInternalApi
public fun CaptureLog?.record(key: String, start: Int, end: Int) {
    this?.add(key, start, end)
}
