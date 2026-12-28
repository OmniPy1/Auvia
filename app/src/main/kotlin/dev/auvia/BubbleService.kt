package dev.auvia

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class BubbleService : Service() {
    private var window: WindowManager? = null
    private var bubble: View? = null
    private var panel: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        val channel = "auvia.bubble"
        manager.createNotificationChannel(NotificationChannel(channel, "Auvia bubble", NotificationManager.IMPORTANCE_LOW))
        val notice = Notification.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Auvia bubble")
            .setContentText("Tap the bubble to write without leaving the other app.")
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(717, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(717, notice)
        if (bubble == null) showBubble()
        return START_STICKY
    }

    override fun onDestroy() {
        panel?.let { runCatching { window?.removeView(it) } }
        bubble?.let { runCatching { window?.removeView(it) } }
        panel = null
        bubble = null
        super.onDestroy()
    }

    private fun showBubble() {
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager
        window = manager
        val view = TextView(this).apply {
            text = "A"
            textSize = 18f
            setPadding(28, 22, 28, 22)
            setBackgroundColor(0xFF2A211C.toInt())
            setTextColor(0xFFF3E6DC.toInt())
        }
        val params = overlay(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, focus = false)
        params.gravity = Gravity.TOP or Gravity.END
        params.x = 24
        params.y = 240
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 12) moved = true
                    params.x = startX - dx
                    params.y = startY + dy
                    runCatching { manager.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel()
                    true
                }
                else -> false
            }
        }
        try {
            manager.addView(view, params)
            bubble = view
        } catch (_: RuntimeException) {
            stopSelf()
        }
    }

    private fun togglePanel() {
        val manager = window ?: return
        val current = panel
        if (current != null) {
            runCatching { manager.removeView(current) }
            panel = null
            return
        }
        val input = EditText(this).apply { hint = "Ask Auvia" }
        val last = runCatching {
            java.io.File(filesDir, "auvia-last.txt").takeIf { it.isFile }?.readText()?.trim().orEmpty()
        }.getOrDefault("")
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(0xFF1C1614.toInt())
            if (last.isNotBlank()) addView(TextView(context).apply {
                text = last.take(500)
                setTextColor(0xFFF3E6DC.toInt())
                setPadding(0, 0, 0, 16)
            })
            addView(input)
            addView(Button(context).apply {
                text = "Ask"
                setOnClickListener { open(input.text.toString(), "bubble-ask") }
            })
            addView(Button(context).apply {
                text = "Open in Auvia"
                setOnClickListener { open(input.text.toString(), "bubble") }
            })
            addView(Button(context).apply {
                text = "Voice"
                setOnClickListener { open("", "voice") }
            })
        }
        val params = overlay(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, focus = true)
        params.gravity = Gravity.CENTER
        try {
            manager.addView(row, params)
            panel = row
        } catch (_: RuntimeException) {
            stopSelf()
        }
    }

    private fun open(draft: String, action: String) {
        val intent = Intent(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ShortcutWidget.ACTION, action)
            .putExtra(ShortcutWidget.PLACE, Place.CHAT.name)
            .putExtra(DRAFT, draft.take(4000))
        startActivity(intent)
        panel?.let { runCatching { window?.removeView(it) } }
        panel = null
    }

    private fun overlay(width: Int, height: Int, focus: Boolean): WindowManager.LayoutParams {
        val flags = if (focus) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        return WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT)
    }

    companion object {
        const val DRAFT = "auvia.bubble.draft"
        private const val STOP = "stop"
    }
}
