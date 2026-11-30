// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// 生成されるものと同じシグネチャ。生やさずに、専用のエラーを出す（JVM の衝突エラーにはならない）
@Grammar
object Same {
    @Start
    fun a(): Rule = lit('a')

    fun <!MATCHES_IS_GENERATED!>matches<!>(input: CharSequence): Boolean = true
}

// オーバーロードもエラー。生成側は名前だけ見て譲るので、許すと生成版が黙って消える
@Grammar
object Overload {
    @Start
    fun a(): Rule = lit('a')

    fun <!MATCHES_IS_GENERATED!>matches<!>(input: String): Boolean = true
}

// 関数でなければぶつからないので許す
@Grammar
object Property {
    @Start
    fun a(): Rule = lit('a')

    val matches: Int = 1

    fun use(): Boolean = matches("a")
}

// @Ruleset には生やさないので、何を書いてもいい
@Ruleset
object Parts {
    fun digit(): Rule = charIn('0'..'9')

    fun matches(input: CharSequence): Boolean = digit().matches(input)
}
