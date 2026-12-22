package pe.johan.astra

import java.net.URLEncoder

object UrlUtils {
    val engines = linkedMapOf(
        "Brave Search" to "https://search.brave.com/search?q=",
        "Google" to "https://www.google.com/search?q=",
        "DuckDuckGo" to "https://duckduckgo.com/?q=",
        "Bing" to "https://www.bing.com/search?q=",
    )

    private val domain = Regex("""^(localhost|(\d{1,3}\.){3}\d{1,3}|[\p{L}\p{N}-]+(\.[\p{L}\p{N}-]+)*\.\p{L}{2,})(:\d{1,5})?([/?#]\S*)?$""")

    /** Brave Search results already have their own search box, so Astra's bar is redundant there. */
    fun hasOwnSearchBar(url: String): Boolean {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        return u.scheme == "https" && u.host == "search.brave.com" &&
            u.rawQuery?.split('&')?.any { it.startsWith("q=") } == true
    }

    /** Converts what was typed into a URL. Only http(s) is ever opened; anything else is searched. */
    fun resolve(input: String, searchPrefix: String): String {
        val text = input.trim()
        return when {
            text.startsWith("http://", true) || text.startsWith("https://", true) -> text
            domain.matches(text) -> "https://$text"
            else -> searchPrefix + URLEncoder.encode(text, "UTF-8")
        }
    }
}
