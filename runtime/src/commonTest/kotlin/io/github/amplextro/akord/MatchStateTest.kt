package io.github.amplextro.akord

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@OptIn(AkordInternalApi::class)
class MatchStateTest {
    private val input = "abcdef"

    /** Pushes a record with nothing inside it, the way a rule that calls no capturing rule does. */
    private fun MatchState.leaf(key: String, start: Int, end: Int) = record(key, start, end, mark())

    @Test
    fun recordsAndReads() {
        val log = MatchState(recording = true)
        log.leaf("r1", 0, 2)
        log.leaf("r2", 2, 3)
        assertEquals("ab", log.single("r1", input, 0, log.mark()))
        assertEquals("c", log.optional("r2", input, 0, log.mark()))
        assertNull(log.optional("r3", input, 0, log.mark()))
        assertEquals(emptyList(), log.all("r3", input, 0, log.mark()))
    }

    @Test
    fun truncateRollsBack() {
        val log = MatchState(recording = true)
        log.leaf("r1", 0, 1)
        val mark = log.mark()
        log.leaf("r1", 1, 2)
        log.leaf("r1", 2, 3)
        log.reset(mark)
        assertEquals(listOf("a"), log.all("r1", input, 0, log.mark()))
    }

    // A recursive rule records the inner match first, but reads come in input order (outer first)
    @Test
    fun allIsInInputOrder() {
        val log = MatchState(recording = true)
        val outer = log.mark()
        log.leaf("r1", 1, 3)
        log.record("r1", 0, 4, outer)
        log.leaf("r1", 4, 5)
        assertEquals(listOf("abcd", "bc", "e"), log.all("r1", input, 0, log.mark()))
    }

    // Matches of length 0 share their position with their neighbors, so positions cannot order them
    @Test
    fun emptyMatchesKeepTheirOrder() {
        val log = MatchState(recording = true)
        val outer = log.mark()
        log.leaf("r1", 0, 0)
        log.record("r1", 0, 2, outer)
        log.leaf("r1", 2, 2)
        log.leaf("r1", 2, 5)
        assertEquals(listOf("ab", "", "", "cde"), log.all("r1", input, 0, log.mark()))
    }

    @Test
    fun growsBeyondInitialCapacity() {
        val log = MatchState(recording = true)
        repeat(100) { log.leaf("r1", 0, 1) }
        assertEquals(100, log.all("r1", input, 0, log.mark()).size)
        assertEquals((0 until 100).toList(), log.nestedAll("r1", 0, log.mark()) { _, to -> to })
    }

    @Test
    fun singleRequiresExactlyOne() {
        val log = MatchState(recording = true)
        assertFailsWith<IllegalStateException> { log.single("r1", input, 0, log.mark()) }
        log.leaf("r1", 0, 1)
        log.leaf("r1", 1, 2)
        assertFailsWith<IllegalStateException> { log.single("r1", input, 0, log.mark()) }
    }

    // A nested Match looks only at the records pushed inside the match of its rule
    @Test
    fun nestedReadsOnlyWhatIsInside() {
        val log = MatchState(recording = true)
        val first = log.mark()
        log.leaf("r1", 0, 2)
        log.record("r2", 0, 3, first)
        val second = log.mark()
        log.leaf("r1", 3, 5)
        log.record("r2", 3, 6, second)
        val inside = log.nestedAll("r2", 0, log.mark()) { from, to -> log.all("r1", input, from, to) }
        assertEquals(listOf(listOf("ab"), listOf("de")), inside)
    }

    // The second match is empty and starts where the first ends. Read by position, it would be inside both
    @Test
    fun emptyMatchBelongsToOneNestedMatch() {
        val log = MatchState(recording = true)
        val first = log.mark()
        log.leaf("r1", 0, 1)
        log.record("r2", 0, 2, first)
        val second = log.mark()
        log.leaf("r1", 2, 2)
        log.record("r2", 2, 3, second)
        val inside = log.nestedAll("r2", 0, log.mark()) { from, to -> log.single("r1", input, from, to) }
        assertEquals(listOf("a", ""), inside)
    }

    @Test
    fun nestedOptionalAndSingle() {
        val log = MatchState(recording = true)
        log.leaf("r1", 2, 4)
        assertEquals(0 to 0, log.nestedSingle("r1", 0, log.mark()) { from, to -> from to to })
        assertNull(log.nestedOptional("r2", 0, log.mark()) { from, to -> from to to })
        log.leaf("r1", 4, 5)
        assertFailsWith<IllegalStateException> { log.nestedOptional("r1", 0, log.mark()) { from, to -> from to to } }
    }

