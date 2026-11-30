package io.github.amplextro.akord

/**
 * キャプチャの記録。生成された `matchEntire` が使う。
 *
 * キャプチャする規則がマッチするたびに「どの規則が、どこからどこまで」を積む。選択の前の選択肢が失敗したときや、
 * 繰り返しの最後の 1 回が失敗したときは、その間に積んだ分を [truncate] で巻き戻す。
 * 判定が全体で成功したあとに残っているものが、最終的に採用されたマッチ。
 *
 * [id] はキャプチャする規則ごとにコンパイラプラグインが振る番号（モジュールの中で一意）。
 */
@AkordInternalApi
public class CaptureLog {
    private var ids = IntArray(16)
    private var starts = IntArray(16)
    private var ends = IntArray(16)

    public var size: Int = 0
        private set

    public fun add(id: Int, start: Int, end: Int) {
        if (size == ids.size) {
            ids = ids.copyOf(size * 2)
            starts = starts.copyOf(size * 2)
            ends = ends.copyOf(size * 2)
        }
        ids[size] = id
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

    /** 規則 [id] がマッチした部分を、入力の中の位置の順に。同じ位置から始まるなら長いほう（外側）が先。 */
    public fun all(id: Int, input: CharSequence, from: Int, to: Int): List<String> =
        spans(id, from, to).map { input.substring(starts[it], ends[it]) }

    /** 0 回か 1 回。回数はコンパイル時に検査済み。 */
    public fun optional(id: Int, input: CharSequence, from: Int, to: Int): String? =
        atMostOne(id, all(id, input, from, to))

    /** ちょうど 1 回。回数はコンパイル時に検査済み。 */
    public fun single(id: Int, input: CharSequence, from: Int, to: Int): String =
        optional(id, input, from, to) ?: error("aKord: capture $id did not match")

    /** 入れ子の `Match`。規則 [id] がマッチした範囲ごとに [create] で作る。 */
    public fun <T> nestedAll(id: Int, from: Int, to: Int, create: (Int, Int) -> T): List<T> =
        spans(id, from, to).map { create(starts[it], ends[it]) }

    public fun <T> nestedOptional(id: Int, from: Int, to: Int, create: (Int, Int) -> T): T? =
        atMostOne(id, nestedAll(id, from, to, create))

    public fun <T> nestedSingle(id: Int, from: Int, to: Int, create: (Int, Int) -> T): T =
        nestedOptional(id, from, to, create) ?: error("aKord: capture $id did not match")

    private fun spans(id: Int, from: Int, to: Int): List<Int> =
        (0 until size).filter { ids[it] == id && from <= starts[it] && ends[it] <= to }
            .sortedWith(compareBy<Int> { starts[it] }.thenByDescending { ends[it] })

    private fun <T> atMostOne(id: Int, found: List<T>): T? {
        check(found.size <= 1) { "aKord: capture $id matched ${found.size} times" }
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
public fun CaptureLog?.record(id: Int, start: Int, end: Int) {
    this?.add(id, start, end)
}
