// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

// Same signature as the generated one. It is not generated; a dedicated error is reported instead (not a JVM clash error)
@Grammar
object Same {
    @Start
    fun a(): Rule = lit('a')

    fun <!MATCHES_IS_GENERATED!>matches<!>(input: CharSequence): Boolean = true
}

// Overloads are errors too. The generator steps aside by name alone, so allowing them would silently drop the generated version
@Grammar
object Overload {
    @Start
    fun a(): Rule = lit('a')

    fun <!MATCHES_IS_GENERATED!>matches<!>(input: String): Boolean = true
}

// Not a function, so there is no clash; allowed
@Grammar
object Property {
    @Start
    fun a(): Rule = lit('a')

    val matches: Int = 1

    fun use(): Boolean = matches("a")
}

// Nothing is generated for @Ruleset, so anything can be written
@Ruleset
object Parts {
    fun digit(): Rule = charIn('0'..'9')

    fun matches(input: CharSequence): Boolean = digit().matches(input)
}
