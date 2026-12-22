package pe.johan.astra

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.*

val BAR = Color.parseColor("#1E1E20")
val CARD = Color.parseColor("#46454A")
val FIELD = Color.parseColor("#353B4A")
val TXT = Color.parseColor("#E3E3E6")
val DIM = Color.parseColor("#A0A0A8")
val MARS = Color.parseColor("#FF6B3D")

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun View.round(color: Int, radius: Int) {
    background = GradientDrawable().apply { setColor(color); cornerRadius = context.dp(radius).toFloat() }
}

fun View.ripple() {
    val v = TypedValue()
    context.theme.resolveAttribute(android.R.attr.selectableItemBackground, v, true)
    foreground = context.getDrawable(v.resourceId)
    isClickable = true
}

fun Context.label(text: String, size: Float = 16f, color: Int = TXT) = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(color)
}

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }

fun Context.iconButton(icon: Int, name: String, action: () -> Unit) = ImageButton(this).apply {
    setImageResource(icon)
    contentDescription = name
    setBackgroundColor(Color.TRANSPARENT)
    setPadding(dp(12), dp(12), dp(12), dp(12))
    ripple()
    setOnClickListener { action() }
}

/** A tappable line with an icon, used by the menu and the panels. */
fun Context.item(icon: Int, title: String, subtitle: String? = null, action: () -> Unit) = row().apply {
    setPadding(dp(18), dp(12), dp(18), dp(12))
    addView(ImageView(context).apply { setImageResource(icon) }, LinearLayout.LayoutParams(dp(22), dp(22)))
    addView(column().apply {
        addView(label(title).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        if (subtitle != null) addView(label(subtitle, 12f, DIM).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
    }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(18) })
    ripple()
    setOnClickListener { action() }
}
