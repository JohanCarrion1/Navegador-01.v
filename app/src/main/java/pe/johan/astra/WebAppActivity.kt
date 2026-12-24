package pe.johan.astra

/** An installed site: its own window in recents, without the browser's bars. */
class WebAppActivity : MainActivity() {
    // Other apps (the generated ones) start this, so only web addresses are accepted.
    override val appUrl: String
        get() = intent.dataString?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: "https://search.brave.com"
}
