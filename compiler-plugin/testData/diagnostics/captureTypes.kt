// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// Nothing is reported when the type exactly fits the count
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

// A type that is too narrow is an error, one that is too wide is a warning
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

// Recursion allows any count. atom is in only one alternative of a choice, but item -> list recurses, so it matches twice in "[x,x]"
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

// Matches inside a lookahead are not counted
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

// A count as large as an Int allows is still "more than once"
@Grammar
object Huge {
    @Start
    fun start(): Rule = (item() + item()) * (1..2000000000)

    fun item(): Rule = lit('a')

    interface Match {
        val item: <!CAPTURE_TYPE_TOO_NARROW!>String?<!>
    }
}

// A grammar that nests its own Match counts one level: what matches inside `child` belongs to the nested Match.
// `label` is this node's own, and `child` is the children, not every descendant
@Grammar
object Tree {
    @Start
    fun node(): Rule = label() + opt(lit('(') + child() + many(lit(',') + child()) + lit(')'))

    fun label(): Rule = some(charIn('a'..'z'))
    fun child(): Rule = node()

    interface Match {
        val label: <!CAPTURE_TYPE_TOO_WIDE!>List<String><!>
        val child: <!CAPTURE_TYPE_TOO_NARROW!>Tree.Match?<!>
    }
}

// The same grammar without the nested capture: `child` is captured as text, so nothing is hidden and the labels of every level count
@Grammar
object FlatTree {
    @Start
    fun node(): Rule = label() + opt(lit('(') + child() + many(lit(',') + child()) + lit(')'))

    fun label(): Rule = some(charIn('a'..'z'))
    fun child(): Rule = node()

    interface Match {
        val label: <!CAPTURE_TYPE_TOO_NARROW!>String<!>
        val child: List<String>
    }
}

// An alternative that only matches inside the nested Match does not count for this level: "(x)" has no atom of its own
@Grammar
object Paren {
    @Start
    fun expr(): Rule = atom() or lit('(') + inner() + lit(')')

    fun atom(): Rule = some(charIn('a'..'z'))
    fun inner(): Rule = expr()

    interface Match {
        val atom: <!CAPTURE_TYPE_TOO_NARROW!>String<!>
        val inner: <!CAPTURE_TYPE_TOO_WIDE!>List<Paren.Match><!>
    }
}
