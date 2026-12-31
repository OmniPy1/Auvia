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

    fun show() {
        check(Settings.canDrawOverlays(context))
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
            private var dx = 0f
            private var dy = 0f
            override fun onDraw(canvas: Canvas) {
                canvas.drawCircle(width * .5f, height * .5f, width * .38f, paint)
                val pos = IntArray(2)
                getLocationOnScreen(pos)
                val bounds = wm.currentWindowMetrics.bounds
                point = (pos[0] + width * .5f) / bounds.width() to (pos[1] + height * .5f) / bounds.height()
            }
            override fun performClick(): Boolean { super.performClick(); return true }
            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { dx = event.rawX - params.x; dy = event.rawY - params.y }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = (event.rawX - dx).toInt()
                        params.y = (event.rawY - dy).toInt()
                        wm.updateViewLayout(this, params)
                        invalidate()
                    }
                    MotionEvent.ACTION_UP -> performClick()
                }
                return true
            }
        }
        view.contentDescription = "Drag to point for Auvia Live"
        wm.addView(view, params)
        marker = view
    }
    fun remove() {
        marker?.let { runCatching { wm.removeViewImmediate(it) } }
        marker = null
        point = null
    }
}
