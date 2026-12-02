package sample.grammars

import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun digit(): Rule = charIn('0'..'9')
    fun alpha(): Rule = charIn('a'..'z') or charIn('A'..'Z')
    fun hexDigit(): Rule = digit() or charIn('a'..'f') or charIn('A'..'F')
}
