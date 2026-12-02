package sample.app

import sample.grammars.SemVer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GrammarsTest {
    @Test
    fun semVer() {
        val m = SemVer.matchEntire("1.20.3-alpha.1+exp.sha.5114f85")!!
        assertEquals(listOf("1", "20", "3"), listOf(m.major, m.minor, m.patch))
        assertEquals("alpha.1", m.preRelease)
        assertEquals("exp.sha.5114f85", m.build)
        assertFalse(SemVer.matches("1.2"))
        assertFalse(SemVer.matches("01.2.3"))
        assertFalse(SemVer.matches("1.2.3-01"))
        assertTrue(SemVer.matches("1.2.3-0a"))
    }

    @Test
    fun httpsUrl() {
        val uri = HttpsUrl.matchEntire("https://user@example.com:8443/a/b?q=1#top")!!.uri
        assertEquals("https", uri.scheme)
        assertEquals("user", uri.userInfo)
        assertEquals("example.com", uri.host)
        assertEquals("8443", uri.port)
        assertEquals("/a/b", uri.path)
        assertEquals("q=1", uri.query)
        assertEquals("top", uri.fragment)
        assertNull(HttpsUrl.matchEntire("http://example.com/"))
    }

    @Test
    fun dependency() {
        val m = Dependency.matchEntire("io.github.amplextro:akord-runtime:0.9.0-beta.1")!!
        assertEquals("io.github.amplextro", m.group)
        assertEquals("akord-runtime", m.name)
        assertEquals("9", m.version.minor)
        assertEquals("beta.1", m.version.preRelease)
    }

    @Test
    fun memoizedExpr() {
        assertTrue(Expr.matches("(".repeat(30) + "a" + ")".repeat(30)))
        assertEquals(listOf("x", "a", "b"), Expr.matchEntire("x=(a+b)+1")!!.name)
    }
}
