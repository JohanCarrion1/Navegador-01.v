package pe.johan.astra

import android.app.Activity
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.*
import android.graphics.drawable.Icon
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.Toast
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Puts a site on the home screen with its own name and icon. */
object WebApps {
    private const val PAGE_INFO = """
(function(){
  function links(s){return Array.prototype.map.call(document.querySelectorAll(s),function(l){
    return {href:l.href,size:parseInt(l.getAttribute('sizes'))||0}}).sort(function(a,b){return b.size-a.size});}
  var m=document.querySelector('link[rel="manifest"]');
  var n=document.querySelector('meta[name="application-name"],meta[name="apple-mobile-web-app-title"],meta[property="og:site_name"]');
  return {manifest:m?m.href:'',name:n?n.content:'',icons:links('link[rel^="apple-touch-icon"]').concat(links('link[rel~="icon"]'))};
})()
"""

    private class Found(val name: String, val url: String, val icons: List<Pair<String, Boolean>>)

    fun add(activity: Activity, web: WebView, pageUrl: String, title: String, standalone: Boolean) {
        val manager = activity.getSystemService(ShortcutManager::class.java)
        val agent = web.settings.userAgentString
        val favicon = web.favicon
        // Without JavaScript this yields null and the defaults below are used.
        web.evaluateJavascript(PAGE_INFO) { result ->
            thread {
                val found = inspect(result, pageUrl, title, agent)
                var maskable = false
                var bitmap: Bitmap? = null
                for ((url, adaptive) in found.icons) {
                    bitmap = runCatching { decode(fetch(url, agent)) }.getOrNull()
                    if (bitmap != null) { maskable = adaptive; break }
                }
                val image = bitmap ?: favicon ?: letter(found.name)
                if (standalone) {
                    val result = runCatching {
                        Installer.install(activity.applicationContext, found.url, found.name, launcherPng(image, maskable))
                    }
                    result.exceptionOrNull()?.let {
                        activity.runOnUiThread {
                            Toast.makeText(activity, "No se pudo crear la app: ${it.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                } else activity.runOnUiThread {
                    if (!activity.isDestroyed) pin(activity, manager, found, image, maskable)
                }
            }
        }
    }

    private fun inspect(json: String, pageUrl: String, title: String, agent: String): Found {
        val page = runCatching { JSONObject(json) }.getOrNull() ?: JSONObject()
        val icons = mutableListOf<Pair<String, Boolean>>()
        var name = page.optString("name")
        var start = pageUrl
        val manifestUrl = page.optString("manifest")
        if (manifestUrl.startsWith("https://")) runCatching {
            val manifest = JSONObject(String(fetch(manifestUrl, agent)))
            listOf("short_name", "name").map { manifest.optString(it) }.firstOrNull { it.isNotBlank() }?.let { name = it }
            val list = manifest.optJSONArray("icons")
            val sized = (0 until (list?.length() ?: 0)).map { list!!.getJSONObject(it) }
                .filter { it.optString("purpose") != "monochrome" }
                .sortedByDescending { it.optString("sizes").substringBefore('x').toIntOrNull() ?: 0 }
            sized.forEach {
                icons.add(URL(URL(manifestUrl), it.getString("src")).toString() to (it.optString("purpose") == "maskable"))
            }
            // Only trust a start page on the site being installed.
            val wanted = manifest.optString("start_url")
            if (wanted.isNotBlank()) {
                val resolved = URL(URL(manifestUrl), wanted).toString()
                if (Uri.parse(resolved).host == Uri.parse(pageUrl).host) start = resolved
            }
        }
        val links = page.optJSONArray("icons")
        for (i in 0 until (links?.length() ?: 0)) icons.add(links!!.getJSONObject(i).getString("href") to false)
        val origin = Uri.parse(pageUrl).let { "${it.scheme}://${it.authority}" }
        icons.add("$origin/apple-touch-icon.png" to false)
        icons.add("$origin/favicon.ico" to false)
        val label = name.ifBlank { title }.ifBlank { Uri.parse(pageUrl).host ?: "App" }
        return Found(label.take(30), start, icons)
    }

    private fun fetch(url: String, agent: String): ByteArray {
        require(url.startsWith("https://") || url.startsWith("http://"))
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", agent)
        CookieManager.getInstance().getCookie(url)?.let { c.setRequestProperty("Cookie", it) }
        check(c.responseCode == 200)
        return c.inputStream.use { it.readBytes() }.also { check(it.size < 3_000_000) }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        // Fit inside a square without stretching wide or tall logos.
        val scale = 216f / maxOf(b.width, b.height)
        val w = b.width * scale
        val h = b.height * scale
        val out = Bitmap.createBitmap(216, 216, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(b, null, RectF((216 - w) / 2, (216 - h) / 2, (216 + w) / 2, (216 + h) / 2),
            Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun letter(name: String): Bitmap {
        val b = Bitmap.createBitmap(216, 216, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.parseColor("#353B4A"))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 110f; textAlign = Paint.Align.CENTER }
        c.drawText(name.take(1).uppercase(), 108f, 108f - (p.ascent() + p.descent()) / 2, p)
        return b
    }

    // Only the central 216 of the 324 pixels are visible, so the logo is drawn smaller than that
    // to leave the same margin as ordinary apps.
    private fun launcherPng(image: Bitmap, maskable: Boolean): ByteArray {
        val out = Bitmap.createBitmap(324, 324, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val corner = image.getPixel(2, 2)
        canvas.drawColor(if (Color.alpha(corner) < 250) Color.WHITE else corner)
        val side = if (maskable) 232f else 152f
        val from = (324 - side) / 2
        canvas.drawBitmap(image, null, RectF(from, from, from + side, from + side), Paint(Paint.FILTER_BITMAP_FLAG))
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun pin(activity: Activity, manager: ShortcutManager, found: Found, image: Bitmap, maskable: Boolean) {
        val intent = Intent(activity, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(found.url))
        val info = ShortcutInfo.Builder(activity, "link:" + found.url)
            .setShortLabel(found.name)
            .setIcon(if (maskable) Icon.createWithAdaptiveBitmap(image) else Icon.createWithBitmap(image))
            .setIntent(intent)
            .build()
        if (manager.isRequestPinShortcutSupported) manager.requestPinShortcut(info, null)
    }
}
