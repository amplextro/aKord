// Generated code that calls a library's matcher functions agrees with the interpreter
// MODULE: lib
// FILE: lib.kt
package lib

import io.github.amplextro.akord.*

@Ruleset
object Parts {
    // The library side decides whether to memoize. It memoizes even when called from the consumer's generated code
    @Memoize
    fun digit(): Rule = charIn('0'..'9')
    fun sign(): Rule = opt(lit('-') or lit('+'))
    fun word(): Rule = some(charIn('a'..'b')) + notAhead(lit('!'))
}

@Grammar
object Integer {
    @Start
    fun integer(): Rule = Parts.sign() + some(Parts.digit())
}

// MODULE: main(lib)
// FILE: main.kt
import io.github.amplextro.akord.*
import lib.Integer
import lib.Parts

@Grammar
object Mixed {
    @Start
    fun start(): Rule = many(item() + lit(',')) + item()

    fun item(): Rule = Integer.integer() or Parts.word() + opt(lit('!')) or lit('(') + start() + lit(')')

    interface Match {
        val item: List<String>
    }
}

fun box(): String = allOk(
    differential("Mixed", "1-ab!,()", 6, Mixed::matches, { Mixed.start().matches(it) }),
    differential("Mixed.matchEntire", "1-ab!,()", 6, { Mixed.matchEntire(it) != null }, { Mixed.start().matches(it) }),
)