    // A tree: `node` has a label and children, and each child is a node. Read as the Match of the outer node, what is inside a
    // child belongs to that child
    @Test
    fun skipsWhatIsInsideNestedMatches() {
        val log = MatchState(recording = true)
        log.leaf("label", 0, 1)             // a
        val b = log.mark()
        log.leaf("label", 1, 2)             // b
        val c = log.mark()
        log.leaf("label", 2, 3)             // c
        log.record("child", 2, 3, c)
        log.record("child", 1, 3, b)
        val d = log.mark()
        log.leaf("label", 3, 4)             // d
        log.record("child", 3, 4, d)

        assertEquals("a", log.single("label", input, 0, log.mark(), "child"))
        val children = log.nestedAll("child", 0, log.mark(), "child") { from, to ->
            log.single("label", input, from, to, "child") to log.nestedAll("child", from, to, "child") { f, t ->
                log.single("label", input, f, t, "child")
            }
        }
        assertEquals(listOf("b" to listOf("c"), "d" to emptyList()), children)
        // Without naming the nested rule, every level is seen at once
        assertEquals(listOf("a", "b", "c", "d"), log.all("label", input, 0, log.mark()))
    }

    // Several nested rules: the inside of each of them is skipped, whichever one is read
    @Test
    fun skipsEveryNestedRule() {
        val log = MatchState(recording = true)
        val left = log.mark()
        val inner = log.mark()
        log.leaf("label", 0, 1)
        log.record("right", 0, 1, inner)
        log.record("left", 0, 2, left)
        val right = log.mark()
        log.leaf("label", 2, 3)
        log.record("right", 2, 3, right)

        // Only the right child of this level, not the one inside the left child
        val rights = log.nestedAll("right", 0, log.mark(), "left", "right") { from, to -> log.single("label", input, from, to) }
        assertEquals(listOf("c"), rights)
        assertEquals(emptyList(), log.all("label", input, 0, log.mark(), "left", "right"))
    }

    // The records keep what is inside them when a memoized result is pushed again, so the skip still works
    @Test
    fun skipsInsideRecalledRecords() {
        val state = MatchState(recording = true)
        val mark = state.mark()
        state.leaf("label", 0, 1)
        state.record("child", 0, 2, mark)
        state.memoize("child", 0, 2, mark)
        state.reset(mark)
        state.leaf("label", 4, 5)
        assertEquals(2, state.recall("child", 0))
        val to = state.finish()
        assertEquals("e", state.single("label", input, 0, to, "child"))
        assertEquals(listOf("a"), state.nestedAll("child", 0, to, "child") { f, t -> state.single("label", input, f, t, "child") })
    }

    @Test
    fun notRecordingKeepsNothing() {
        val state = MatchState(recording = false)
        state.leaf("r1", 0, 1)
        assertEquals(0, state.mark())
    }

    // When returning a memoized result, the records pushed at that time are pushed again. The records are the same even after a rollback
    @Test
    fun recallReplaysRecords() {
        val state = MatchState(recording = true)
        assertEquals(NOT_MEMOIZED, state.recall("r1", 0))
        val mark = state.mark()
        state.leaf("r2", 0, 1)
        state.record("r1", 0, 2, mark)
        state.memoize("r1", 0, 2, mark)
        state.reset(mark)
        assertEquals(2, state.recall("r1", 0))
        val to = state.finish()
        assertEquals(2, to)
        assertEquals(listOf("a"), state.all("r2", input, 0, to))
        assertEquals("ab", state.single("r1", input, 0, to))
    }

    // The records land at another index when pushed again, and still know which records are inside them
    @Test
    fun recallKeepsWhatIsInside() {
        val state = MatchState(recording = true)
        val mark = state.mark()
        state.leaf("r2", 0, 1)
        state.record("r1", 0, 2, mark)
        state.memoize("r1", 0, 2, mark)
        state.reset(mark)
        state.leaf("r2", 4, 5)
        state.leaf("r3", 5, 6)
        assertEquals(2, state.recall("r1", 0))
        val end = state.finish()
        val inside = state.nestedSingle("r1", 0, end) { from, to -> state.all("r2", input, from, to) }
        assertEquals(listOf("a"), inside)
    }

