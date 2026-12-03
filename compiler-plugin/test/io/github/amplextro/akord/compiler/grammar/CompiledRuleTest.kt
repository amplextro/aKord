package io.github.amplextro.akord.compiler.grammar

import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Left recursion through compiled rules of the same module. This happens only in an incremental build (the files that are not
 * compiled again come as class files), which the test data cannot express, so the analysis is tested directly.
 */
class CompiledRuleTest {
    private fun rule(owner: String, name: String) =
        CallableId(ClassId(FqName("sample"), FqName(owner), isLocal = false), Name.identifier(name))

    private val a = rule("A", "a")
    private val b = rule("B", "b")
    private val c = rule("C", "c")

    private fun call(rule: CallableId) = RuleRef(rule, null)
    private fun own(id: CallableId, body: RuleExpr) = RuleDef(id, body, isOwn = true, null)
    private fun compiled(id: CallableId, vararg leftCalls: CallableId) =
        RuleDef(id, LibraryRuleBody(nullable = false, alwaysSucceeds = false, leftCalls.toList(), null), isOwn = false, null)

    private fun cycles(vararg rules: RuleDef): List<List<CallableId>> =
        GrammarAnalysis(GrammarModel(rules.associateBy { it.id })).findLeftRecursions().map { it.cycle }

    @Test
    fun compiledRuleCallsBack() {
        val found = cycles(own(a, Sequence(call(b), Literal("x", null), null)), compiled(b, a))
        assertEquals(listOf(listOf(a, b, a)), found)
    }

    @Test
    fun compiledRulesCallEachOther() {
        val found = cycles(own(a, call(b)), compiled(b, c), compiled(c, a))
        assertEquals(listOf(listOf(a, b, c, a)), found)
    }

    // The cycle is between the compiled rules. It is reported where those are compiled, not at the call that leads into it
    @Test
    fun cycleThatDoesNotComeBack() {
        assertEquals(emptyList(), cycles(own(a, call(b)), compiled(b, c), compiled(c, b)))
    }

    @Test
    fun compiledRuleThatConsumesFirst() {
        assertEquals(emptyList(), cycles(own(a, call(b)), compiled(b)))
    }

    // A call to a rule that is not in the model: the info can be older than the sources
    @Test
    fun compiledRuleCallsUnknownRule() {
        assertEquals(emptyList(), cycles(own(a, call(b)), compiled(b, c)))
    }

    @Test
    fun leftCallsOfARule() {
        // opt(b) + c + a: c is reached because opt(b) can match empty, a is not because c consumes input
        val body = Sequence(Sequence(Repetition(call(b), 0, 1, null), call(c), null), call(a), null)
        val analysis = GrammarAnalysis(
            GrammarModel(listOf(own(a, body), own(b, Literal("b", null)), own(c, Literal("c", null))).associateBy { it.id })
        )
        assertEquals(listOf(b, c), analysis.leftCallsOf(a))
        assertEquals(emptyList(), analysis.leftCallsOf(b))
    }

    @Test
    fun leftCallsSurviveEncoding() {
        val nested = CallableId(ClassId(FqName("a.b"), FqName("Outer.Inner"), isLocal = false), Name.identifier("a rule, quoted"))
        val topLevelPackage = CallableId(ClassId(FqName.ROOT, FqName("Top"), isLocal = false), Name.identifier("r"))
        for (calls in listOf(emptyList(), listOf(a), listOf(a, nested, topLevelPackage))) {
            assertEquals(calls, decodeLeftCalls(encodeLeftCalls(calls)))
        }
    }

    @Test
    fun unreadableEncodingIsLeftOut() {
        val readable = encodeLeftCalls(listOf(a))
        // No name, an empty name, no class, an empty class name, an empty package name, an empty nested class name
        for (broken in listOf("sample/B", "sample/B`", "`r", "sample/`r", "sample//B`r", "sample/B.`r", "/B`r")) {
            assertEquals(emptyList(), decodeLeftCalls(broken), broken)
            assertEquals(listOf(a), decodeLeftCalls("$readable`$broken"), broken)
        }
    }
}
