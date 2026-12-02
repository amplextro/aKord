package io.github.amplextro.akord

/**
 * [input] の全体がこの式にマッチするか。
 *
 * `Regex.matches` と同じく、前方一致ではなく全体一致で判定する。
 */
public fun Rule.matches(input: CharSequence): Boolean = Interpreter(input).match(this, 0) == input.length

/**
 * [input] の [pos] からこの式を試して、成功したら消費し終えた位置、失敗したら -1。
 *
 * 生成した判定関数が、別モジュール（コンパイル済みライブラリ）の規則を判定するのに使う。
 * ふだんはライブラリの判定関数を直接呼ぶが、見つからない・シグネチャが違う（aKord の古い版でコンパイルされた）ときは、
 * その規則だけインタプリタで判定する。
 */
@AkordInternalApi
public fun Rule.matchAt(input: CharSequence, pos: Int): Int = Interpreter(input).match(this, pos)

/**
 * [Rule] の木をそのまま解釈する、素朴な再帰下降の判定器。
 *
 * PEG の意味論どおり、選択は前から試して最初に成功したものを採用し、繰り返しは貪欲で戻らない。
 * なのでどの式も「どこまで消費したか」を1つ返せば足りて、バックトラックは選択と先読みの中だけで済む。
 * 結果をメモ化しない（packrat ではない）ので、選択の失敗が重なる文法では入力長に対して指数時間になりうる。
 */
private class Interpreter(private val input: CharSequence) {

    /** [pos] から [rule] を試して、成功したら消費し終えた位置を、失敗したら [FAIL] を返す。 */
    fun match(rule: Rule, pos: Int): Int = when (rule) {
        is Literal -> if (input.startsWith(rule.text, pos)) pos + rule.text.length else FAIL
        is CharIn -> if (pos < input.length && input[pos] in rule.range) pos + 1 else FAIL
        AnyChar -> if (pos < input.length) pos + 1 else FAIL
        EndOfInput -> if (pos == input.length) pos else FAIL
        is Sequence -> match(rule.first, pos).let { if (it == FAIL) FAIL else match(rule.second, it) }
        is Choice -> match(rule.first, pos).let { if (it == FAIL) match(rule.second, pos) else it }
        is Repeat -> repeat(rule, pos)
        is Lookahead -> {
            val matched = match(rule.body, pos) != FAIL
            if (matched != rule.negated) pos else FAIL
        }
        is RuleRef -> match(rule.resolved, pos)
    }

    private fun repeat(rule: Repeat, start: Int): Int {
        var pos = start
        var count = 0
        while (rule.max == null || count < rule.max) {
            val next = match(rule.body, pos)
            if (next == FAIL) break
            count++
            // 空文字列にマッチする式の繰り返しは checker が NULLABLE_REPETITION で弾くが、
            // プラグインを通さずに組み立てた木でも無限ループにはしない
            if (next == pos) {
                count = maxOf(count, rule.min)
                break
            }
            pos = next
        }
        return if (count >= rule.min) pos else FAIL
    }

    private companion object {
        const val FAIL = -1
    }
}
