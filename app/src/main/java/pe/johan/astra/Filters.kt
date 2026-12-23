package pe.johan.astra

/**
 * The subset of the Adblock Plus syntax (EasyList, EasyPrivacy) that a WebView can apply:
 * domain and path network rules, their exceptions, and element hiding by CSS selector.
 * Rules with options it cannot honour are skipped, so it errs towards not breaking pages.
 */
class Filters private constructor() {
    private class Rule(val path: String, val thirdPartyOnly: Boolean)

    private val block = HashMap<String, MutableList<Rule>>()
    private val allow = HashMap<String, MutableList<Rule>>()
    private val generic = LinkedHashSet<String>()
    private val specific = HashMap<String, MutableList<String>>()
    private val unhidden = HashMap<String, MutableSet<String>>()
    var size = 0
        private set

    fun shouldBlock(host: String, path: String, pageHost: String): Boolean {
        val third = baseDomain(host) != baseDomain(pageHost)
        return matches(block, host, path, third) && !matches(allow, host, path, third)
    }

    private fun matches(map: Map<String, List<Rule>>, host: String, path: String, third: Boolean) =
        suffixes(host).any { h ->
            map[h]?.any { (third || !it.thirdPartyOnly) && path.startsWith(it.path) } == true
        }

    // Selectors with an exception somewhere cannot go in the shared stylesheet.
    private val excepted by lazy { unhidden.values.flatten().toSet() }

    private fun rules(selectors: Sequence<String>) = selectors.joinToString("") { "$it{display:none!important}" }

    /** Hiding rules valid on every site. One rule per selector: a bad one only loses itself. */
    fun genericCss() = rules(generic.asSequence().filter { it !in excepted })

    /** Hiding rules that depend on the site, to be added to [genericCss]. */
    fun siteCss(pageHost: String): String {
        val exceptions = suffixes(pageHost).flatMap { unhidden[it].orEmpty() }.toSet() + unhidden[""].orEmpty()
        val own = suffixes(pageHost).flatMap { specific[it].orEmpty().asSequence() }
        val restored = generic.asSequence().filter { it in excepted }
        return rules((restored + own).filter { it !in exceptions })
    }

    private fun add(raw: String) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) return
        val hide = cosmetic.find(line)
        if (hide != null) {
            val (domains, marker, selector) = hide.destructured
            // Braces would let a list write arbitrary CSS; the rest is extended syntax CSS lacks.
            if (selector.any { it == '{' || it == '}' } || selector.startsWith("+js") ||
                selector.contains(":has-text") || selector.contains(":-abp-")) return
            val hosts = domains.split(',').filter { it.isNotEmpty() }
            if (hosts.any { it.startsWith("~") || it.contains('*') }) return
            when {
                marker == "#@#" -> hosts.ifEmpty { listOf("") }.forEach { unhidden.getOrPut(it) { HashSet() }.add(selector) }
                hosts.isEmpty() -> generic.add(selector)
                else -> hosts.forEach { specific.getOrPut(it) { ArrayList() }.add(selector) }
            }
            size++
            return
        }
        val exception = line.startsWith("@@")
        val m = network.matchEntire(line.removePrefix("@@")) ?: return
        val (host, path, options) = m.destructured
        var thirdParty = false
        for (o in options.split(',').filter { it.isNotEmpty() }) {
            when (o) {
                "third-party", "3p" -> thirdParty = true
                "script", "image", "stylesheet", "xmlhttprequest", "subdocument", "object", "media", "font",
                "ping", "other", "websocket", "important" -> thirdParty = true // type unknown here: third party only
                else -> return
            }
        }
        (if (exception) allow else block).getOrPut(host.lowercase()) { ArrayList(1) }.add(Rule(path, thirdParty))
        size++
    }

    companion object {
        private val cosmetic = Regex("""^([^#/|@"]*)(##|#@#)(.+)$""")
        private val network = Regex("""^\|\|([A-Za-z0-9.-]+)\^?(/[^*^|$]*)?[\^|*]?(?:\$(.*))?$""")

        fun parse(lines: Sequence<String>) = Filters().also { f -> lines.forEach(f::add) }

        private fun suffixes(host: String): Sequence<String> =
            generateSequence(host.lowercase()) { if (it.contains('.')) it.substringAfter('.') else null }
                .filter { it.contains('.') }

        fun baseDomain(host: String): String {
            val p = host.lowercase().split('.')
            val secondLevel = p.size > 2 && p.last().length == 2 && p[p.size - 2] in setOf("com", "co", "net", "org", "gob", "edu")
            return p.takeLast(if (secondLevel) 3 else 2).joinToString(".")
        }
    }
}
