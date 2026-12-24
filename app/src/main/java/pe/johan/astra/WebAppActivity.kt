package pe.johan.astra

/** A site installed to the home screen: its own window in recents, without the browser's bars. */
class WebAppActivity : MainActivity() {
    override val appUrl: String? get() = intent.dataString
}
