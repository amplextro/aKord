// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// 何もエラーが出ないこと

// 部品置き場: 入口はなく、どこからも使われていない規則があってもよい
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

// 埋め込み: 他のフォーマットの @Start を部品として使う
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

// 絞り込み: 先読みで条件を足す。後半が Uri そのものなので、必ず Uri のサブセットになる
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
