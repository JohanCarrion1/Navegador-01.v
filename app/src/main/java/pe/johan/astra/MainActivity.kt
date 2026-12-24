package pe.johan.astra

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.DownloadManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicLong

private const val REQUEST_FILE = 1
private val blocked = AtomicLong()
private const val REQUEST_ROLE = 2
private const val REQUEST_NOTIFICATIONS = 3
private const val PRIVATE_PROFILE = "incognito"
private const val ALLOW_ZOOM = "(function(){var m=document.querySelector('meta[name=viewport]');" +
    "if(m)m.setAttribute('content','width=device-width, initial-scale=1, minimum-scale=0.5, maximum-scale=5, user-scalable=yes');})()"

class Tab(val web: AstraWebView, val incognito: Boolean) {
    var scripts = listOf<ScriptHandler>()
    var siteScript: ScriptHandler? = null
    var siteHost = ""
    var leaving = false   // the user asked to go somewhere else
    var filtersVersion = 0
    var url = ""          // empty = new tab page
    var title = "Nueva pestaña"
    @Volatile var javascriptHost = ""
}

open class MainActivity : Activity() {
    /** Start page when running as an installed site; null in the browser. */
    protected open val appUrl: String? get() = null
    private val isApp get() = appUrl != null
    private lateinit var store: Store
    private val tabs = mutableListOf<Tab>()
    private var current = 0
    private val tab get() = tabs[current]
    private var desktop = false   // as applied to this window's pages

