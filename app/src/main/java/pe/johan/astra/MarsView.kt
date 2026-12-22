package pe.johan.astra

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.random.Random

/** Background of the new tab page: stars and the ringed planet. */
class MarsView(context: Context) : View(context) {
    var incognito = false
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    private val globe = BitmapFactory.decodeResource(resources, R.drawable.planet_home)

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
        val cy = h * 0.68f
        c.drawBitmap(globe, null, RectF(0f, cy - w / 2, w, cy + w / 2), bitmapPaint)
    }
}
