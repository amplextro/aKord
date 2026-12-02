// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
object Inner {
    @Start
    fun start(): Rule = part() + part()

    fun part(): Rule = lit('p')

    // Inside the grammar, rules can be called even from nested or anonymous objects
    object Helpers {
        fun helper(): Rule = part()
    }

    val anonymous = object {
        fun helper(): Rule = part()
    }
}

@Grammar
object Outer {
    // @Start can be used from outside, but other rules cannot
    @Start
    fun start(): Rule = Inner.start() + <!INACCESSIBLE_RULE!>Inner.part()<!>
}

// Same for ordinary code outside the grammar
fun allowed(): Rule = Inner.start()
fun forbidden(): Rule = <!INACCESSIBLE_RULE!>Inner.part()<!>

// Same for function references, since the rule could otherwise be called through the reference, bypassing the call check
val allowedReference = Inner::start
val forbiddenReference = <!INACCESSIBLE_RULE!>Inner::part<!>

@Ruleset
object Shared {
    fun visible(): Rule = hidden()

    private fun hidden(): Rule = lit('h')
}

@Grammar
object UsesShared {
    // @Ruleset rules simply follow Kotlin visibility (the compiler itself reports private ones)
    @Start
    fun start(): Rule = Shared.visible() + Shared.<!INVISIBLE_REFERENCE!>hidden<!>()
}
