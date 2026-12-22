package pe.johan.astra

object AdBlocker {
    private val domains = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagmanager.com", "googletagservices.com", "adservice.google.com", "amazon-adsystem.com",
        "adnxs.com", "adsrvr.org", "criteo.com", "criteo.net", "taboola.com", "outbrain.com",
        "pubmatic.com", "rubiconproject.com", "openx.net", "casalemedia.com", "smartadserver.com",
        "moatads.com", "scorecardresearch.com", "quantserve.com", "hotjar.com", "mixpanel.com",
        "segment.io", "connect.facebook.net", "ads-twitter.com", "analytics.tiktok.com",
        "popads.net", "propellerads.com", "adsterra.com", "exoclick.com", "mgid.com",
        "revcontent.com", "yieldmo.com", "bidswitch.net", "mathtag.com", "serving-sys.com",
        "appsflyer.com", "adjust.com", "clarity.ms",
    )

    /** True when the host is a listed domain or one of its subdomains. */
    fun isBlocked(host: String?): Boolean {
        var h = host?.lowercase() ?: return false
        while (h.contains('.')) {
            if (h in domains) return true
            h = h.substringAfter('.')
        }
        return false
    }
}
