package io.github.amplextro.akord.compiler.loader

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Which generation of the plugin the loader picks for a compiler version. A wrong pick would load a plugin compiled for another
 * compiler API, so every supported version is listed here by hand, next to the generation its tests run with.
 */
class GenerationsTest {
    private val generations = parseGenerations(
        "k2_2_0=2.2.0\nk2_2_20=2.2.20\nk2_3_0=2.3.0\nk2_3_20=2.3.20\nk2_4_0=2.4.0\nk2_4_20=2.4.20\n"
    )

    private fun select(version: String) = selectGeneration(version, generations)

    @Test
    fun supportedVersions() {
        val expected = mapOf(
            "2.2.0" to "k2_2_0", "2.2.10" to "k2_2_0",
            "2.2.20" to "k2_2_20", "2.2.21" to "k2_2_20",
            "2.3.0" to "k2_3_0", "2.3.10" to "k2_3_0",
            "2.3.20" to "k2_3_20", "2.3.21" to "k2_3_20",
            "2.4.0" to "k2_4_0", "2.4.10" to "k2_4_0",
            "2.4.20" to "k2_4_20", "2.4.21" to "k2_4_20",
        )
        assertEquals(expected, expected.keys.associateWith(::select))
    }

    /** The index in the jar is the one this test assumes: a new compat directory has to be added to [supportedVersions] too. */
    @Test
    fun indexOfTheBuild() {
        val index = javaClass.classLoader.getResourceAsStream(GENERATIONS_INDEX)!!.use { it.reader().readText() }
        assertEquals(generations.map { it.name to it.firstVersion }, parseGenerations(index).map { it.name to it.firstVersion })
    }

    @Test
    fun versionsWithSuffix() {
        assertEquals("k2_4_20", select("2.4.20-RC"))
        assertEquals("k2_4_0", select("2.4.10-RC2"))
        assertEquals("k2_4_20", select("2.4.20-ij253-45"))
        assertEquals("k2_2_20", select("2.2.20-Beta1"))
    }

    /** Two-digit parts are compared as numbers: 2.10.0 is newer than 2.4.20, and 2.2.100 is not older than 2.2.20. */
    @Test
    fun partsAreNumbers() {
        assertEquals("k2_4_20", select("2.10.0"))
        assertEquals("k2_2_20", select("2.2.100"))
    }

    @Test
    fun newerThanEveryGeneration() {
        assertEquals("k2_4_20", select("2.5.0"))
        assertEquals("k2_4_20", select("3.0.0"))
    }

    @Test
    fun olderThanEveryGeneration() {
        val error = assertFailsWith<IllegalStateException> { select("2.1.21") }
        assertTrue("2.2.0" in error.message!!, error.message)
    }

    @Test
    fun unreadableVersion() {
        assertFailsWith<IllegalStateException> { select("unknown") }
    }
}
