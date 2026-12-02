// Combines @Ruleset parts, embedding of another grammar, and narrowing with lookahead
import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun digit(): Rule = charIn('0'..'9')

    fun alpha(): Rule = charIn('a'..'z') or charIn('A'..'Z')
}

@Grammar
object VersionCode {
    @Start
    fun code(): Rule = number() + (lit('.') + number()) * 2

    fun number(): Rule = lit('0') or charIn('1'..'9') + many(Chars.digit())
}

@Grammar
object SemVer {
    @Start
    fun version(): Rule = VersionCode.code() + opt(lit('-') + identifiers()) + opt(lit('+') + identifiers())

    fun identifiers(): Rule = identifier() + many(lit('.') + identifier())

    fun identifier(): Rule = some(Chars.alpha() or Chars.digit() or lit('-'))
}

@Grammar
object Uri {
    @Start
    fun uri(): Rule = scheme() + lit(':') + some(anyChar())

    fun scheme(): Rule = Chars.alpha() + many(Chars.alpha() or Chars.digit() or lit('+') or lit('-') or lit('.'))
}

@Grammar
object HttpsUrl {
    @Start
    fun url(): Rule = ahead(lit("https://")) + Uri.uri()
}

private fun check(name: String, matches: (String) -> Boolean, accepted: List<String>, rejected: List<String>): String? =
    accepted.firstOrNull { !matches(it) }?.let { "$name should match: \"$it\"" }
        ?: rejected.firstOrNull { matches(it) }?.let { "$name should not match: \"$it\"" }

fun box(): String {
    return check("VersionCode", VersionCode::matches, listOf("0.0.0", "1.20.3"), listOf("1.2", "01.2.3", "1.2.3.4"))
        ?: check("SemVer", SemVer::matches, listOf("1.2.3", "1.2.3-rc.1", "1.2.3+build.5", "1.2.3-a+b"), listOf("1.2.3-", "1.2.3+", "v1.2.3"))
        ?: check("Uri", Uri::matches, listOf("https://example.com", "mailto:a@b"), listOf("://x", "1http:x"))
        ?: check("HttpsUrl", HttpsUrl::matches, listOf("https://example.com"), listOf("http://example.com", "mailto:a@b"))
        // @Ruleset rules can also be matched on their own with Rule.matches
        ?: check("Chars.digit", { Chars.digit().matches(it) }, listOf("7"), listOf("a", "77"))
        ?: "OK"
}
