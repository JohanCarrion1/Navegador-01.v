package pe.johan.astra

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Downloads the public filter lists on the phone, keeps them on disk and parses them. */
object FilterLists {
    private val urls = listOf(
        "https://easylist.to/easylist/easylist.txt",
        "https://easylist.to/easylist/easyprivacy.txt",
        "https://easylist-downloads.adblockplus.org/easylistspanish.txt",
    )
    private const val MAX_AGE = 3L * 24 * 60 * 60 * 1000

    @Volatile var filters: Filters? = null
        private set
    @Volatile var updatedAt = 0L
        private set
    @Volatile private var busy = false
    /** Changes every time new rules are loaded. */
    @Volatile var version = 0
        private set
    /** Script that hides ads before the page is first drawn. */
    @Volatile var hideScript: String? = null
        private set

    fun refresh(context: Context, force: Boolean = false, done: (Boolean) -> Unit = {}) {
        if (busy) return
        busy = true
        val dir = File(context.filesDir, "filters").apply { mkdirs() }
        thread {
            var ok = true
            try {
                val files = urls.map { File(dir, it.substringAfterLast('/')) }
                if (filters == null) load(files)
                val stale = files.any { !it.exists() || System.currentTimeMillis() - it.lastModified() > MAX_AGE }
                if (force || stale) {
                    urls.zip(files).forEach { (url, file) -> ok = download(url, file) && ok }
                    load(files)
                }
            } catch (e: Exception) {
                ok = false
            } finally {
                busy = false
                done(ok)
            }
        }
    }

    private fun load(files: List<File>) {
        val present = files.filter { it.exists() }
        if (present.isEmpty()) return
        val parsed = Filters.parse(present.asSequence().flatMap { it.readLines().asSequence() })
        hideScript = Scripts.style(parsed.genericCss(), "astra-generic")
        filters = parsed
        version++
        updatedAt = present.minOf { it.lastModified() }
    }

    private fun download(url: String, target: File): Boolean = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        val text = c.inputStream.bufferedReader().use { it.readText() }
        // A captive portal or an error page must not replace a good list.
        val valid = c.responseCode == 200 && text.startsWith("[Adblock")
        if (valid) {
            val tmp = File(target.path + ".tmp")
            tmp.writeText(text)
            tmp.renameTo(target)
        }
        valid
    } catch (e: Exception) {
        false
    }
}
