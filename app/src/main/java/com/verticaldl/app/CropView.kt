package com.verticaldl.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/**
 * Mostra o frame e um retângulo de recorte que dá para arrastar (mover)
 * e redimensionar pelos cantos e laterais. crop é normalizado (0..1).
 */
class CropView(context: Context) : View(context) {

    var bitmap: Bitmap? = null
        set(v) { field = v; invalidate() }

    /** Recorte atual, de 0 a 1 em relação ao frame. */
    val crop = RectF(0f, 0f, 1f, 1f)

    private val img = RectF()
    private val density = resources.displayMetrics.density
    private val touchSlop = 28 * density
    private val minSize = 0.12f

    private val dim = Paint().apply { color = Color.argb(150, 0, 0, 0) }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2 * density
    }
    private val grid = Paint().apply { color = Color.argb(90, 255, 255, 255); strokeWidth = 1 * density }
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F08A24") }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun setCrop(r: RectF) { crop.set(r); invalidate() }

    override fun onDraw(c: Canvas) {
        val b = bitmap ?: return
        val s = min(width.toFloat() / b.width, height.toFloat() / b.height)
        val w = b.width * s
        val h = b.height * s
        img.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
        c.drawBitmap(b, null, img, bmpPaint)

        val r = screenRect()
        // escurece fora do recorte
        c.drawRect(img.left, img.top, img.right, r.top, dim)
        c.drawRect(img.left, r.bottom, img.right, img.bottom, dim)
        c.drawRect(img.left, r.top, r.left, r.bottom, dim)
        c.drawRect(r.right, r.top, img.right, r.bottom, dim)
        // regra dos terços
        for (i in 1..2) {
            val x = r.left + r.width() * i / 3f
            val y = r.top + r.height() * i / 3f
            c.drawLine(x, r.top, x, r.bottom, grid)
            c.drawLine(r.left, y, r.right, y, grid)
        }
        c.drawRect(r, border)
        val hr = 7 * density
        for (x in listOf(r.left, r.right)) for (y in listOf(r.top, r.bottom)) c.drawCircle(x, y, hr, handle)
    }

    private fun screenRect() = RectF(
        img.left + crop.left * img.width(),
        img.top + crop.top * img.height(),
        img.left + crop.right * img.width(),
        img.top + crop.bottom * img.height(),
    )

    // ---------- toque ----------
    private var dragL = false
    private var dragT = false
    private var dragR = false
    private var dragB = false
    private var moving = false
    private var lastX = 0f
    private var lastY = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (bitmap == null || img.width() <= 0f) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val r = screenRect()
                val inY = e.y in (r.top - touchSlop)..(r.bottom + touchSlop)
                val inX = e.x in (r.left - touchSlop)..(r.right + touchSlop)
                dragL = inY && abs(e.x - r.left) < touchSlop
                dragR = inY && abs(e.x - r.right) < touchSlop
                dragT = inX && abs(e.y - r.top) < touchSlop
                dragB = inX && abs(e.y - r.bottom) < touchSlop
                moving = !(dragL || dragR || dragT || dragB) && r.contains(e.x, e.y)
                lastX = e.x
                lastY = e.y
                return dragL || dragR || dragT || dragB || moving
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (e.x - lastX) / img.width()
                val dy = (e.y - lastY) / img.height()
                lastX = e.x
                lastY = e.y
                if (moving) {
                    val mx = dx.coerceIn(-crop.left, 1f - crop.right)
                    val my = dy.coerceIn(-crop.top, 1f - crop.bottom)
                    crop.offset(mx, my)
                } else {
                    if (dragL) crop.left = (crop.left + dx).coerceIn(0f, crop.right - minSize)
                    if (dragR) crop.right = (crop.right + dx).coerceIn(crop.left + minSize, 1f)
                    if (dragT) crop.top = (crop.top + dy).coerceIn(0f, crop.bottom - minSize)
                    if (dragB) crop.bottom = (crop.bottom + dy).coerceIn(crop.top + minSize, 1f)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragL = false; dragR = false; dragT = false; dragB = false; moving = false
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}
