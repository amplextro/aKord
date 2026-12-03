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
        assertEquals("e", state.single("label", input, 0, state.mark(), "child"))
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
        assertEquals(listOf("a"), state.all("r2", input, 0, state.mark()))
        assertEquals("ab", state.single("r1", input, 0, state.mark()))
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
        val inside = state.nestedSingle("r1", 0, state.mark()) { from, to -> state.all("r2", input, from, to) }
        assertEquals(listOf("a"), inside)
    }

    @Test
    fun recallsFailure() {
        val state = MatchState(recording = true)
        state.memoize("r1", 3, -1, state.mark())
        assertEquals(-1, state.recall("r1", 3))
        assertEquals(NOT_MEMOIZED, state.recall("r1", 4))
    }
}
