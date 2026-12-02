// RUN_PIPELINE_TILL: FRONTEND
// MODULE: lib
// FILE: lib.kt
package lib

import io.github.amplextro.akord.*

// This becomes a compiled library. The consumer cannot read rule bodies; only the properties in the @AkordRuleInfo added by the plugin are passed on
@Ruleset
object Lib {
    fun digit(): Rule = charIn('0'..'9')
    fun maybe(): Rule = opt(lit('a'))
    fun anything(): Rule = many(anyChar())
}

@Grammar
object Word {
    @Start
    fun word(): Rule = some(charIn('a'..'z'))

    interface Match {
        val word: String
    }
}

// MODULE: main(lib)
// FILE: main.kt
import io.github.amplextro.akord.*
import lib.Lib
import lib.Word

@Ruleset
object Uses {
    // The consumer knows the library rule can match empty, so the call after it is also left recursion
    fun expr(): Rule = Lib.maybe() + <!LEFT_RECURSION!>expr()<!> + lit('x') or lit('y')

    fun repeated(): Rule = many(<!NULLABLE_REPETITION!>Lib.maybe()<!>)

    // It also knows the library rule never fails
    fun dead(): Rule = Lib.anything() or <!UNREACHABLE_ALTERNATIVE!>lit('x')<!>

    // The characters inside are not passed on, so range containment cannot be checked (within the same module this form would warn)
    fun opaque(): Rule = Lib.digit() or lit('5')
}

@Grammar
object Sentence {
    @Start
    fun sentence(): Rule = word() + lit('.')

    fun word(): Rule = Word.word()

    interface Match {
        // A library grammar's Match can be nested too. The implementation is created on this side, and the library's matcher function records the contents
        val word: Word.Match
    }
}

// The library's matcher function is in the metadata, but @Deprecated(HIDDEN) hides it from users
fun direct(): Int = Lib.<!UNRESOLVED_REFERENCE!>`digit$match`<!>("1", 0, null)
