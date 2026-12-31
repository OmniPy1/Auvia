package dev.auvia

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking

class ShortcutWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            super.onReceive(context, intent)
            return
        }
        val pending = goAsync()
        thread {
            try {
                refreshAll(context.applicationContext)
            } catch (e: Exception) {
                android.util.Log.w("Auvia", "Widget update refresh failed: " + e.javaClass.simpleName)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        thread {
            try {
                refreshWidgets(context, manager, ids)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        val pending = goAsync()
        thread {
            try {
                val chats = loadChats(context)
                synchronized(widgetMonitor) {
                    manager.updateAppWidget(id, views(context, options, chats, id))
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val PLACE = "auvia.place"
        const val ACTION = "auvia.widget.action"
        const val CHAT = "auvia.widget.chat"
        private val widgetMonitor = Any()
        private var shown: List<Pair<String, String>>? = null

        fun refreshPrivacy(context: Context) {
            thread {
                synchronized(widgetMonitor) { shown = null }
                refreshAll(context.applicationContext)
            }
        }

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ShortcutWidget::class.java))
            if (ids.isEmpty()) return
            refreshWidgets(context, manager, ids)
        }

        private fun refreshWidgets(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val chats = loadChats(context)
            synchronized(widgetMonitor) {
                ids.forEach { id ->
                    manager.updateAppWidget(id, views(context, manager.getAppWidgetOptions(id), chats, id))
                }
            }
        }

        fun publish(context: Context, chats: List<Conversation>) = synchronized(widgetMonitor) {
            val rows = if (PrivacySettings.locked(context)) emptyList() else widgetChatRows(chats)
            if (rows == shown) return@synchronized
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ShortcutWidget::class.java))
            ids.forEach { id ->
                manager.updateAppWidget(id, views(context, manager.getAppWidgetOptions(id), chats, id))
            }
            shown = rows
        }

        private fun loadChats(context: Context): List<Conversation> =
            if (PrivacySettings.locked(context)) emptyList()
            else runCatching { runBlocking { WorkspaceStore(context).load().chats } }.getOrDefault(emptyList())

        private fun views(context: Context, options: Bundle, chats: List<Conversation>, id: Int): RemoteViews {
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 80)
            val tier = widgetTier(width, height)
            val layout = when (tier) {
                WidgetTier.SLIM -> R.layout.auvia_widget_slim
                WidgetTier.COMPACT -> R.layout.auvia_widget
                WidgetTier.MEDIUM -> R.layout.auvia_widget_medium
                WidgetTier.LARGE -> R.layout.auvia_widget_large
            }
            val views = RemoteViews(context.packageName, layout)
            views.setImageViewResource(if (tier == WidgetTier.LARGE) R.id.widget_brand else R.id.widget_ask, R.drawable.brand_foreground)
            fun click(view: Int, code: Int, action: String, place: Place, chat: String = "") {
                views.setOnClickPendingIntent(view, open(context, id * 20 + code, action, place, chat))
            }
            click(R.id.widget_ask, 1, "ask", Place.CHAT)
            click(R.id.widget_voice, 2, "voice", Place.VOICE)
            if (tier == WidgetTier.COMPACT || tier == WidgetTier.LARGE) click(R.id.widget_camera, 3, "camera", Place.CHAT)
            if (tier == WidgetTier.MEDIUM || tier == WidgetTier.LARGE) {
                click(R.id.widget_photos, 4, "photos", Place.CHAT)
                click(R.id.widget_files, 5, "files", Place.CHAT)
                views.setOnClickPendingIntent(R.id.widget_refresh, refresh(context, id))
            }
            if (tier == WidgetTier.LARGE) {
                click(R.id.widget_projects, 6, "projects", Place.PROJECTS)
                click(R.id.widget_chats, 7, "chats", Place.CHAT)
                val clock = java.time.LocalDateTime.now().format(
                    java.time.format.DateTimeFormatter.ofPattern("EEE h:mm a", java.util.Locale.US))
                views.setTextViewText(R.id.widget_clock, clock)
                views.setTextViewText(R.id.widget_forecast,
                    if (PrivacySettings.locked(context)) "Open Auvia to view your forecast and reminders"
                    else listOf(ForecastBoard.read(context).line, nextReminderLine(context)).filter { it.isNotBlank() }
                        .joinToString("\n").ifBlank { "Forecast appears after a weather lookup" })
            }
            if (tier == WidgetTier.MEDIUM) {
                val rows = if (PrivacySettings.locked(context)) emptyList() else widgetChatRows(chats)
                bindChat(views, R.id.widget_chat_1, R.id.widget_chat_1_label, rows.getOrNull(0), context, id, 11)
                bindChat(views, R.id.widget_chat_2, R.id.widget_chat_2_label, rows.getOrNull(1), context, id, 12)
            }
            return views
        }

        private fun bindChat(views: RemoteViews, row: Int, label: Int, chat: Pair<String, String>?,
                              context: Context, widget: Int, code: Int) {
            if (chat == null) {
                views.setTextViewText(label, "")
                views.setOnClickPendingIntent(row, open(context, widget * 20 + code, "chats", Place.CHAT, ""))
                views.setViewVisibility(row, View.GONE)
                return
            }
            views.setViewVisibility(row, View.VISIBLE)
            views.setTextViewText(label, chat.second)
            views.setOnClickPendingIntent(row, open(context, widget * 20 + code, "chat", Place.CHAT, chat.first))
        }

        private fun open(context: Context, code: Int, action: String, place: Place, chat: String): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(PLACE, place.name)
                .putExtra(ACTION, action)
                .putExtra(CHAT, chat)
            return PendingIntent.getActivity(context, code, ShortcutLaunch.sign(context, intent), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private fun refresh(context: Context, id: Int): PendingIntent {
            val intent = Intent(context, ShortcutWidget::class.java)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(id))
            return PendingIntent.getBroadcast(context, id * 20 + 9, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
