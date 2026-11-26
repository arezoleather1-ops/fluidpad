package com.example.fluidpad

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/** Touch surface: a flowing particle "fluid" that reacts to your finger, and also drives the PC pointer. */
class FluidView(context: Context) : View(context) {

    interface Listener {
        fun onMove(dx: Int, dy: Int)
        fun onClick(button: Int)   // 1 = left, 2 = right
        fun onScroll(steps: Int)   // > 0 = scroll up
        fun onZoom(steps: Int)     // > 0 = zoom in
        fun onGestureEnd()
    }

    var listener: Listener? = null
    var sensitivity = 1.6f
    var zoom = 1f
        private set

    private val n = 900
    private val px = FloatArray(n); private val py = FloatArray(n)
    private val vx = FloatArray(n); private val vy = FloatArray(n)
    private val hue = FloatArray(n)
    private var bmp: Bitmap? = null
    private var bc: Canvas? = null
    private val fade = Paint().apply { color = Color.argb(30, 0, 0, 0) }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hsv = FloatArray(3)
    private var t = 0f

    // touch state
    private var lastX = 0f; private var lastY = 0f
    private var downTime = 0L; private var moved = 0f
    private var multi = false; private var multiStart = 0L
    private var lastDist = 0f; private var lastMidY = 0f
    private var travel = 0f
    private var remX = 0f; private var remY = 0f
    private var scrollAcc = 0f; private var zoomAcc = 0f

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w <= 0 || h <= 0) return
        bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            bc = Canvas(it); it.eraseColor(Color.BLACK)
        }
        for (i in 0 until n) {
            px[i] = (Math.random() * w).toFloat(); py[i] = (Math.random() * h).toFloat()
            hue[i] = (Math.random() * 360).toFloat()
        }
    }

    private fun step() {
        val w = width.toFloat(); val h = height.toFloat()
        t += 0.01f
        for (i in 0 until n) {
            val ang = (sin(px[i] * 0.008f + t) + cos(py[i] * 0.008f - t * 0.7f)) * 3.14f
            vx[i] = (vx[i] + cos(ang) * 0.05f) * 0.96f
            vy[i] = (vy[i] + sin(ang) * 0.05f) * 0.96f
            px[i] += vx[i]; py[i] += vy[i]
            if (px[i] < 0) px[i] += w else if (px[i] >= w) px[i] -= w
            if (py[i] < 0) py[i] += h else if (py[i] >= h) py[i] -= h
            hue[i] = (hue[i] + 0.3f) % 360f
        }
    }

    override fun onDraw(canvas: Canvas) {
        val c = bc ?: return
        val b = bmp ?: return
        step()
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fade)
        hsv[1] = 0.7f; hsv[2] = 1f
        for (i in 0 until n) {
            hsv[0] = hue[i]
            dot.color = Color.HSVToColor(200, hsv)
            c.drawCircle(px[i], py[i], 2.5f, dot)
        }
        canvas.save()
        canvas.scale(zoom, zoom, width / 2f, height / 2f)
        canvas.drawBitmap(b, 0f, 0f, null)
        canvas.restore()
        postInvalidateOnAnimation()
    }

    private fun splash(x: Float, y: Float, dx: Float, dy: Float) {
        val bx = (x - width / 2f) / zoom + width / 2f
        val by = (y - height / 2f) / zoom + height / 2f
        val r = 140f; val r2 = r * r
        for (i in 0 until n) {
            val ddx = px[i] - bx; val ddy = py[i] - by
            val d2 = ddx * ddx + ddy * ddy
            if (d2 < r2) {
                val f = 1f - d2 / r2
                vx[i] += dx * 0.25f * f; vy[i] += dy * 0.25f * f
            }
        }
    }

    private fun dist(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = e.x; lastY = e.y; downTime = e.eventTime; moved = 0f; multi = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2) {
                multi = true; multiStart = e.eventTime; travel = 0f
                lastDist = dist(e); lastMidY = (e.getY(0) + e.getY(1)) / 2f
                scrollAcc = 0f; zoomAcc = 0f
            }
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount == 1 && !multi) {
                    val dx = e.x - lastX; val dy = e.y - lastY
                    lastX = e.x; lastY = e.y; moved += abs(dx) + abs(dy)
                    val k = sensitivity * (1f + min(hypot(dx, dy), 40f) / 40f)
                    remX += dx * k; remY += dy * k
                    val ix = remX.toInt(); val iy = remY.toInt()
                    remX -= ix; remY -= iy
                    if (ix != 0 || iy != 0) listener?.onMove(ix, iy)
                    splash(e.x, e.y, dx, dy)
                } else if (e.pointerCount == 2) {
                    val d = dist(e); val mid = (e.getY(0) + e.getY(1)) / 2f
                    val dd = d - lastDist; val dm = mid - lastMidY
                    lastDist = d; lastMidY = mid
                    travel += abs(dd) + abs(dm)
                    if (abs(dd) > abs(dm) * 1.2f) {
                        zoom = (zoom * (1f + dd / max(d, 1f))).coerceIn(1f, 4f)
                        zoomAcc += dd
                        val s = (zoomAcc / 40f).toInt()
                        if (s != 0) { zoomAcc -= s * 40f; listener?.onZoom(s) }
                    } else {
                        scrollAcc += dm
                        val s = (scrollAcc / 14f).toInt()
                        if (s != 0) { scrollAcc -= s * 14f; listener?.onScroll(s) }
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (e.pointerCount == 2) {
                if (travel < 20f && e.eventTime - multiStart < 250) listener?.onClick(2)
                listener?.onGestureEnd()
            }
            MotionEvent.ACTION_UP -> {
                if (!multi && moved < 15f && e.eventTime - downTime < 220) listener?.onClick(1)
                multi = false
            }
            MotionEvent.ACTION_CANCEL -> { listener?.onGestureEnd(); multi = false }
        }
        return true
    }
}
