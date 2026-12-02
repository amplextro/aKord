package sample.grammars

import io.github.amplextro.akord.*

// A simplified RFC 3986 URI (authority is required, and the host is a registered name only)
@Grammar
object Uri {
    @Start
    fun uri(): Rule = scheme() + lit("://") + authority() + path() +
        opt(lit('?') + query()) + opt(lit('#') + fragment())

    fun scheme(): Rule = Chars.alpha() + many(Chars.alpha() or Chars.digit() or lit('+') or lit('-') or lit('.'))
    fun authority(): Rule = opt(userInfo() + lit('@')) + host() + opt(lit(':') + port())
    fun userInfo(): Rule = many(unreserved() or percentEncoded() or subDelims() or lit(':'))
    fun host(): Rule = many(unreserved() or percentEncoded() or subDelims())
    fun port(): Rule = many(Chars.digit())
    fun path(): Rule = many(lit('/') + many(pathChar()))
    fun query(): Rule = many(pathChar() or lit('/') or lit('?'))
    fun fragment(): Rule = many(pathChar() or lit('/') or lit('?'))

    fun pathChar(): Rule = unreserved() or percentEncoded() or subDelims() or lit(':') or lit('@')
    fun unreserved(): Rule = Chars.alpha() or Chars.digit() or lit('-') or lit('.') or lit('_') or lit('~')
    fun percentEncoded(): Rule = lit('%') + Chars.hexDigit() * 2
    fun subDelims(): Rule = lit('!') or lit('$') or lit('&') or lit('\'') or lit('(') or lit(')') or
        lit('*') or lit('+') or lit(',') or lit(';') or lit('=')

    interface Match {
        val scheme: String
        val userInfo: String?
        val host: String
        val port: String?
        val path: String
        val query: String?
        val fragment: String?
    }
}
