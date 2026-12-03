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
        // Names of rules in other objects, or of rules that do not exist, cannot be used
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

// The implementation is generated, and a sealed interface would not count it among its subclasses
@Grammar
object Sealed {
    @Start
    fun start(): Rule = lit('a')

    <!INVALID_MATCH_DECLARATION!>sealed interface Match<!> {
        val start: String
    }
}

// matchEntire is generated, so it cannot be written by hand
@Grammar
object Reserved {
    @Start
    fun start(): Rule = lit('a')

    fun <!MATCH_ENTIRE_IS_GENERATED!>matchEntire<!>(input: CharSequence): Any? = null

    interface Match {
        val start: String
    }
}

// matchEntire is generated and returns Match?
fun use(): String? = Names.matchEntire("1")?.let { null }
