package pe.johan.astra

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.random.Random

/** Background of the new tab page: stars and a Mars horizon. */
class MarsView(context: Context) : View(context) {
    var incognito = false
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.shader = LinearGradient(0f, 0f, 0f, h,
            Color.BLACK, Color.parseColor(if (incognito) "#1B1B2E" else "#2A0F2E"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.color = Color.argb(170, 255, 255, 255)
        val r = Random(7)
        repeat(90) { c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, 1f + r.nextFloat() * 2f, paint) }
        if (incognito) return
        val cx = w * 0.5f
        val cy = h * 0.72f
        val rad = w * 0.34f
        paint.shader = RadialGradient(cx - rad * 0.4f, cy - rad * 0.4f, rad * 1.7f,
            intArrayOf(Color.parseColor("#FF9A5C"), Color.parseColor("#C1440E"), Color.parseColor("#3A1004")),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, rad, paint)
        paint.shader = null
        paint.color = Color.argb(70, 60, 15, 0)
        listOf(floatArrayOf(-0.35f, -0.25f, 0.17f), floatArrayOf(0.30f, 0.15f, 0.23f),
            floatArrayOf(-0.15f, 0.50f, 0.12f), floatArrayOf(0.25f, -0.50f, 0.09f)).forEach {
            c.drawCircle(cx + it[0] * rad, cy + it[1] * rad, it[2] * rad, paint)
        }
    }
}
