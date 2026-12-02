package io.github.amplextro.akord

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MatchingTest {

    private fun Rule.assertMatches(vararg inputs: String) = inputs.forEach { assertTrue(matches(it), "should match: \"$it\"") }
    private fun Rule.assertNotMatches(vararg inputs: String) = inputs.forEach { assertFalse(matches(it), "should not match: \"$it\"") }

    @Test
    fun terminals() {
        lit('a').assertMatches("a")
        lit('a').assertNotMatches("", "b", "aa")
        lit("abc").assertMatches("abc")
        lit("abc").assertNotMatches("ab", "abcd")
        lit("").assertMatches("")
        charIn('0'..'9').assertMatches("0", "9")
        charIn('0'..'9').assertNotMatches("a", "", "12")
        anyChar().assertMatches("x", "あ")
        anyChar().assertNotMatches("", "xy")
        eof().assertMatches("")
        eof().assertNotMatches("x")
    }

    @Test
    fun matchesWholeInput() {
        // A prefix match does not succeed
        (lit('a') + lit('b')).assertMatches("ab")
        (lit('a') + lit('b')).assertNotMatches("abc", "a")
    }

    @Test
    fun orderedChoice() {
        (lit('a') or lit('b')).assertMatches("a", "b")
        // "a" succeeds first and is taken, so "ab" is never tried. This is where it differs from | in regular expressions
        (lit("a") or lit("ab")).assertNotMatches("ab")
        (lit("ab") or lit("a")).assertMatches("ab", "a")
    }

    @Test
    fun repetition() {
        many(lit('a')).assertMatches("", "a", "aaaa")
        some(lit('a')).assertMatches("a", "aaaa")
        some(lit('a')).assertNotMatches("")
        opt(lit('a')).assertMatches("", "a")
        opt(lit('a')).assertNotMatches("aa")
        // Repetition is greedy and does not give back, so it leaves nothing for the trailing 'a'
        (many(lit('a')) + lit('a')).assertNotMatches("a", "aaa")
    }

    @Test
    fun repeatCount() {
        val digit = charIn('0'..'9')
        (digit * 3).assertMatches("123")
        (digit * 3).assertNotMatches("12", "1234")
        (digit * (2..4)).assertMatches("12", "123", "1234")
        (digit * (2..4)).assertNotMatches("1", "12345")
        (digit * (0..1)).assertMatches("", "1")
    }

    // Impossible counts and ranges cannot be built even without the plugin
    @Test
    fun invalidArgumentsAreRejected() {
        assertFailsWith<IllegalArgumentException> { lit('a') * 0 }
        assertFailsWith<IllegalArgumentException> { lit('a') * -1 }
        assertFailsWith<IllegalArgumentException> { lit('a') * (4..2) }
        assertFailsWith<IllegalArgumentException> { lit('a') * (-1..2) }
        assertFailsWith<IllegalArgumentException> { lit('a') * (0..0) }
        assertFailsWith<IllegalArgumentException> { charIn('9'..'0') }
        // Every boundary value can be built
        lit('a') * 1
        lit('a') * (0..1)
        charIn('a'..'a')
    }

    @Test
    fun lookahead() {
        val letter = charIn('a'..'z')
        val keyword = (lit("if") or lit("else")) + notAhead(letter)
        val identifier = notAhead(keyword) + some(letter)
        identifier.assertMatches("x", "iffy", "elsewhere")
        identifier.assertNotMatches("if", "else")
        // Lookahead consumes nothing
        (ahead(lit("ab")) + lit("abc")).assertMatches("abc")
        (ahead(lit("ab")) + lit("abc")).assertNotMatches("ab")
    }

    @Test
    fun nullableRepetitionTerminates() {
        // The checker would report NULLABLE_REPETITION for these. They terminate even when built without the plugin
        many(opt(lit('a'))).assertMatches("", "aaa")
        some(many(lit('a'))).assertMatches("", "aaa")
        (many(eof()) + eof()).assertMatches("")
    }

    @OptIn(AkordInternalApi::class)
    @Test
    fun ruleRefIsLazy() {
        var expanded = 0
        val ref = ruleRef("counted") { expanded++; lit('x') }
        assertTrue(expanded == 0, "building a reference must not expand it")
        many(ref).assertMatches("xxxx")
        assertTrue(expanded == 1, "a reference is expanded once and reused")
    }

    @Test
    fun recursiveGrammar() {
        Arithmetic.expr().assertMatches("1", "1+2*3", "(1+2)*3", "((4))", "10/(2-3)")
        Arithmetic.expr().assertNotMatches("", "1+", "(1", "1)", "()", "+1")
    }

    @Test
    fun mutuallyRecursiveGrammar() {
        Parens.balanced().assertMatches("", "()", "(())()", "(()(()))")
        Parens.balanced().assertNotMatches("(", ")(", "(()")
    }

    /** Hand-written form of what the compiler plugin's rewrite produces. */
    @OptIn(AkordInternalApi::class)
    private object Arithmetic {
        fun expr(): Rule = ruleRef("term") { term() } + many((lit('+') or lit('-')) + ruleRef("term") { term() })
        fun term(): Rule = ruleRef("factor") { factor() } + many((lit('*') or lit('/')) + ruleRef("factor") { factor() })
        fun factor(): Rule = ruleRef("number") { number() } or lit('(') + ruleRef("expr") { expr() } + lit(')')
        fun number(): Rule = some(charIn('0'..'9'))
    }

    @OptIn(AkordInternalApi::class)
    private object Parens {
        fun balanced(): Rule = many(ruleRef("group") { group() })
        fun group(): Rule = lit('(') + ruleRef("balanced") { balanced() } + lit(')')
    }
}
