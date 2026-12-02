package sample.grammars

import io.github.amplextro.akord.*

// The BNF from https://semver.org/ as PEG
@Grammar
object SemVer {
    @Start
    fun version(): Rule = major() + lit('.') + minor() + lit('.') + patch() +
        opt(lit('-') + preRelease()) + opt(lit('+') + build())

    fun major(): Rule = numeric()
    fun minor(): Rule = numeric()
    fun patch(): Rule = numeric()

    fun preRelease(): Rule = preReleaseId() + many(lit('.') + preReleaseId())
    fun build(): Rule = buildId() + many(lit('.') + buildId())

    // Try identifiers with a letter or '-' first. A numeric identifier cannot have a leading 0
    fun preReleaseId(): Rule = alphanumeric() or numeric()
    fun buildId(): Rule = some(identChar())

    fun alphanumeric(): Rule = many(Chars.digit()) + nonDigit() + many(identChar())
    fun numeric(): Rule = lit('0') or charIn('1'..'9') + many(Chars.digit())

    fun identChar(): Rule = Chars.digit() or nonDigit()
    fun nonDigit(): Rule = Chars.alpha() or lit('-')

    interface Match {
        val major: String
        val minor: String
        val patch: String
        val preRelease: String?
        val build: String?
    }
}
