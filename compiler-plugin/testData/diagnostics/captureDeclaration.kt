// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun digit(): Rule = charIn('0'..'9')
}

@Grammar
object Names {
    @Start
    fun number(): Rule = some(Chars.digit())

    interface Match {
        // 他の object の規則や、存在しない規則の名前は使えない
        val <!UNKNOWN_CAPTURE!>digit<!>: List<String>
        val <!UNKNOWN_CAPTURE!>missing<!>: String

        val number: <!INVALID_CAPTURE_TYPE!>Int<!>
    }
}

@Grammar
object Members {
    @Start
    fun start(): Rule = lit('a')

    interface Match {
        val start: String
        var <!INVALID_MATCH_DECLARATION!>other<!>: String
        fun <!INVALID_MATCH_DECLARATION!>describe<!>(): String
    }
}

@Grammar
object NotInterface {
    @Start
    fun start(): Rule = lit('a')

    <!INVALID_MATCH_DECLARATION!>class Match<!>
}

interface Base

@Grammar
object Extends {
    @Start
    fun start(): Rule = lit('a')

    <!INVALID_MATCH_DECLARATION!>interface Match<!> : Base
}

// matchEntire は生成するので書けない
@Grammar
object Reserved {
    @Start
    fun start(): Rule = lit('a')

    fun <!MATCH_ENTIRE_IS_GENERATED!>matchEntire<!>(input: CharSequence): Any? = null

    interface Match {
        val start: String
    }
}

// matchEntire が生えて、Match? を返す
fun use(): String? = Names.matchEntire("1")?.let { null }
