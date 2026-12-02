// Recursive grammars and references across objects
import io.github.amplextro.akord.*

@Grammar
object Arithmetic {
    @Start
    fun expr(): Rule = term() + many((lit('+') or lit('-')) + term())

    fun term(): Rule = factor() + many((lit('*') or lit('/')) + factor())

    fun factor(): Rule = number() or lit('(') + expr() + lit(')')

    fun number(): Rule = some(charIn('0'..'9'))
}

@Grammar
object Parens {
    @Start
    fun balanced(): Rule = many(group())

    fun group(): Rule = lit('(') + balanced() + lit(')')
}

@Grammar
object Nested {
    @Start
    fun list(): Rule = lit('[') + opt(item() + many(lit(',') + item())) + lit(']')

    fun item(): Rule = Parens.balanced() + opt(list())
}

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

fun box(): String = allOk(
    differential(
        "Arithmetic", "1+*()x", 7, Arithmetic::matches, { Arithmetic.expr().matches(it) },
        extra = listOf("((1+2)*(3-4))/5", "1+2*3-4/5*(6+7)", "((((((1))))))", "(1+2"),
    ),
    differential("Parens", "()x", 10, Parens::matches, { Parens.balanced().matches(it) }),
    differential("Nested", "[](),x", 6, Nested::matches, { Nested.list().matches(it) }),
    differential(
        "VersionCode", "01.9x", 7, VersionCode::matches, { VersionCode.code().matches(it) },
        extra = listOf("1.20.3", "10.0.99", "01.2.3", "1.2.3.4"),
    ),
    differential("Uri", "a1:+.Z", 5, Uri::matches, { Uri.uri().matches(it) }),
    differential(
        "HttpsUrl", "hts:/", 6, HttpsUrl::matches, { HttpsUrl.url().matches(it) },
        extra = listOf("https://example.com", "http://example.com", "https:", "https:/"),
    ),
)