    private lateinit var root: FrameLayout
    private lateinit var address: EditText
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var exitPill: LinearLayout
    private var immersive = false
    private var playing: Tab? = null
    private var audible = false
    private lateinit var lock: ImageView
    private lateinit var progress: ProgressBar
    private lateinit var content: FrameLayout
    private lateinit var home: FrameLayout
    private lateinit var mars: MarsView
    private lateinit var stats: LinearLayout
    private lateinit var tabCount: TextView
    private var panel: View? = null
    private var fullscreen: View? = null
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        blocked.set(maxOf(blocked.get(), store.blocked))
        desktop = store.desktop
        buildUi()
        val start = appUrl
        if (start != null) {
            bottomBar.visibility = View.GONE
            newTab(start, false)
        } else {
            clearPrivateData()
            store.pages("tabs").forEach { newTab(it.url, false, it.title) }
            if (tabs.isEmpty()) newTab("", false)
        }
        FilterLists.refresh(applicationContext)
        setUpPlaybackControls()
        if (!isApp) openIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!isApp) openIntent(intent)
    }

    private fun openIntent(i: Intent?) {
        val uri = i?.data ?: return
        if (i.action == Intent.ACTION_VIEW && uri.scheme?.lowercase() in listOf("http", "https")) {
            closePanel()
            if (tab.url.isEmpty() && !tab.incognito) load(uri.toString()) else newTab(uri.toString(), false)
        }
    }

    override fun onPause() {
        super.onPause()
        store.blocked = blocked.get()
        if (!isApp) store.save("tabs", tabs.filter { !it.incognito }.map { Page(it.title, it.url) })
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        stopPlayback()
        watcher.removeCallbacks(watch)
        tabs.forEach { it.web.destroy() }
        super.onDestroy()
    }

    // ---------- layout ----------

    private fun buildUi() {
        root = FrameLayout(this).apply { setBackgroundColor(BAR) }
        val main = column()

        topBar = row().apply { round(FIELD, 10); setPadding(dp(4), 0, dp(4), 0) }
        lock = ImageView(this).apply { setImageResource(R.drawable.planet); scaleX = 0.9f; scaleY = 0.9f }
        topBar.addView(lock, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginStart = dp(4) })
        address = EditText(this).apply {
            hint = "Buscar o escribir una URL"
            setTextColor(TXT)
            setHintTextColor(DIM)
            textSize = 16f
            setSingleLine()
            background = null
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            setOnFocusChangeListener { _, focused ->
                setText(if (focused) tab.url else shortAddress(tab.url))
                if (focused) selectAll()
                updateTopBar()
            }
            setOnEditorActionListener { _, _, _ ->
                val typed = text.toString()
                if (typed.isNotBlank()) load(UrlUtils.resolve(typed, store.searchPrefix))
                true
            }
        }
        topBar.addView(address, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) })
        topBar.addView(iconButton(R.drawable.i_shield, "Escudos") { showShields() })
        main.addView(topBar, LinearLayout.LayoutParams(-1, dp(46)).apply { setMargins(dp(8), dp(6), dp(8), dp(6)) })

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        main.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))

        content = FrameLayout(this)
        home = buildHome()
        content.addView(home)
        main.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        bottomBar = row()
        fun slot(v: View) = bottomBar.addView(FrameLayout(this).apply {
            addView(v, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        slot(iconButton(R.drawable.i_home, "Inicio") { homePressed() })
        slot(iconButton(R.drawable.i_bookmark, "Favoritos") { showPages("bookmarks", "Favoritos") })
        slot(iconButton(R.drawable.i_search, "Buscar") { focusAddress() })
        tabCount = label("1", 13f).apply {
            gravity = Gravity.CENTER
            contentDescription = "Pestañas"
            background = android.graphics.drawable.GradientDrawable().apply {
                setStroke(dp(2), TXT); cornerRadius = dp(5).toFloat()
            }
        }
        bottomBar.addView(FrameLayout(this).apply {
            addView(tabCount, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            ripple()
            setOnClickListener { showTabs() }
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        slot(iconButton(R.drawable.i_more, "Menú") { showMenu() })
        main.addView(bottomBar)

        root.addView(main)

        // Shown only in full screen, while the status bar is pulled down.
        exitPill = row().apply { round(Color.argb(235, 30, 30, 32), 0); visibility = View.GONE }
        exitPill.addView(iconButton(R.drawable.i_back, "Página anterior") { back() })
        exitPill.addView(item(R.drawable.i_fullscreen_exit, "Salir de pantalla completa") { showImmersive(false) },
            LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(exitPill, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                if (immersive) showExitBar(insets.isVisible(WindowInsets.Type.statusBars()))
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                @Suppress("DEPRECATION")
                insets.consumeSystemWindowInsets()
            }
        }
        if (Build.VERSION.SDK_INT < 30) {
            @Suppress("DEPRECATION")
            window.decorView.setOnSystemUiVisibilityChangeListener { flags ->
                if (immersive) showExitBar(flags and View.SYSTEM_UI_FLAG_FULLSCREEN == 0)
            }
        }
        setContentView(root)
    }

    private fun buildHome(): FrameLayout {
        val frame = FrameLayout(this)
        mars = MarsView(this)
        frame.addView(mars)
        val col = column().apply { setPadding(dp(12), dp(12), dp(12), dp(12)) }
        stats = column().apply { round(Color.argb(190, 0, 0, 0), 14); setPadding(dp(14), dp(12), dp(14), dp(14)) }
        col.addView(stats)
        val shortcuts = row()
        listOf(
            Page("SENATI", "https://www.senati.edu.pe"), Page("ChatGPT", "https://chatgpt.com"),
            Page("Google", "https://www.google.com"), Page("GitHub", "https://github.com"),
            Page("YouTube", "https://m.youtube.com"),
        ).forEach { p ->
            val c = column().apply { gravity = Gravity.CENTER_HORIZONTAL; ripple(); setOnClickListener { load(p.url) } }
            c.addView(label(p.title.take(1), 20f, MARS).apply { gravity = Gravity.CENTER; round(CARD, 26) },
                LinearLayout.LayoutParams(dp(50), dp(50)))
            c.addView(label(p.title, 12f).apply { gravity = Gravity.CENTER; setSingleLine() })
            shortcuts.addView(c, LinearLayout.LayoutParams(0, -2, 1f))
        }
        col.addView(shortcuts, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
        frame.addView(col)
        return frame
    }

    private fun refreshHome() {
        mars.incognito = tab.incognito
        stats.removeAllViews()
        if (tab.incognito) {
            stats.addView(label("Pestaña de incógnito", 18f))
            stats.addView(label("No se guarda historial. Tu operador y los sitios que visitas aún pueden verte.", 13f, DIM))
            return
        }
        stats.addView(label("Estadísticas de privacidad", 14f))
        val n = blocked.get()
        val values = listOf(
            (if (n >= 1000) "%.1fK".format(n / 1000.0) else "$n") to "Rastreadores y anuncios bloqueados",
            "%.1f MB".format(n * 0.013) to "Datos ahorrados (est.)",
            "${n * 50 / 1000} s" to "Tiempo ahorrado (est.)",
        )
        val r = LinearLayout(this)
        values.forEachIndexed { i, (value, name) ->
            val c = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
            c.addView(label(value, 26f, if (i == 0) MARS else TXT))
            c.addView(label(name, 12f).apply { gravity = Gravity.CENTER })
            r.addView(c, LinearLayout.LayoutParams(0, -2, 1f))
        }
        stats.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
    }

    // ---------- tabs ----------

    private fun newTab(url: String, incognito: Boolean, title: String? = null) {
        val t = createTab(incognito)
        if (title != null) t.title = title
        tabs.add(t)
        content.addView(t.web, 0)
        select(tabs.lastIndex)
        if (url.isNotEmpty()) load(url)
    }

    private fun select(index: Int) {
        current = index
        tabs.forEachIndexed { i, t -> t.web.visibility = if (i == index && t.url.isNotEmpty()) View.VISIBLE else View.GONE }
        home.visibility = if (tab.url.isEmpty()) View.VISIBLE else View.GONE
        if (tab.url.isEmpty()) {
            if (immersive) showImmersive(false)
            refreshHome()
        }
        // Incognito pages are kept out of screenshots and the recent apps preview.
        if (tab.incognito) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        progress.visibility = View.INVISIBLE
        tabCount.text = "${tabs.size}"
        showAddress()
    }

    private fun closeTab(t: Tab) {
        val index = tabs.indexOf(t)
        if (index < 0) return
        if (t === playing) stopPlayback()
        tabs.removeAt(index)
        content.removeView(t.web)
        t.web.destroy()
        if (t.incognito && tabs.none { it.incognito }) clearPrivateData()
        if (tabs.isEmpty()) newTab("", false)
        else select(if (current > index) current - 1 else current.coerceAtMost(tabs.lastIndex))
    }

    private fun privateProfilesSupported() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    private fun cookiesFor(t: Tab): CookieManager =
        if (t.incognito && privateProfilesSupported()) WebViewCompat.getProfile(t.web).cookieManager
        else CookieManager.getInstance()

    private fun clearPrivateData() {
        if (!privateProfilesSupported()) return
        val p = ProfileStore.getInstance().getProfile(PRIVATE_PROFILE) ?: return
        p.cookieManager.removeAllCookies(null)
        p.webStorage.deleteAllData()
        p.geolocationPermissions.clearAll()
    }

    private fun load(url: String) {
        tab.leaving = true
        tab.url = url
        tab.javascriptHost = Uri.parse(url).host ?: ""
        tab.web.settings.javaScriptEnabled = store.javascript
        prepareHiding(tab, tab.javascriptHost)
        home.visibility = View.GONE
        tab.web.visibility = View.VISIBLE
        tab.web.loadUrl(url)
        hideKeyboard()
        showAddress()
    }

    private fun homePressed() {
        closePanel()
        // With music on, the home page opens in another tab so the song is not interrupted.
        if (audible && tab === playing && tab.url.isNotEmpty()) newTab("", tab.incognito) else goHome()
    }

    private fun goHome() {
        closePanel()
        tab.web.stopLoading()
        tab.url = ""
        tab.title = "Nueva pestaña"
        hideKeyboard()
        select(current)
    }

    private fun showAddress() {
        address.clearFocus()
        address.setText(shortAddress(tab.url))
        val secure = tab.url.startsWith("https://")
        lock.setImageResource(when {
            tab.url.isEmpty() -> R.drawable.planet
            secure -> R.drawable.i_lock
            else -> R.drawable.i_shield
        })
        val scale = if (tab.url.isEmpty()) 0.9f else 0.7f
        lock.scaleX = scale
        lock.scaleY = scale
        lock.contentDescription = if (secure) "Conexión cifrada" else "Sin cifrar"
        if (tab.url.startsWith("http://")) lock.setColorFilter(MARS) else lock.clearColorFilter()
        updateTopBar()
    }

    private fun shortAddress(url: String) = Uri.parse(url).host?.removePrefix("www.") ?: url

    private fun updateTopBar() {
        val home = appUrl?.let { Uri.parse(it).host }
        val host = Uri.parse(tab.url).host
        val inside = home != null && host != null && Filters.baseDomain(host) == Filters.baseDomain(home)
        val hide = immersive || inside || (UrlUtils.hasOwnSearchBar(tab.url) && !address.hasFocus())
        topBar.visibility = if (hide) View.GONE else View.VISIBLE
    }

    private fun showImmersive(on: Boolean) {
        immersive = on
        bottomBar.visibility = if (on) View.GONE else View.VISIBLE
        exitPill.visibility = View.GONE
        root.removeCallbacks(hideAgain)
        if (on) { hideKeyboard(); toast("Desliza desde arriba para salir") }
        updateTopBar()
        applySystemBars()
    }

    private val hideAgain = Runnable { applySystemBars() }

    private fun showExitBar(show: Boolean) {
        exitPill.visibility = if (show) View.VISIBLE else View.GONE
        root.removeCallbacks(hideAgain)
        if (show) root.postDelayed(hideAgain, 4000)
    }

    /** Hides the status and navigation bars in full screen; a swipe from the edge brings them back. */
    private fun applySystemBars() {
        val hide = immersive || fullscreen != null
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                // In page full screen the bars must really appear, so the app notices and offers the exit.
                it.systemBarsBehavior = if (immersive && fullscreen == null) 1 // BEHAVIOR_DEFAULT
                    else WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (hide) it.hide(WindowInsets.Type.systemBars()) else it.show(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (hide)
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    (if (immersive && fullscreen == null) View.SYSTEM_UI_FLAG_IMMERSIVE else View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
            else 0
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBars()
    }

    private fun focusAddress() {
        closePanel()
        topBar.visibility = View.VISIBLE
        address.requestFocus()
        address.selectAll()
        getSystemService(InputMethodManager::class.java).showSoftInput(address, 0)
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
        address.clearFocus()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTab(incognito: Boolean): Tab {
        val web = AstraWebView(this)
        // Must happen before anything else touches the WebView.
        if (incognito && privateProfilesSupported()) WebViewCompat.setProfile(web, PRIVATE_PROFILE)
        val t = Tab(web, incognito)
        web.visibility = View.GONE
        web.settings.apply {
            javaScriptEnabled = store.javascript
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            builtInZoomControls = true
            textZoom = store.textZoom
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            if (incognito) cacheMode = WebSettings.LOAD_NO_CACHE
        }
        cookiesFor(t).setAcceptThirdPartyCookies(web, false)
        applyUserAgent(t)
        applyScripts(t)

        web.webViewClient = object : WebViewClient() {
            // Runs on a background thread.
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.isForMainFrame || !store.blockAds) return null
                val host = request.url.host
                if (host == null || host == t.javascriptHost) return null
                val listed = FilterLists.filters?.shouldBlock(host, request.url.path ?: "", t.javascriptHost) == true
                if (!listed && !AdBlocker.isBlocked(host)) return null
                blocked.incrementAndGet()
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme?.lowercase()
                if (scheme == "http" || scheme == "https") {
                    if (request.isForMainFrame) prepareHiding(t, request.url.host ?: "")
                    return false
                }
                if (request.hasGesture()) openExternal(request.url)
                return true
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                t.leaving = false
                if (t.url.isEmpty()) return
                t.url = url
                t.javascriptHost = Uri.parse(url).host ?: ""
                prepareHiding(t, t.javascriptHost)
                if (t === tab) showAddress()
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                if (t.url.isEmpty() || !url.startsWith("http")) return
                t.url = url
                if (t === tab && !address.hasFocus()) showAddress()
            }

            override fun onPageCommitVisible(view: WebView, url: String) = hideAds(view, url)

            override fun onPageFinished(view: WebView, url: String) {
                hideAds(view, url)
                // For phones whose WebView cannot run scripts at document start.
                if (store.blockAds) view.evaluateJavascript(Scripts.SKIP_YOUTUBE_ADS, null)
                if (store.background && t.scripts.isEmpty()) view.evaluateJavascript(Scripts.KEEP_PLAYING, null)
                // Many sites forbid pinch zoom; lift that restriction.
                view.evaluateJavascript(ALLOW_ZOOM, null)
                if (t.incognito || t.url.isEmpty()) return
                store.addHistory(Page(view.title ?: url, url))
            }

            // Invalid certificates are never accepted.
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                toast("Certificado no válido: conexión bloqueada")
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, value: Int) {
                if (t !== tab) return
                progress.progress = value
                progress.visibility = if (value < 100 && t.url.isNotEmpty()) View.VISIBLE else View.INVISIBLE
            }

            override fun onReceivedTitle(view: WebView, title: String) {
                if (t.url.isNotEmpty()) t.title = title
                if (isApp) describeTask(title, view.favicon)
            }

            override fun onReceivedIcon(view: WebView, icon: Bitmap) {
                if (isApp) describeTask(t.title, icon)
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                fullscreen = view
                fullscreenDone = callback
                view.setBackgroundColor(Color.BLACK)
                root.addView(view)
                applySystemBars()
            }

            override fun onHideCustomView() = exitFullscreen()

            override fun onPermissionRequest(request: PermissionRequest) {
                val drm = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                if (drm !in request.resources) return request.deny()
                AlertDialog.Builder(this@MainActivity)
                    .setMessage("${request.origin.host} quiere reproducir contenido protegido")
                    .setNegativeButton("No permitir") { _, _ -> request.deny() }
                    .setPositiveButton("Permitir") { _, _ -> request.grant(arrayOf(drm)) }
                    .setOnCancelListener { request.deny() }
                    .show()
            }

            override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean {
                // Links tapped inside a page still ask, so half-filled forms are not lost by accident.
                if (!t.leaving) return false
                result.confirm()
                return true
            }

            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    startActivityForResult(params.createIntent(), REQUEST_FILE)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }
        }
        web.setDownloadListener { url, agent, disposition, mime, _ -> confirmDownload(t, url, agent, disposition, mime) }
        return t
    }

    private fun documentStart() = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    /** Puts the current rules in place for the documents about to load. */
    private fun prepareHiding(t: Tab, host: String) {
        if (!documentStart()) return
        if (t.filtersVersion != FilterLists.version) applyScripts(t)
        if (!store.blockAds || host == t.siteHost) return
        val css = FilterLists.filters?.siteCss(host) ?: return
        t.siteScript?.remove()
        t.siteHost = host
        t.siteScript = if (css.isEmpty()) null
            else WebViewCompat.addDocumentStartJavaScript(t.web, Scripts.style(css, "astra-site", host), setOf("*"))
    }

    // For what document start did not cover: redirects, first launch and old WebViews.
    private fun hideAds(view: WebView, url: String) {
        val host = Uri.parse(url).host ?: return
        val filters = FilterLists.filters ?: return
        if (!store.blockAds) return
        view.evaluateJavascript(Scripts.style(filters.siteCss(host), "astra-site"), null)
        if (!documentStart()) view.evaluateJavascript(Scripts.style(filters.genericCss(), "astra-generic"), null)
    }

    private fun applyScripts(t: Tab) {
        t.web.keepPlaying = store.background
        t.scripts.forEach { it.remove() }
        t.scripts = emptyList()
        t.siteScript?.remove()
        t.siteScript = null
        t.siteHost = ""
        t.filtersVersion = FilterLists.version
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val wanted = listOfNotNull(
            Scripts.KEEP_PLAYING.takeIf { store.background },
            Scripts.MEDIA_BRIDGE.takeIf { store.background },
            Scripts.SKIP_YOUTUBE_ADS.takeIf { store.blockAds },
            FilterLists.hideScript?.takeIf { store.blockAds },
        )
        t.scripts = wanted.map { WebViewCompat.addDocumentStartJavaScript(t.web, it, setOf("*")) }
    }

    // ---------- background playback ----------

    // Checks the page every so often: simpler and safer than giving web pages a bridge into the app.
    private val watcher = Handler(Looper.getMainLooper())
    private val watch = object : Runnable {
        override fun run() {
            watchPlayback()
            watcher.postDelayed(this, 1500)
        }
    }

    private fun watchPlayback() {
        if (!store.background) return stopPlayback()
        val visible = tab
        readPlaying(visible) { now ->
            if (now != null && now.playing) {
                playing = visible
                audible = true
                publish(visible, now)
            } else {
                val last = playing ?: return@readPlaying
                readPlaying(last) {
                    audible = it?.playing == true
                    if (it == null) stopPlayback() else publish(last, it)
                }
            }
        }
    }

    private fun readPlaying(t: Tab, done: (NowPlaying?) -> Unit) {
        if (t.url.isEmpty()) return done(null)
        t.web.evaluateJavascript(Scripts.NOW_PLAYING) { result ->
            if (t !in tabs) return@evaluateJavascript
            done(runCatching {
                val o = JSONObject(result)
                NowPlaying(o.getString("title"), o.getString("artist"), o.getString("art"),
                    o.getBoolean("playing"), o.getLong("position"), o.getLong("duration"))
            }.getOrNull())
        }
    }

    private fun publish(t: Tab, now: NowPlaying) {
        PlaybackService.onCommand = { name, position ->
            playing?.web?.evaluateJavascript(Scripts.command(name, position), null)
        }
        // An installed site lives in its own app's task, so the notification reopens that app.
        PlaybackService.openWindow = appUrl?.let { url ->
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(ApkMaker.packageFor(url), "pe.johan.shell.Launch")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        } ?: Intent(this, MainActivity::class.java)
        // Incognito details stay off the lock screen.
        PlaybackService.publish(this, if (t.incognito)
            now.copy(title = "Reproducción privada", artist = "Astra", artUrl = "") else now)
    }

    private fun stopPlayback() {
        if (playing == null) return
        playing = null
        audible = false
        PlaybackService.stop(this)
    }

    override fun onStart() {
        super.onStart()
        tabs.forEach { it.web.settings.textZoom = store.textZoom }
        if (desktop != store.desktop) {
            desktop = store.desktop
            tabs.forEach { applyUserAgent(it); if (it.url.isNotEmpty()) it.web.reload() }
        }
        FilterLists.refresh(applicationContext)
    }

    private fun setUpPlaybackControls() {
        watcher.post(watch)
        if (Build.VERSION.SDK_INT >= 33 && store.background &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    private fun openExternal(uri: Uri) {
        try {
            val i = if (uri.scheme == "intent") Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                    else if (uri.scheme in listOf("mailto", "tel", "sms", "geo", "market", "whatsapp", "tg")) Intent(Intent.ACTION_VIEW, uri)
                    else return
            // A web page must not be able to pick a private component of another app.
            i.addCategory(Intent.CATEGORY_BROWSABLE)
            i.component = null
            i.selector = null
            startActivity(i)
        } catch (e: Exception) {
            toast("No hay una app para abrir este enlace")
        }
    }

    private fun confirmDownload(t: Tab, url: String, agent: String, disposition: String?, mime: String?) {
        if (!url.startsWith("http")) return toast("Este tipo de descarga aún no está soportado")
        val name = URLUtil.guessFileName(url, disposition, mime)
        AlertDialog.Builder(this).setTitle("¿Descargar archivo?").setMessage(name)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Descargar") { _, _ ->
                val request = DownloadManager.Request(Uri.parse(url))
                    .addRequestHeader("User-Agent", agent)
                    .setMimeType(mime)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                cookiesFor(t).getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
                getSystemService(DownloadManager::class.java).enqueue(request)
                toast("Descargando $name")
            }.show()
    }

    private fun applyUserAgent(t: Tab) {
        t.web.settings.userAgentString = if (desktop)
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
        else null
    }

    // ---------- menu and panels ----------

    private fun showPanel(view: View) {
        closePanel()
        hideKeyboard()
        panel = view
        root.addView(view)
    }

    private fun closePanel() {
        panel?.let { root.removeView(it) }
        panel = null
    }

    private fun screen(title: String, body: LinearLayout.() -> Unit): View {
        val page = column().apply { setBackgroundColor(BAR); isClickable = true }
        val header = row()
        header.addView(iconButton(R.drawable.i_back, "Volver") { closePanel() })
        header.addView(label(title, 20f), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) })
        page.addView(header)
        page.addView(ScrollView(this).apply { addView(column().apply(body)) }, LinearLayout.LayoutParams(-1, 0, 1f))
        return page
    }

    private fun showMenu() {
        val scrim = FrameLayout(this).apply { setOnClickListener { closePanel() } }
        val list = column()
        fun add(icon: Int, title: String, action: () -> Unit) =
            list.addView(item(icon, title) { closePanel(); action() })
        add(R.drawable.i_add, "Nueva pestaña") { newTab("", false) }
        add(R.drawable.i_incognito, "Nueva pestaña de incógnito") {
            if (privateProfilesSupported()) newTab("", true)
            else toast("Actualiza Android System WebView para usar incógnito")
        }
        add(R.drawable.i_history, "Historial") { showPages("history", "Historial") }
        add(R.drawable.i_download, "Descargas") {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        }
        add(R.drawable.i_bookmark, "Favoritos") { showPages("bookmarks", "Favoritos") }
        add(R.drawable.i_star, "Añadir a favoritos") { bookmark() }
        add(R.drawable.i_download, "Instalar app") { addToHome(true) }
        add(R.drawable.i_add, "Crear acceso directo") { addToHome(false) }
        add(R.drawable.i_desktop, if (desktop) "Ver sitio para móvil" else "Ver sitio de escritorio") {
            desktop = !desktop
            store.desktop = desktop
            tabs.forEach { applyUserAgent(it) }
            if (tab.url.isNotEmpty()) tab.web.reload()
        }
        add(R.drawable.i_fullscreen, "Pantalla completa") {
            if (tab.url.isEmpty()) toast("Abre una página primero") else showImmersive(true)
        }
        list.addView(zoomRow())
        add(R.drawable.i_settings, "Configuración") { showSettings() }
        add(R.drawable.planet, "Usar Astra por defecto") { makeDefault() }

        val actions = row()
        fun action(icon: Int, name: String, run: () -> Unit) = actions.addView(
            iconButton(icon, name) { closePanel(); run() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        action(R.drawable.i_back, "Atrás") { if (tab.url.isNotEmpty()) back() }
        action(R.drawable.i_forward, "Adelante") { if (tab.url.isNotEmpty() && tab.web.canGoForward()) tab.web.goForward() }
        action(R.drawable.i_share, "Compartir") {
            if (tab.url.isNotEmpty()) startActivity(Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab.url), "Compartir"))
        }
        action(R.drawable.i_reload, "Recargar") { if (tab.url.isNotEmpty()) tab.web.reload() }

        val card = column().apply { round(CARD, 22); isClickable = true; clipToOutline = true }
        card.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        card.addView(actions)
        // Wraps to the content but shrinks (and scrolls) in landscape.
        val height = minOf(dp(590), root.height - root.paddingTop - root.paddingBottom - dp(16))
        scrim.addView(card, FrameLayout.LayoutParams(dp(310), height, Gravity.BOTTOM or Gravity.END)
            .apply { setMargins(dp(8), dp(8), dp(8), dp(8)) })
        showPanel(scrim)
    }

    private fun zoomRow() = row().apply {
        setPadding(dp(18), 0, dp(8), 0)
        val value = label("${store.textZoom}%", 15f).apply {
            gravity = Gravity.CENTER
            setOnClickListener { setZoom(100); text = "100%" }
        }
        fun step(sign: String, name: String, delta: Int) = label(sign, 24f).apply {
            gravity = Gravity.CENTER
            contentDescription = name
            ripple()
            setOnClickListener { setZoom(store.textZoom + delta); value.text = "${store.textZoom}%" }
        }
        addView(label("Zoom"), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(40) })
        addView(step("−", "Alejar", -10), LinearLayout.LayoutParams(dp(48), dp(48)))
        addView(value, LinearLayout.LayoutParams(dp(56), -2))
        addView(step("+", "Acercar", 10), LinearLayout.LayoutParams(dp(48), dp(48)))
    }

    private fun setZoom(percent: Int) {
        store.textZoom = percent
        tabs.forEach { it.web.settings.textZoom = store.textZoom }
    }

    private fun showTabs() {
        showPanel(screen("Pestañas (${tabs.size})") {
            addView(item(R.drawable.i_add, "Nueva pestaña") { closePanel(); newTab("", false) })
            tabs.forEach { t ->
                val line = row()
                if (t === tab) line.round(CARD, 12)
                val icon = if (t.incognito) R.drawable.i_incognito else R.drawable.planet
                line.addView(item(icon, t.title, t.url.ifEmpty { "Inicio" }) { closePanel(); select(tabs.indexOf(t)) },
                    LinearLayout.LayoutParams(0, -2, 1f))
                line.addView(iconButton(R.drawable.i_close, "Cerrar pestaña") { closeTab(t); showTabs() })
                addView(line)
            }
        })
    }

    private fun showPages(key: String, title: String) {
        val pages = store.pages(key)
        showPanel(screen(title) {
            if (pages.isEmpty()) addView(label("Nada por aquí todavía.", 15f, DIM).apply { setPadding(dp(18), dp(18), dp(18), 0) })
            else addView(item(R.drawable.i_close, "Borrar todo") {
                confirm("¿Borrar $title?") { store.save(key, emptyList()); showPages(key, title) }
            })
            pages.forEach { p ->
                val line = row()
                line.addView(item(R.drawable.i_bookmark, p.title, p.url) { closePanel(); load(p.url) },
                    LinearLayout.LayoutParams(0, -2, 1f))
                line.addView(iconButton(R.drawable.i_close, "Eliminar") {
                    store.save(key, pages - p); showPages(key, title)
                })
                addView(line)
            }
        })
    }

    private fun showSettings() {
        showPanel(screen("Configuración") {
            addView(label("Funciones", 13f, DIM).apply { setPadding(dp(18), dp(8), 0, dp(4)) })
            addView(item(R.drawable.i_shield, "Escudos y privacidad", if (store.blockAds) "Activados" else "Desactivados") { showShields() })
            addView(label("General", 13f, DIM).apply { setPadding(dp(18), dp(16), 0, dp(4)) })
            addView(item(R.drawable.i_search, "Motor de búsqueda", store.engine) {
                val names = UrlUtils.engines.keys.toTypedArray()
                AlertDialog.Builder(this@MainActivity).setTitle("Motor de búsqueda")
                    .setSingleChoiceItems(names, names.indexOf(store.engine)) { d, i ->
                        store.engine = names[i]; d.dismiss(); showSettings()
                    }.show()
            })
            addView(item(R.drawable.planet, "Navegador predeterminado") { makeDefault() })
            addView(item(R.drawable.i_close, "Borrar datos de navegación", "Historial, cookies y caché") {
                confirm("¿Borrar historial, cookies y caché? Se cerrarán tus sesiones.") { wipe() }
            })
            addView(label("Astra 0.13 · Filtros: EasyList, EasyPrivacy", 13f, DIM).apply { setPadding(dp(18), dp(24), 0, dp(18)) })
        })
    }

    private fun showShields() {
        showPanel(screen("Escudos y privacidad") {
            fun toggle(title: String, value: Boolean, change: (Boolean) -> Unit) = addView(Switch(this@MainActivity).apply {
                text = title
                textSize = 16f
                setTextColor(TXT)
                isChecked = value
                setPadding(dp(18), dp(14), dp(18), dp(14))
                setOnCheckedChangeListener { _, on -> change(on); if (tab.url.isNotEmpty()) tab.web.reload() }
            })
            toggle("Bloquear anuncios y rastreadores", store.blockAds) { on ->
                store.blockAds = on
                tabs.forEach { applyScripts(it) }
            }
            toggle("Reproducción en segundo plano", store.background) { on ->
                store.background = on
                tabs.forEach { applyScripts(it) }
            }
            addView(item(R.drawable.i_settings, "Batería sin restricciones", "Evita que el celular corte la música: Batería → Sin restricciones") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            })
            val rules = FilterLists.filters?.size ?: 0
            val date = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("es", "PE")).format(java.util.Date(FilterLists.updatedAt))
            addView(item(R.drawable.i_reload, "Actualizar listas de filtros",
                if (rules == 0) "Aún sin descargar (lista básica activa)" else "$rules reglas · $date") {
                toast("Actualizando listas…")
                FilterLists.refresh(applicationContext, force = true) { ok ->
                    runOnUiThread {
                        toast(if (ok) "Listas actualizadas" else "No se pudieron actualizar todas las listas")
                        if (!isDestroyed) showShields()
                    }
                }
            })
            toggle("Permitir JavaScript", store.javascript) { on ->
                store.javascript = on
                tabs.forEach { it.web.settings.javaScriptEnabled = on }
            }
            addView(label("Siempre activo: cookies de terceros bloqueadas, certificados inválidos rechazados y navegación segura.",
                13f, DIM).apply { setPadding(dp(18), dp(12), dp(18), 0) })
        })
    }

    @Suppress("DEPRECATION")
    private fun describeTask(title: String, icon: Bitmap?) =
        setTaskDescription(ActivityManager.TaskDescription(title, icon))

    private fun addToHome(standalone: Boolean) {
        if (tab.url.isEmpty()) return toast("Abre una página primero")
        if (tab.incognito) return toast("No disponible en incógnito")
        if (standalone && !packageManager.canRequestPackageInstalls()) {
            toast("Permite que Astra instale apps y vuelve a tocar Instalar app")
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        toast(if (standalone) "Creando la app…" else "Buscando el icono…")
        WebApps.add(this, tab.web, tab.url, tab.title, standalone)
    }

    private fun bookmark() {
        if (tab.url.isEmpty()) return toast("Abre una página primero")
        val list = store.pages("bookmarks")
        list.removeAll { it.url == tab.url }
        list.add(0, Page(tab.title, tab.url))
        store.save("bookmarks", list)
        toast("Guardado en favoritos")
    }

    private fun wipe() {
        store.save("history", emptyList())
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        tabs.forEach { it.web.clearCache(true); it.web.clearHistory(); it.web.clearFormData() }
        toast("Datos borrados")
    }

    private fun makeDefault() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleHeld(RoleManager.ROLE_BROWSER)) return toast("Astra ya es tu navegador predeterminado")
        startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER), REQUEST_ROLE)
    }

    // ---------- system ----------

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_FILE) {
            fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCallback = null
        }
    }

    private fun exitFullscreen() {
        fullscreen?.let { root.removeView(it) }
        fullscreen = null
        fullscreenDone?.onCustomViewHidden()
        fullscreenDone = null
        applySystemBars()
    }

    private fun back() {
        when {
            tab.web.canGoBack() -> tab.web.goBack()
            isApp -> moveTaskToBack(true)
            else -> goHome()
        }
    }

    @Deprecated("Kept for Android 10-12")
    override fun onBackPressed() {
        when {
            fullscreen != null -> exitFullscreen()
            panel != null -> closePanel()
            immersive -> showImmersive(false)
            address.hasFocus() -> hideKeyboard()
            tab.url.isNotEmpty() -> back()
            tabs.size > 1 -> closeTab(tab)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private fun confirm(message: String, action: () -> Unit) {
        AlertDialog.Builder(this).setMessage(message)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Borrar") { _, _ -> action() }.show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
