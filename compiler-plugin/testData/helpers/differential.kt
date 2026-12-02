// Shared code for the differential tests. AbstractJvmDifferentialTest adds it to each test as an extra source

/**
 * For every string of length up to [maxLength] made from the characters of [alphabet], and for [extra],
 * checks whether the generated code [generated] and the interpreter [interpreted] give the same result.
 *
 * Returns null if they agree, or a description of the first input where they disagree.
 * Accepting everything (or rejecting everything) makes the comparison nearly meaningless, so that is also a failure.
 * Put in [alphabet] both characters that appear in the grammar and characters that appear nowhere.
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

/** Combines the differential results into the return value of `box()`. */
fun allOk(vararg results: String?): String = results.filterNotNull().joinToString("\n").ifEmpty { "OK" }
