package pe.johan.astra

import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private val s = "https://s/?q="

    @Test fun resolvesAddresses() {
        assertEquals("https://senati.edu.pe", UrlUtils.resolve("senati.edu.pe", s))
        assertEquals("http://a.com/x", UrlUtils.resolve(" http://a.com/x ", s))
        assertEquals("https://192.168.1.1:8080", UrlUtils.resolve("192.168.1.1:8080", s))
        assertEquals(s + "miel+de+abeja", UrlUtils.resolve("miel de abeja", s))
    }

    @Test fun neverOpensDangerousSchemes() {
        listOf("javascript:alert(1)", "file:///sdcard/a", "content://x", "data:text/html,a").forEach {
            assertTrue(UrlUtils.resolve(it, s).startsWith(s))
        }
    }

    @Test fun hidesBarOnlyOnBraveResults() {
        assertTrue(UrlUtils.hasOwnSearchBar("https://search.brave.com/search?q=YouTube"))
        assertFalse(UrlUtils.hasOwnSearchBar("https://search.brave.com/"))
        assertFalse(UrlUtils.hasOwnSearchBar("https://search.brave.com.evil.com/search?q=a"))
        assertFalse(UrlUtils.hasOwnSearchBar("https://youtube.com/results?q=a"))
    }

    @Test fun blocksAdDomainsOnly() {
        assertTrue(AdBlocker.isBlocked("stats.g.doubleclick.net"))
        assertFalse(AdBlocker.isBlocked("notdoubleclick.net"))
        assertFalse(AdBlocker.isBlocked("google.com"))
    }
}
