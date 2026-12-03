// Nests another grammar's Match to extract the contents of that grammar
import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun alpha(): Rule = charIn('a'..'z')

    fun digit(): Rule = charIn('0'..'9')
}

@Grammar
object Uri {
    @Start
    fun uri(): Rule = scheme() + lit("://") + authority() + opt(path())

    fun scheme(): Rule = some(Chars.alpha())
    fun authority(): Rule = some(Chars.alpha() or lit('.'))
    fun path(): Rule = some(lit('/') + many(Chars.alpha()))

    interface Match {
        val scheme: String
        val authority: String
        val path: String?
    }
}

// Uri decides what to expose with its own Match. HttpsUrl borrows it
@Grammar
object HttpsUrl {
    @Start
    fun url(): Rule = ahead(lit("https://")) + uri()

    fun uri(): Rule = Uri.uri()

    interface Match {
        val uri: Uri.Match
    }
}

@Grammar
object Param {
    @Start
    fun param(): Rule = key() + lit('=') + value()

    fun key(): Rule = some(Chars.alpha())
    fun value(): Rule = many(Chars.alpha() or Chars.digit())

    interface Match {
        val key: String
        val value: String
    }
}

// A nested Match looks only within the range its rule matched. Each item gets its own key and value
@Grammar
object Query {
    @Start
    fun query(): Rule = item() + many(lit('&') + item()) + opt(lit('#') + fragment())

    fun item(): Rule = Param.param()
    fun fragment(): Rule = Param.param()

    interface Match {
        val item: List<Param.Match>
        val fragment: Param.Match?
    }
}

@Grammar
object Field {
    @Start
    fun field(): Rule = text() + lit(';')

    fun text(): Rule = many(Chars.alpha())

    interface Match {
        val text: String
    }
}

// An empty text starts where the field before it ends. Each cell still gets only its own text
@Grammar
object Row {
    @Start
    fun row(): Rule = some(cell())

    fun cell(): Rule = Field.field()

    interface Match {
        val cell: List<Field.Match>
    }
}

private fun expect(name: String, actual: Any?, expected: Any?): String? =
    if (actual == expected) null else "$name: expected $expected but was $actual"

fun box(): String {
    val url = HttpsUrl.matchEntire("https://example.com/a/b") ?: return "HttpsUrl should match"
    val query = Query.matchEntire("a=1&bc=&d=x2#f=9") ?: return "Query should match"
    val noFragment = Query.matchEntire("a=1") ?: return "Query should match a=1"
    val problems = listOfNotNull(
        expect("scheme", url.uri.scheme, "https"),
        expect("authority", url.uri.authority, "example.com"),
        expect("path", url.uri.path, "/a/b"),
        expect("not https", HttpsUrl.matchEntire("http://example.com"), null),
        expect("keys", query.item.map { it.key }, listOf("a", "bc", "d")),
        expect("values", query.item.map { it.value }, listOf("1", "", "x2")),
        expect("fragment", query.fragment?.let { it.key to it.value }, "f" to "9"),
        expect("no fragment", noFragment.fragment, null),
        expect("empty after", Row.matchEntire("a;;")?.cell?.map { it.text }, listOf("a", "")),
        expect("empty before", Row.matchEntire(";a;")?.cell?.map { it.text }, listOf("", "a")),
        expect("all empty", Row.matchEntire(";;;")?.cell?.map { it.text }, listOf("", "", "")),
    )
    return problems.joinToString("\n").ifEmpty { "OK" }
}
