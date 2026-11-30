package io.github.amplextro.akord

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@OptIn(AkordInternalApi::class)
class CaptureLogTest {
    private val input = "abcdef"

    @Test
    fun recordsAndReads() {
        val log = CaptureLog()
        log.add(1, 0, 2)
        log.add(2, 2, 3)
        assertEquals("ab", log.single(1, input))
        assertEquals("c", log.optional(2, input))
        assertNull(log.optional(3, input))
        assertEquals(emptyList(), log.all(3, input))
    }

    @Test
    fun truncateRollsBack() {
        val log = CaptureLog()
        log.add(1, 0, 1)
        val mark = log.mark()
        log.add(1, 1, 2)
        log.add(1, 2, 3)
        log.reset(mark)
        assertEquals(listOf("a"), log.all(1, input))
    }

    // 再帰した規則は内側が先に記録されるが、読むときは入力の位置の順（外側が先）
    @Test
    fun allIsInInputOrder() {
        val log = CaptureLog()
        log.add(1, 4, 5)
        log.add(1, 1, 3)
        log.add(1, 0, 4)
        assertEquals(listOf("abcd", "bc", "e"), log.all(1, input))
    }

    @Test
    fun growsBeyondInitialCapacity() {
        val log = CaptureLog()
        repeat(100) { log.add(1, 0, 1) }
        assertEquals(100, log.all(1, input).size)
    }

    @Test
    fun singleRequiresExactlyOne() {
        val log = CaptureLog()
        assertFailsWith<IllegalStateException> { log.single(1, input) }
        log.add(1, 0, 1)
        log.add(1, 1, 2)
        assertFailsWith<IllegalStateException> { log.single(1, input) }
    }

    @Test
    fun nullLogDoesNothing() {
        val log: CaptureLog? = null
        log.record(1, 0, 1)
        log.reset(0)
        assertEquals(0, log.mark())
    }
}
