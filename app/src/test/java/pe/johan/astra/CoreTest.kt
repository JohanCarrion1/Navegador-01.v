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

    private val filters = Filters.parse(sequenceOf(
        "! comentario", "||ads.example^", "||cdn.example/banners/", "||track.example^\$third-party",
        "@@||ads.example/ok/", "||popup.example^\$popup", "##.ad-box", "news.pe##.promo",
        "news.pe#@#.ad-box", "##div{color:red}", "a.com##+js(nobab)",
    ))

    @Test fun appliesNetworkRules() {
        assertTrue(filters.shouldBlock("x.ads.example", "/a.js", "news.pe"))
        assertFalse(filters.shouldBlock("ads.example", "/ok/a.js", "news.pe"))
        assertTrue(filters.shouldBlock("cdn.example", "/banners/1.png", "news.pe"))
        assertFalse(filters.shouldBlock("cdn.example", "/app.js", "news.pe"))
        assertFalse(filters.shouldBlock("track.example", "/", "www.track.example"))
        assertFalse(filters.shouldBlock("popup.example", "/", "news.pe"))
    }

    @Test fun hidesElementsPerSite() {
        assertEquals("", filters.genericCss())
        assertEquals(".ad-box{display:none!important}", filters.siteCss("otro.com"))
        assertEquals(".promo{display:none!important}", filters.siteCss("www.news.pe"))
        assertEquals("example.com.pe", Filters.baseDomain("www.example.com.pe"))
    }

    @Test fun blocksAdDomainsOnly() {
        assertTrue(AdBlocker.isBlocked("stats.g.doubleclick.net"))
        assertFalse(AdBlocker.isBlocked("notdoubleclick.net"))
        assertFalse(AdBlocker.isBlocked("google.com"))
    }
}
