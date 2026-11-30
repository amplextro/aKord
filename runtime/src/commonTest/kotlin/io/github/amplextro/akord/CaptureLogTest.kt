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
        log.add("r1", 0, 2)
        log.add("r2", 2, 3)
        assertEquals("ab", log.single("r1", input, 0, input.length))
        assertEquals("c", log.optional("r2", input, 0, input.length))
        assertNull(log.optional("r3", input, 0, input.length))
        assertEquals(emptyList(), log.all("r3", input, 0, input.length))
    }

    @Test
    fun truncateRollsBack() {
        val log = CaptureLog()
        log.add("r1", 0, 1)
        val mark = log.mark()
        log.add("r1", 1, 2)
        log.add("r1", 2, 3)
        log.reset(mark)
        assertEquals(listOf("a"), log.all("r1", input, 0, input.length))
    }

    // 再帰した規則は内側が先に記録されるが、読むときは入力の位置の順（外側が先）
    @Test
    fun allIsInInputOrder() {
        val log = CaptureLog()
        log.add("r1", 4, 5)
        log.add("r1", 1, 3)
        log.add("r1", 0, 4)
        assertEquals(listOf("abcd", "bc", "e"), log.all("r1", input, 0, input.length))
    }

    @Test
    fun growsBeyondInitialCapacity() {
        val log = CaptureLog()
        repeat(100) { log.add("r1", 0, 1) }
        assertEquals(100, log.all("r1", input, 0, input.length).size)
    }

    @Test
    fun singleRequiresExactlyOne() {
        val log = CaptureLog()
        assertFailsWith<IllegalStateException> { log.single("r1", input, 0, input.length) }
        log.add("r1", 0, 1)
        log.add("r1", 1, 2)
        assertFailsWith<IllegalStateException> { log.single("r1", input, 0, input.length) }
    }

    // 入れ子の Match は、その規則がマッチした範囲の中の記録だけを見る
    @Test
    fun readsOnlyWithinRange() {
        val log = CaptureLog()
        log.add("r1", 0, 2)
        log.add("r1", 3, 5)
        log.add("r2", 3, 6)
        log.add("r2", 0, 6)
        assertEquals(listOf("de"), log.all("r1", input, 3, 6))
        assertEquals(listOf("def"), log.nestedAll("r2", 1, 6) { from, to -> input.substring(from, to) })
        assertEquals("ab", log.single("r1", input, 0, 3))
    }

    @Test
    fun nestedCreatesPerSpan() {
        val log = CaptureLog()
        log.add("r1", 2, 4)
        log.add("r1", 0, 1)
        assertEquals(listOf(0..1, 2..4), log.nestedAll("r1", 0, 6) { from, to -> from..to })
        assertEquals(2..4, log.nestedSingle("r1", 2, 6) { from, to -> from..to })
        assertNull(log.nestedOptional("r2", 0, 6) { from, to -> from..to })
    }

    @Test
    fun nullLogDoesNothing() {
        val log: CaptureLog? = null
        log.record("r1", 0, 1)
        log.reset(0)
        assertEquals(0, log.mark())
    }
}
