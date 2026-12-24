package pe.johan.astra

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Page(val title: String, val url: String)

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("astra", Context.MODE_PRIVATE)

    var engine: String
        get() = prefs.getString("engine", "Brave Search")!!
        set(v) = prefs.edit().putString("engine", v).apply()
    val searchPrefix get() = UrlUtils.engines[engine] ?: UrlUtils.engines.values.first()

    var blockAds: Boolean
        get() = prefs.getBoolean("blockAds", true)
        set(v) = prefs.edit().putBoolean("blockAds", v).apply()
    var background: Boolean
        get() = prefs.getBoolean("background", true)
        set(v) = prefs.edit().putBoolean("background", v).apply()
    var javascript: Boolean
        get() = prefs.getBoolean("js", true)
        set(v) = prefs.edit().putBoolean("js", v).apply()
    var desktop: Boolean
        get() = prefs.getBoolean("desktop", false)
        set(v) = prefs.edit().putBoolean("desktop", v).apply()
    var textZoom: Int
        get() = prefs.getInt("zoom", 100)
        set(v) = prefs.edit().putInt("zoom", v.coerceIn(50, 200)).apply()
    var blocked: Long
        get() = prefs.getLong("blocked", 0)
        set(v) = prefs.edit().putLong("blocked", v).apply()

    fun pages(key: String): MutableList<Page> {
        val a = JSONArray(prefs.getString(key, "[]"))
        return MutableList(a.length()) {
            val o = a.getJSONObject(it)
            Page(o.getString("t"), o.getString("u"))
        }
    }

    fun save(key: String, list: List<Page>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("t", it.title).put("u", it.url)) }
        prefs.edit().putString(key, a.toString()).apply()
    }

    fun addHistory(p: Page) {
        val h = pages("history")
        h.removeAll { it.url == p.url }
        h.add(0, p)
        save("history", h.take(300))
    }
}
