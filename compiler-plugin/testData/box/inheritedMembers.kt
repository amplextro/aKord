// An object can inherit or delegate members that return Rule. They are not rules of the object: no matcher is generated for them,
// and they stay ordinary functions that build a Rule for the interpreter
import io.github.amplextro.akord.*

interface Described {
    fun describe(): Rule = lit("x")
}

interface Shared {
    fun space(): Rule
}

object SharedImpl : Shared {
    override fun space(): Rule = lit(' ')
}

abstract class Base {
    fun dash(): Rule = lit('-')
    abstract fun letter(): Rule
}

@Grammar
object Inherits : Described {
    @Start
    fun start(): Rule = lit('a')
}

@Grammar
object Delegates : Shared by SharedImpl {
    @Start
    fun start(): Rule = lit('b')
}

@Ruleset
object Extends : Base() {
    // An override is written in the object, so this one is a rule
    override fun letter(): Rule = lit('c')

    // Not a rule either: it may return no rule
    fun byName(name: String): Rule? = if (name == "letter") letter() else null
}

@Grammar
object UsesOverride {
    @Start
    fun start(): Rule = Extends.letter() + lit('!')
}

fun box(): String {
    val problems = listOfNotNull(
        "Inherits".takeUnless { Inherits.matches("a") && !Inherits.matches("x") },
        "inherited member".takeUnless { Inherits.describe().matches("x") },
        "Delegates".takeUnless { Delegates.matches("b") },
        "delegated member".takeUnless { Delegates.space().matches(" ") },
        "member of the base class".takeUnless { Extends.dash().matches("-") },
        "override".takeUnless { UsesOverride.matches("c!") && !UsesOverride.matches("c") },
        "Rule?".takeUnless { Extends.byName("letter")?.matches("c") == true && Extends.byName("other") == null },
    )
    return problems.joinToString("\n").ifEmpty { "OK" }
}
