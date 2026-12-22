package pe.johan.astra

import android.content.Context
import android.view.View
import android.webkit.WebView

class AstraWebView(context: Context) : WebView(context) {
    var keepPlaying = true

    // Chromium pauses media when its window is hidden; keep telling it the window is visible.
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(if (keepPlaying) View.VISIBLE else visibility)
    }
}
