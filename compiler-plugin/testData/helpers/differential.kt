// 差分テストの共通部分。AbstractJvmDifferentialTest が各テストに追加のソースとして足す

/**
 * [alphabet] の文字を並べてできる長さ [maxLength] までのすべての文字列と [extra] について、
 * 生成コード [generated] とインタプリタ [interpreted] の結果が一致するかを見る。
 *
 * 一致したら null、食い違ったら最初に食い違った入力の説明を返す。
 * 全部受理（または全部拒否）だと比べた意味が薄いので、それも失敗にする。
 * [alphabet] には文法に出てくる文字と、どこにも出てこない文字を混ぜておく。
 */
fun differential(
    name: String,
    alphabet: String,
    maxLength: Int,
    generated: (String) -> Boolean,
    interpreted: (String) -> Boolean,
    extra: List<String> = emptyList(),
): String? {
    var accepted = 0
    var rejected = 0
    fun check(input: String): String? {
        val byGenerated = generated(input)
        val byInterpreter = interpreted(input)
        if (byGenerated != byInterpreter) {
            return "$name: \"$input\" generated=$byGenerated interpreted=$byInterpreter"
        }
        if (byGenerated) accepted++ else rejected++
        return null
    }

    for (input in extra) check(input)?.let { return it }
    var layer = listOf("")
    for (length in 0..maxLength) {
        for (input in layer) check(input)?.let { return it }
        if (length < maxLength) layer = layer.flatMap { prefix -> alphabet.map { prefix + it } }
    }
    if (accepted == 0 || rejected == 0) return "$name: not informative (accepted=$accepted, rejected=$rejected)"
    return null
}

/** 差分の結果をまとめて `box()` の戻り値にする。 */
fun allOk(vararg results: String?): String = results.filterNotNull().joinToString("\n").ifEmpty { "OK" }
