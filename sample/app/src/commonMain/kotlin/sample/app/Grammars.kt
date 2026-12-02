package sample.app

import io.github.amplextro.akord.*
import sample.grammars.Chars
import sample.grammars.SemVer
import sample.grammars.Uri

// Narrows the library's Uri with lookahead, and captures its parts by nesting Uri.Match
@Grammar
object HttpsUrl {
    @Start
    fun url(): Rule = ahead(lit("https://")) + uri()
    fun uri(): Rule = Uri.uri()

    interface Match {
        val uri: Uri.Match
    }
}

// A Gradle dependency notation (group:name:version). The version is left to SemVer
@Grammar
object Dependency {
    @Start
    fun coordinate(): Rule = group() + lit(':') + name() + lit(':') + version()

    fun group(): Rule = id() + many(lit('.') + id())
    fun name(): Rule = id()
    fun version(): Rule = SemVer.version()
    fun id(): Rule = Chars.alpha() + many(Chars.alpha() or Chars.digit() or lit('-') or lit('_'))

    interface Match {
        val group: String
        val name: String
        val version: SemVer.Match
    }
}

// Inside parentheses it tries "assignment or expression" twice, so without memoization it takes exponential time in the nesting depth
@Grammar(memoize = true)
object Expr {
    @Start
    fun expr(): Rule = assignment() or sum()

    fun assignment(): Rule = name() + lit('=') + expr()
    fun sum(): Rule = term() + many(lit('+') + term())
    fun term(): Rule = name() or Chars.digit() + many(Chars.digit()) or lit('(') + expr() + lit(')')
    fun name(): Rule = some(Chars.alpha())

    interface Match {
        val name: List<String>
    }
}
