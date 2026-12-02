// Nests the Match of a grammar from a compiled library. The nested Match inside it is also in the library
// MODULE: lib
// FILE: lib.kt
package lib

import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun alpha(): Rule = charIn('a'..'z')
    fun digit(): Rule = charIn('0'..'9')
}

@Grammar
object Param {
    @Start
    fun param(): Rule = key() + lit('=') + value()

    fun key(): Rule = some(Chars.alpha())
    fun value(): Rule = many(Chars.alpha() or Chars.digit())

    interface Match {
        val key: String
        val value: String
    }
}

@Grammar
object Query {
    @Start
    fun query(): Rule = item() + many(lit('&') + item())

    fun item(): Rule = Param.param()

    interface Match {
        val item: List<Param.Match>
    }
}

// MODULE: main(lib)
// FILE: main.kt
import io.github.amplextro.akord.*
import lib.Chars
import lib.Param
import lib.Query

// main also has a rule named key. Record keys are fully qualified names, so it does not collide with lib.Param.key
@Grammar
object Request {
    @Start
    fun request(): Rule = path() + opt(lit('?') + query()) + opt(lit('#') + key())

    fun path(): Rule = some(lit('/') + many(Chars.alpha()))
    fun query(): Rule = Query.query()
    fun key(): Rule = Param.param()

    interface Match {
        val path: String
        val query: Query.Match?
        val key: Param.Match?
    }
}

private fun expect(name: String, actual: Any?, expected: Any?): String? =
    if (actual == expected) null else "$name: expected $expected but was $actual"

fun box(): String {
    val request = Request.matchEntire("/a/b?x=1&yz=&w=v2#k=9") ?: return "should match"
    val items = request.query?.item.orEmpty()
    val problems = listOfNotNull(
        expect("path", request.path, "/a/b"),
        expect("keys", items.map { it.key }, listOf("x", "yz", "w")),
        expect("values", items.map { it.value }, listOf("1", "", "v2")),
        expect("fragment", request.key?.let { it.key to it.value }, "k" to "9"),
        expect("no query", Request.matchEntire("/a")?.query, null),
        // matchEntire of the library grammar itself still works as before
        expect("library", Query.matchEntire("a=1")?.item?.single()?.key, "a"),
    )
    return problems.joinToString("\n").ifEmpty { "OK" }
}
