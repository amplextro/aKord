// Uses rules from another module (a compiled library). The generated code calls the library's matcher functions directly
// MODULE: lib
// FILE: lib.kt
package lib

import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun digit(): Rule = charIn('0'..'9')
    fun alpha(): Rule = charIn('a'..'z')
}

@Grammar
object Number {
    @Start
    fun number(): Rule = lit('0') or charIn('1'..'9') + many(Chars.digit())
}

// MODULE: main(lib)
// FILE: main.kt
import io.github.amplextro.akord.*
import lib.Chars
import lib.Number

// Uses a library @Ruleset rule and a library @Grammar's @Start. Captures are taken with this grammar's own rules
@Grammar
object Version {
    @Start
    fun version(): Rule = major() + lit('.') + minor() + opt(lit('-') + tag())

    fun major(): Rule = Number.number()
    fun minor(): Rule = Number.number()
    fun tag(): Rule = some(Chars.alpha() or Chars.digit())

    interface Match {
        val major: String
        val minor: String
        val tag: String?
    }
}

private fun expect(name: String, actual: Any?, expected: Any?): String? =
    if (actual == expected) null else "$name: expected $expected but was $actual"

fun box(): String {
    val match = Version.matchEntire("10.0-rc1") ?: return "should match 10.0-rc1"
    val problems = listOfNotNull(
        expect("major", match.major, "10"),
        expect("minor", match.minor, "0"),
        expect("tag", match.tag, "rc1"),
        expect("leading zero", Version.matches("01.0"), false),
        expect("no tag", Version.matchEntire("1.2")?.tag, null),
        expect("interpreter", Version.version().matches("10.0-rc1"), true),
    )
    return problems.joinToString("\n").ifEmpty { "OK" }
}
