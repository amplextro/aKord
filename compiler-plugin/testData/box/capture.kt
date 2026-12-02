// matchEntire extracts the parts that rules matched, by name
import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun digit(): Rule = charIn('0'..'9')

    fun alpha(): Rule = charIn('a'..'z')
}

@Grammar
object SemVer {
    @Start
    fun version(): Rule =
        major() + lit('.') + minor() + lit('.') + patch() + opt(lit('-') + pre()) + many(lit('+') + build())

    fun major(): Rule = number()
    fun minor(): Rule = number()
    fun patch(): Rule = number()
    fun pre(): Rule = some(Chars.alpha() or Chars.digit())
    fun build(): Rule = some(Chars.alpha() or Chars.digit())
    fun number(): Rule = lit('0') or charIn('1'..'9') + many(Chars.digit())

    interface Match {
        val version: String
        val major: String
        val minor: String
        val patch: String
        val pre: String?
        val build: List<String>
        val number: List<String>
    }
}

// If an earlier alternative of a choice gets as far as word and then fails, its records are rolled back. Otherwise word would appear twice
@Grammar
object Rollback {
    @Start
    fun start(): Rule = word() + lit('!') or word() + lit('?')

    fun word(): Rule = some(Chars.alpha())

    interface Match {
        val word: String
    }
}

// If the last iteration of a repetition gets as far as key and then fails, those records are rolled back too
@Grammar
object Keys {
    @Start
    fun list(): Rule = many(key() + lit(',')) + key()

    fun key(): Rule = some(Chars.alpha())

    interface Match {
        val key: List<String>
    }
}

// Records of a recursive rule come in input-position order (outer first)
@Grammar
object Nest {
    @Start
    fun group(): Rule = lit('(') + opt(group()) + lit(')')

    interface Match {
        val group: List<String>
    }
}

// Matches inside a lookahead are not captured. Capturing them would make scheme appear twice
@Grammar
object Url {
    @Start
    fun url(): Rule = ahead(scheme() + lit(':')) + scheme() + lit("://") + host()

    fun scheme(): Rule = some(Chars.alpha())
    fun host(): Rule = some(Chars.alpha() or lit('.'))

    interface Match {
        val scheme: String
        val host: String
    }
}

private fun expect(name: String, actual: Any?, expected: Any?): String? =
    if (actual == expected) null else "$name: expected $expected but was $actual"

fun box(): String {
    val full = SemVer.matchEntire("1.20.3-rc1+build5+x") ?: return "SemVer should match"
    val plain = SemVer.matchEntire("0.1.0") ?: return "SemVer should match 0.1.0"
    val keys = Keys.matchEntire("a,bc,d") ?: return "Keys should match"
    val nest = Nest.matchEntire("((()))") ?: return "Nest should match"
    val url = Url.matchEntire("https://example.com") ?: return "Url should match"
    val problems = listOfNotNull(
        expect("version", full.version, "1.20.3-rc1+build5+x"),
        expect("major", full.major, "1"),
        expect("minor", full.minor, "20"),
        expect("patch", full.patch, "3"),
        expect("pre", full.pre, "rc1"),
        expect("build", full.build, listOf("build5", "x")),
        expect("number", full.number, listOf("1", "20", "3")),
        expect("plain pre", plain.pre, null),
        expect("plain build", plain.build, emptyList<String>()),
        expect("rollback", Rollback.matchEntire("abc?")?.word, "abc"),
        expect("keys", keys.key, listOf("a", "bc", "d")),
        expect("nest", nest.group, listOf("((()))", "(())", "()")),
        expect("scheme", url.scheme, "https"),
        expect("host", url.host, "example.com"),
        expect("no match", SemVer.matchEntire("1.2"), null),
        expect("partial", Keys.matchEntire("a,"), null),
    )
    return problems.joinToString("\n").ifEmpty { "OK" }
}
