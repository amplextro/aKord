// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// No errors are reported

// Ruleset: there is no start rule, and rules not used from anywhere are fine
@Ruleset
object Chars {
    fun digit(): Rule = charIn('0'..'9')

    fun alpha(): Rule = charIn('a'..'z') or charIn('A'..'Z')

    fun hex(): Rule = digit() or charIn('a'..'f')
}

@Grammar
object VersionCode {
    @Start
    fun code(): Rule = number() + (lit('.') + number()) * 2

    fun number(): Rule = lit('0') or charIn('1'..'9') + many(Chars.digit())
}

// Embedding: uses another format's @Start as a part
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
    fun uri(): Rule = scheme() + lit(':') + many(anyChar())

    fun scheme(): Rule = Chars.alpha() + many(Chars.alpha() or Chars.digit() or lit('+') or lit('-') or lit('.'))
}

// Narrowing: adds a condition with lookahead. The second half is Uri itself, so it is always a subset of Uri
@Grammar
object HttpsUrl {
    @Start
    fun url(): Rule = ahead(lit("https://")) + Uri.uri()
}

@Grammar
object Phone {
    @Start
    fun domestic(): Rule = lit('0') + Chars.digit() * (9..10) + eof()
}