    @Test
    fun recallsFailure() {
        val state = MatchState(recording = true)
        state.memoize("r1", 3, -1, state.mark())
        assertEquals(-1, state.recall("r1", 3))
        assertEquals(NOT_MEMOIZED, state.recall("r1", 4))
    }

    // What a rule pushed before it failed is not part of its result. It stays for whoever handles the failure to roll back,
    // and a later use of the memoized failure pushes nothing
    @Test
    fun failureKeepsNoRecords() {
        val state = MatchState(recording = true)
        state.leaf("r1", 0, 1)
        val mark = state.mark()
        state.leaf("r2", 1, 2)
        state.memoize("r3", 1, -1, mark)
        assertEquals(mark + 1, state.mark())
        state.reset(mark)
        assertEquals(-1, state.recall("r3", 1))
        assertEquals(mark, state.mark())
        val to = state.finish()
        assertEquals(listOf("a"), state.all("r1", input, 0, to))
        assertEquals(emptyList(), state.all("r2", input, 0, to))
    }

    // A memoized result takes one entry, however many records it has, until the matching is finished
    @Test
    fun memoizedResultIsOneEntry() {
        val state = MatchState(recording = true)
        val mark = state.mark()
        state.leaf("r1", 0, 1)
        state.leaf("r1", 1, 2)
        state.leaf("r1", 2, 3)
        state.memoize("r2", 0, 3, mark)
        assertEquals(mark + 1, state.mark())
        assertEquals(3, state.finish())
        assertEquals(listOf("a", "b", "c"), state.all("r1", input, 0, state.mark()))
    }

    // The shape of a recursive memoized rule: the result of each level holds the result of the next level, not its records.
    // A record after a group (`outer`) must still find its first record once the groups are replaced by their records
    @Test
    fun memoizedResultsNest() {
        val state = MatchState(recording = true)
        state.leaf("before", 0, 0)
        val outer = state.mark()
        state.leaf("label", 0, 1)
        val middle = state.mark()
        state.leaf("label", 1, 2)
        val inner = state.mark()
        state.leaf("label", 2, 3)
        state.record("node", 2, 3, inner)
        state.memoize("node", 2, 3, inner)
        state.record("node", 1, 3, middle)
        state.memoize("node", 1, 3, middle)
        state.leaf("label", 3, 4)
        state.record("node", 0, 4, outer)
        state.memoize("node", 0, 4, outer)
        state.leaf("after", 4, 5)

        val to = state.finish()
        assertEquals(9, to)
        assertEquals(listOf("abcd", "bc", "c"), state.all("node", input, 0, to))
        // "d" comes after the result of the middle node, and is not around anything in it
        assertEquals(listOf("a", "b", "c", "d"), state.all("label", input, 0, to))
        assertEquals(listOf("abcd"), state.all("node", input, 0, to, "node"))
        // Each node sees its own labels and the nodes directly inside it
        val tree = state.nestedSingle("node", 0, to, "node") { from, end ->
            state.all("label", input, from, end, "node") to state.nestedAll("node", from, end, "node") { f, e ->
                state.all("label", input, f, e, "node") to state.nestedAll("node", f, e, "node") { f2, e2 ->
                    state.all("label", input, f2, e2, "node")
                }
            }
        }
        assertEquals(listOf("a", "d") to listOf(listOf("b") to listOf(listOf("c"))), tree)
        assertEquals("", state.single("before", input, 0, to))
        assertEquals("e", state.single("after", input, 0, to))
    }

    // A result counts as one entry while matching and as all of its records afterwards. A record pushed after it, inside the
    // same enclosing result, must begin after those records and not inside them
    @Test
    fun recordAfterMemoizedResult() {
        val state = MatchState(recording = true)
        val outer = state.mark()
        state.leaf("r1", 0, 1)
        state.leaf("r1", 1, 2)
        state.memoize("inner", 0, 2, outer)
        val mark = state.mark()
        state.leaf("r2", 2, 3)
        state.record("r3", 2, 3, mark)
        state.memoize("outer", 0, 3, outer)

        val to = state.finish()
        assertEquals(4, to)
        assertEquals(2 to 3, state.nestedSingle("r3", 0, to) { from, end -> from to end })
        val inside = state.nestedSingle("r3", 0, to) { from, end -> state.all("r1", input, from, end) to state.all("r2", input, from, end) }
        assertEquals(emptyList<String>() to listOf("c"), inside)
    }

