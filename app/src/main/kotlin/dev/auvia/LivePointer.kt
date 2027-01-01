package dev.auvia

import android.content.Context
import android.graphics.*
import android.provider.Settings
import android.view.*

@android.annotation.TargetApi(34)
internal class LivePointer(private val context: Context) {
    private val wm = requireNotNull(context.getSystemService(WindowManager::class.java))
    private val size = (context.resources.displayMetrics.density * 48).toInt()
    private var marker: View? = null
    @Volatile var point: Pair<Float, Float>? = null
        private set

    fun show(primary: Int, accent: Int) {
        check(Settings.canDrawOverlays(context))
        val tide = LiveTide()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 171, 123)
            style = Paint.Style.STROKE
            strokeWidth = size * .075f
        }
        val params = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 80
            y = 240
        }
        val view = object : View(context) {
            private var moved = false
            private var downX = 0f
            private var downY = 0f
            private var dx = 0f
            private var dy = 0f
            override fun onDraw(canvas: Canvas) {
                tide.draw(canvas, width, height, primary, accent)
                postInvalidateDelayed(33)
                canvas.drawCircle(width * .5f, height * .5f, width * .38f, paint)
                val pos = IntArray(2)
                getLocationOnScreen(pos)
                val bounds = wm.currentWindowMetrics.bounds
                point = (pos[0] + width * .5f) / bounds.width() to (pos[1] + height * .5f) / bounds.height()
            }
            override fun performClick(): Boolean { super.performClick()
                runCatching {
                    context.startActivity(android.content.Intent(context, MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
                }
                return true }
            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { moved = false; downX = event.rawX; downY = event.rawY; dx = event.rawX - params.x; dy = event.rawY - params.y }
                    MotionEvent.ACTION_MOVE -> {
                        if (!moved && kotlin.math.hypot(event.rawX - downX, event.rawY - downY) <
                            ViewConfiguration.get(context).scaledTouchSlop) return true
                        moved = true
                        params.x = (event.rawX - dx).toInt()
                        params.y = (event.rawY - dy).toInt()
                        wm.updateViewLayout(this, params)
                        invalidate()
                    }
                    MotionEvent.ACTION_UP -> if (!moved) performClick()
                }
                return true
            }
        }
        view.contentDescription = "Tap to return to Auvia Live or drag to point"
        wm.addView(view, params)
        marker = view
    }
    fun remove() {
        marker?.let { runCatching { wm.removeViewImmediate(it) } }
        marker = null
        point = null
    }
}


internal class LiveTide {
    private val path = Path()
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private var strength = 0f

    fun draw(canvas: Canvas, w: Int, h: Int, primary: Int, accent: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        val animate = android.animation.ValueAnimator.areAnimatorsEnabled()
        val target = LiveMeter.read(now)
        strength += (target - strength) * (if (target > strength) .48f else .17f)
        val t = if (animate) now / 820.0 else 0.0
        val radius = minOf(w, h) * .36f
        canvas.save()
        canvas.translate(w / 2f, h / 2f)
        for (layer in 0..4) {
            path.rewind()
            val phase = t + layer * 1.16
            for (i in 0..96) {
                val a = i * Math.PI / 48
                val ripple = kotlin.math.sin(3*a + phase) + .5*kotlin.math.cos(5*a - phase*1.7)
                val r = radius * (.78 - layer*.092 + strength*.09 + ripple*(.04 + strength*.04))
                if (i == 0) path.moveTo(r.toFloat(), 0f) else path.lineTo((r*kotlin.math.cos(a)).toFloat(), (r*kotlin.math.sin(a)).toFloat())
            }
            path.close()
            ink.color = if (layer % 2 == 0) primary else accent
            ink.alpha = 45 + 38*layer
            canvas.drawPath(path, ink)
        }
        canvas.restore()
        if (w > h && h > 0) {
            for (layer in 0..2) {
                path.rewind()
                path.moveTo(0f, h.toFloat())
                for (i in 0..80) {
                    val x = i / 80f
                    val wave = kotlin.math.sin(x*6.28 + t + layer*1.5)
                    val y = .92 + .025*layer - (.04 + .09*strength)*wave
                    path.lineTo(w*x, (h*y).toFloat())
                }
                path.lineTo(w.toFloat(), h.toFloat())
                path.close()
                ink.color = if (layer == 1) accent else primary
                ink.alpha = 58
                canvas.drawPath(path, ink)
            }
        }
    }
}
