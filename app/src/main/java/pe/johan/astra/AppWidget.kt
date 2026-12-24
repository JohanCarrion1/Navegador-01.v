package pe.johan.astra

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.widget.RemoteViews
import java.io.File

/**
 * An installed site shown as a one-cell widget. Android stamps the creator's badge on pinned
 * shortcuts, but not on widgets, so this is how the site's icon appears on its own.
 */
class AppWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PINNED) return super.onReceive(context, intent)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val pending = File(context.filesDir, intent.getStringExtra("icon") ?: return)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID || !pending.exists()) return
        pending.renameTo(icon(context, id))
        prefs(context).edit()
            .putString("url$id", intent.getStringExtra("url"))
            .putString("name$id", intent.getStringExtra("name"))
            .apply()
        draw(context, AppWidgetManager.getInstance(context), id)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        ids.forEach { draw(context, manager, it) }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach {
            icon(context, it).delete()
            prefs(context).edit().remove("url$it").remove("name$it").apply()
        }
    }

    private fun draw(context: Context, manager: AppWidgetManager, id: Int) {
        val url = prefs(context).getString("url$id", null) ?: return
        val views = RemoteViews(context.packageName, R.layout.widget_app)
        views.setTextViewText(R.id.widget_name, prefs(context).getString("name$id", ""))
        BitmapFactory.decodeFile(icon(context, id).path)?.let { views.setImageViewBitmap(R.id.widget_icon, it) }
        val open = Intent(context, WebAppActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(url))
        views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, id, open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        manager.updateAppWidget(id, views)
    }

    companion object {
        private const val PINNED = "pe.johan.astra.WIDGET_PINNED"
        private fun prefs(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
        private fun icon(context: Context, id: Int) = File(context.filesDir, "widget$id.png")

        /** Asks the launcher to place the icon. False when it cannot place widgets on request. */
        fun pin(context: Context, name: String, url: String, image: Bitmap): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val file = "pending.png"
            File(context.filesDir, file).outputStream().use { rounded(image).compress(Bitmap.CompressFormat.PNG, 100, it) }
            val done = Intent(context, AppWidget::class.java).setAction(PINNED)
                .putExtra("name", name).putExtra("url", url).putExtra("icon", file)
            // Mutable so the launcher can add the new widget's id to this explicit intent.
            val callback = PendingIntent.getBroadcast(context, url.hashCode(), done,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            return manager.requestPinAppWidget(ComponentName(context, AppWidget::class.java), null, callback)
        }

        private fun rounded(source: Bitmap): Bitmap {
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val radius = source.width * 0.3f
            Canvas(out).drawRoundRect(0f, 0f, source.width.toFloat(), source.height.toFloat(), radius, radius, paint)
            return out
        }
    }
}
