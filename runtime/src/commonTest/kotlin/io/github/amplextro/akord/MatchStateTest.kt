package io.github.amplextro.akord

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@OptIn(AkordInternalApi::class)
class MatchStateTest {
    private val input = "abcdef"

    @Test
    fun recordsAndReads() {
        val log = MatchState(recording = true)
        log.record("r1", 0, 2)
        log.record("r2", 2, 3)
        assertEquals("ab", log.single("r1", input, 0, input.length))
        assertEquals("c", log.optional("r2", input, 0, input.length))
        assertNull(log.optional("r3", input, 0, input.length))
        assertEquals(emptyList(), log.all("r3", input, 0, input.length))
    }

    @Test
    fun truncateRollsBack() {
        val log = MatchState(recording = true)
        log.record("r1", 0, 1)
        val mark = log.mark()
        log.record("r1", 1, 2)
        log.record("r1", 2, 3)
        log.reset(mark)
        assertEquals(listOf("a"), log.all("r1", input, 0, input.length))
    }

    // A recursive rule records the inner match first, but reads come in input order (outer first)
    @Test
    fun allIsInInputOrder() {
        val log = MatchState(recording = true)
        log.record("r1", 4, 5)
        log.record("r1", 1, 3)
        log.record("r1", 0, 4)
        assertEquals(listOf("abcd", "bc", "e"), log.all("r1", input, 0, input.length))
    }

    @Test
    fun growsBeyondInitialCapacity() {
        val log = MatchState(recording = true)
        repeat(100) { log.record("r1", 0, 1) }
        assertEquals(100, log.all("r1", input, 0, input.length).size)
    }

    @Test
    fun singleRequiresExactlyOne() {
        val log = MatchState(recording = true)
        assertFailsWith<IllegalStateException> { log.single("r1", input, 0, input.length) }
        log.record("r1", 0, 1)
        log.record("r1", 1, 2)
        assertFailsWith<IllegalStateException> { log.single("r1", input, 0, input.length) }
    }

    // A nested Match looks only at the records within the range that its rule matched
    @Test
    fun readsOnlyWithinRange() {
        val log = MatchState(recording = true)
        log.record("r1", 0, 2)
        log.record("r1", 3, 5)
        log.record("r2", 3, 6)
        log.record("r2", 0, 6)
        assertEquals(listOf("de"), log.all("r1", input, 3, 6))
        assertEquals(listOf("def"), log.nestedAll("r2", 1, 6) { from, to -> input.substring(from, to) })
        assertEquals("ab", log.single("r1", input, 0, 3))
    }

    @Test
    fun nestedCreatesPerSpan() {
        val log = MatchState(recording = true)
        log.record("r1", 2, 4)
        log.record("r1", 0, 1)
        assertEquals(listOf(0..1, 2..4), log.nestedAll("r1", 0, 6) { from, to -> from..to })
        assertEquals(2..4, log.nestedSingle("r1", 2, 6) { from, to -> from..to })
        assertNull(log.nestedOptional("r2", 0, 6) { from, to -> from..to })
    }

    @Test
    fun notRecordingKeepsNothing() {
        val state = MatchState(recording = false)
        state.record("r1", 0, 1)
        assertEquals(0, state.mark())
    }

    // When returning a memoized result, the records pushed at that time are pushed again. The records are the same even after a rollback
    @Test
    fun recallReplaysRecords() {
        val state = MatchState(recording = true)
        assertEquals(NOT_MEMOIZED, state.recall("r1", 0))
        val mark = state.mark()
        state.record("r2", 0, 1)
        state.record("r1", 0, 2)
        state.memoize("r1", 0, 2, mark)
        state.reset(mark)
        assertEquals(2, state.recall("r1", 0))
        assertEquals(listOf("a"), state.all("r2", input, 0, input.length))
        assertEquals("ab", state.single("r1", input, 0, input.length))
    }

    @Test
    fun recallsFailure() {
        val state = MatchState(recording = true)
        state.memoize("r1", 3, -1, state.mark())
        assertEquals(-1, state.recall("r1", 3))
        assertEquals(NOT_MEMOIZED, state.recall("r1", 4))
    }
}