    // A rule that matches empty can be used twice at the same position: the same result, at two places
    @Test
    fun sameResultTwice() {
        val state = MatchState(recording = true)
        val mark = state.mark()
        state.leaf("r1", 2, 2)
        state.record("r2", 2, 2, mark)
        state.memoize("r2", 2, 2, mark)
        assertEquals(2, state.recall("r2", 2))
        val to = state.finish()
        assertEquals(4, to)
        val inside = state.nestedAll("r2", 0, to) { from, end -> from to end }
        assertEquals(listOf(0 to 1, 2 to 3), inside)
    }

    // A result is rolled back like a record, and the memo still has it
    @Test
    fun resetRollsBackMemoizedResults() {
        val state = MatchState(recording = true)
        state.leaf("r1", 0, 1)
        val mark = state.mark()
        state.leaf("r1", 1, 2)
        state.memoize("r2", 1, 2, mark)
        state.reset(mark)
        state.leaf("r1", 2, 3)
        assertEquals(listOf("a", "c"), state.all("r1", input, 0, state.finish()))

        val again = MatchState(recording = true)
        val start = again.mark()
        again.leaf("r1", 1, 2)
        again.memoize("r2", 1, 2, start)
        again.reset(start)
        again.leaf("r1", 0, 1)
        assertEquals(2, again.recall("r2", 1))
        assertEquals(listOf("a", "b"), again.all("r1", input, 0, again.finish()))
    }

    // Deeper than the stack of any target would allow a recursive function to go: `finish` has to be a loop
    @Test
    fun deeplyNestedResults() {
        val depth = 200_000
        val state = MatchState(recording = true)
        repeat(depth) { level ->
            // Every level wraps the result of the level before it and adds a record of its own
            val mark = state.mark() - if (level == 0) 0 else 1
            state.record("r1", 0, 1, mark)
            state.memoize("r1", level, 1, mark)
        }
        assertEquals(1, state.mark())
        val to = state.finish()
        assertEquals(depth, to)
        // The outermost record is the last one, and everything is inside it
        assertEquals(listOf(0 to depth - 1), state.nestedAll("r1", 0, to, "r1") { from, end -> from to end })
    }

    // Until `finish`, a memoized result is not records. Reading then would silently leave its records out
    @Test
    fun readingBeforeFinishFails() {
        val state = MatchState(recording = true)
        val mark = state.mark()
        state.leaf("r1", 0, 1)
        state.memoize("r2", 0, 1, mark)
        assertFailsWith<IllegalStateException> { state.all("r1", input, 0, state.mark()) }
        assertEquals(listOf("a"), state.all("r1", input, 0, state.finish()))
    }

    @Test
    fun finishWithoutMemoizedResults() {
        val state = MatchState(recording = true)
        assertEquals(0, state.finish())
        state.leaf("r1", 0, 1)
        assertEquals(1, state.finish())
        assertEquals("a", state.single("r1", input, 0, state.mark()))
        assertEquals(0, MatchState(recording = false).finish())
    }

    // Every memoized result was rolled back (what a lookahead or a failed alternative does): the records that are left are
    // read as they are, and the state can still take more
    @Test
    fun finishAfterResultsWereRolledBack() {
        val state = MatchState(recording = true)
        val mark = state.mark()
        state.leaf("r1", 0, 1)
        state.memoize("r2", 0, 1, mark)
        state.reset(mark)
        assertEquals(0, state.finish())
        state.leaf("r1", 1, 2)
        assertEquals(listOf("b"), state.all("r1", input, 0, state.finish()))

        val kept = MatchState(recording = true)
        kept.leaf("r1", 0, 1)
        val inner = kept.mark()
        kept.leaf("r1", 1, 2)
        kept.memoize("r2", 1, 2, inner)
        kept.reset(inner)
        kept.leaf("r1", 2, 3)
        val to = kept.finish()
        assertEquals(2, to)
        assertEquals(listOf("a", "c"), kept.all("r1", input, 0, to))
    }

    // A state that does not record still memoizes where the rule ended
    @Test
    fun notRecordingMemoizesTheEnd() {
        val state = MatchState(recording = false)
        val mark = state.mark()
        state.leaf("r1", 0, 2)
        state.memoize("r1", 0, 2, mark)
        assertEquals(2, state.recall("r1", 0))
        assertEquals(0, state.mark())
    }
}
