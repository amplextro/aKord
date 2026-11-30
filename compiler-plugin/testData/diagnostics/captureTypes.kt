// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// 型が回数にぴったり合っていれば何も出ない
@Grammar
object VersionCode {
    @Start
    fun code(): Rule = major() + lit('.') + minor() + opt(lit('-') + tag()) + many(lit('+') + build())

    fun major(): Rule = number()
    fun minor(): Rule = number()
    fun tag(): Rule = some(charIn('a'..'z'))
    fun build(): Rule = some(charIn('a'..'z'))
    fun number(): Rule = some(charIn('0'..'9'))

    interface Match {
        val code: String
        val major: String
        val tag: String?
        val build: List<String>
        val number: List<String>
    }
}

// 狭すぎる型はエラー、広すぎる型は警告
@Grammar
object Mismatch {
    @Start
    fun start(): Rule = once() + opt(maybe()) + many(repeated()) + twice() + twice()

    fun once(): Rule = lit('a')
    fun maybe(): Rule = lit('b')
    fun repeated(): Rule = lit('c')
    fun twice(): Rule = lit('d')

    interface Match {
        val once: <!CAPTURE_TYPE_TOO_WIDE!>String?<!>
        val maybe: <!CAPTURE_TYPE_TOO_NARROW!>String<!>
        val repeated: <!CAPTURE_TYPE_TOO_NARROW!>String?<!>
        val twice: <!CAPTURE_TYPE_TOO_NARROW!>String<!>
        val start: <!CAPTURE_TYPE_TOO_WIDE!>List<String><!>
    }
}

// 再帰すると何回でも。atom は選択の片方にしかないが、item -> list と再帰するので "[x,x]" で 2 回マッチする
@Grammar
object Counting {
    @Start
    fun list(): Rule = lit('[') + opt(item() + many(lit(',') + item())) + lit(']') or atom()

    fun item(): Rule = list()
    fun atom(): Rule = lit('x')

    interface Match {
        val item: <!CAPTURE_TYPE_TOO_NARROW!>String?<!>
        val atom: List<String>
    }
}

// 先読みの中のマッチは数えない
@Grammar
object Lookahead {
    @Start
    fun start(): Rule = ahead(prefix()) + body()

    fun prefix(): Rule = lit("ab")
    fun body(): Rule = some(charIn('a'..'z'))

    interface Match {
        val prefix: <!CAPTURE_TYPE_TOO_NARROW!>String<!>
        val body: String
    }
}
