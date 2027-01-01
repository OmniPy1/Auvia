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

    fun show(primary: Int, accent: Int, still: Boolean) {
        check(Settings.canDrawOverlays(context))
        val tide = LiveTide()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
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
                tide.draw(canvas, width, height, primary, accent, still, orb = true)
                if (!still && android.animation.ValueAnimator.areAnimatorsEnabled()) postInvalidateOnAnimation()
                canvas.drawCircle(width * .5f, height * .5f, width * .38f, paint)
                updatePoint()
            }
            private val pos = IntArray(2)
            private fun updatePoint() {
                if (point != null && !moved) return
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
                        val bounds = wm.currentWindowMetrics.bounds
                        params.x = (event.rawX - dx).toInt().coerceIn(0, maxOf(0, bounds.width() - size))
                        params.y = (event.rawY - dy).toInt().coerceIn(0, maxOf(0, bounds.height() - size))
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
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private var first = 0
    private var second = 0
    private var main: Shader? = null
    private var tint: Shader? = null
    private var strength = 0f
    private var last = 0L

    private fun glow(color: Int) = RadialGradient(0f, 0f, 1f,
        color, color and 0x00ffffff, Shader.TileMode.CLAMP)

    fun draw(canvas: Canvas, w: Int, h: Int, primary: Int, accent: Int, still: Boolean,
             orb: Boolean = false, level: Float? = null, clock: Float? = null) {
        if (w <= 0 || h <= 0) return
        if (first != primary || second != accent || main == null) {
            first = primary
            second = accent
            main = glow(primary)
            tint = glow(accent)
        }
        val now = android.os.SystemClock.uptimeMillis()
        val animate = !still && android.animation.ValueAnimator.areAnimatorsEnabled()
        val target = if (animate) level ?: LiveMeter.read(now) else 0f
        val dt = (now - last).coerceIn(1L, 80L)
        last = now
        val tau = if (target > strength) 54f else 210f
        strength += (target - strength) * (1f - kotlin.math.exp(-dt.toFloat() / tau))
        val t = if (animate) now / 900.0 else 0.0
        val breath = (.5 + .5 * kotlin.math.sin(if (clock == null) t * 1.34 else clock * 2.0 * Math.PI)).toFloat()
        for (i in 0..4) {
            val phase = t * (1 + i * .12) + i * 1.5
            val dx = kotlin.math.cos(phase).toFloat()
            val dy = kotlin.math.sin(phase * 1.7).toFloat()
            val x = if (orb) .5f + dx * .13f else .1f + .20f*i + dx*.11f
            val y = if (orb) .5f + dy * .11f else 1f - (.04f + .16f * strength) * (1f + dy)
            val rx = if (orb) .32f + .08f * breath else .44f
            val ry = if (orb) rx else .32f + .18f * breath + .24f * strength + dy*.09f
            canvas.save()
            canvas.translate(w*x, h*y)
            canvas.scale(w*rx, h*ry)
            ink.shader = if (i % 2 == 0) main else tint
            ink.alpha = (125 + 50*breath + 78*strength).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, 0f, 1f, ink)
            canvas.restore()
        }
    }
}
