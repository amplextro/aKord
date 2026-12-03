// The examples of the README work as they are. Keep this in sync when changing the README
import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun digit(): Rule = charIn('0'..'9')
}

// The example at the top
@Grammar
object Version {
    @Start
    fun version(): Rule = major() + lit('.') + minor() + opt(lit('-') + label())

    fun major(): Rule = number()
    fun minor(): Rule = number()
    fun label(): Rule = some(charIn('a'..'z') or Chars.digit())
    fun number(): Rule = lit('0') or charIn('1'..'9') + many(Chars.digit())

    interface Match {
        val major: String
        val minor: String
        val label: String?
    }
}

// "Memoization": a memoized rule that is a long repetition, tried from every position of the run
@Grammar(memoize = true)
object Repeated {
    @Start
    fun all(): Rule = many(ahead(run()) + item())

    fun run(): Rule = some(item())
    fun item(): Rule = charIn('a'..'z')

    interface Match {
        val item: List<String>
    }
}

// The same, with the run written as recursion
@Grammar(memoize = true)
object Recursive {
    @Start
    fun all(): Rule = many(ahead(run()) + item())

    fun run(): Rule = item() + opt(run())
    fun item(): Rule = charIn('a'..'z')

    interface Match {
        val item: List<String>
    }
}

fun box(): String {
    if (!Version.matches("1.20")) return "1.20 should match"
    if (Version.matchEntire("1.20-rc1")?.label != "rc1") return "label should be rc1"
    if (Version.matches("01.2")) return "01.2 should not match"
    val letters = "abcdefghij".repeat(20)
    val expected = letters.map { it.toString() }
    if (Repeated.matchEntire(letters)?.item != expected) return "Repeated should capture every item once"
    if (Recursive.matchEntire(letters)?.item != expected) return "Recursive should capture every item once"
    if (Repeated.matches("ab1") || Recursive.matches("ab1")) return "ab1 should not match"
    return "OK"
}
