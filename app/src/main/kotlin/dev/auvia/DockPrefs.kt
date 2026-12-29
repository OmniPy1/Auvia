package dev.auvia

import org.json.JSONArray
import org.json.JSONObject

enum class Place(val title: String, val summary: String, val mark: Mark) {
    CHAT("Chat", "Conversation, text files and highlights", Mark.CHAT),
    PROJECTS("Projects", "Group chats and search across your workspace", Mark.BOOKMARK),
    TOOLS("Studios", "Documents, code, research, writing and data", Mark.PEN),
    CENTER("Command center", "Usage, ongoing work and account status", Mark.GAUGE),
    NOTES("Notes", "Search, edit and reuse private notes", Mark.BOOKMARK),
    ACTIVITY("Activity", "Background checks, results and history", Mark.PULSE),
    STUDIO("Studio", "Every tool and setting", Mark.TUNE),
    MODELS("Models", "Offline GGUF, Gemini Nano, or a direct provider key", Mark.MODEL),
    PROVIDERS("Providers", "Direct keys, custom endpoints and remote MCP tools", Mark.MODEL),
    IDENTITY("Assistant", "Names, greetings and response styles", Mark.PERSON),
    VOICE("Voice", "Speech, pronunciation speed and dictation", Mark.MIC),
    AGENTS("Agents", "Roles, team runs and call limits", Mark.TEAM),
    LABS("Labs", "Create and test local text skills", Mark.LAB),
    WORKFLOWS("Workflows", "Chain saved skills, review results and undo draft edits", Mark.BOLT),
    BENCHMARK("Benchmark", "Compare on-device test runs", Mark.GAUGE),
    GITHUB("GitHub", "Connections and read-only repository lists", Mark.CODE),
    CONNECTORS("Connectors", "Directory of accounts and live tools", Mark.GEAR),
    BACKUPS("Backups", "Export or restore encrypted copies", Mark.LOCK),
    PRIVACY("Privacy", "Device authentication and screenshot protection", Mark.LOCK),
    DEVICE("Device", "Battery, thermal and memory readings", Mark.PHONE),
    MEMORY("Personal intelligence", "Memory summary and personal preferences", Mark.SPARK),
    LAYOUT("Layout", "Floating bar, icons, spacing and fields", Mark.GRID)
}

enum class Mark(val title: String) {
    CHAT("Conversation"), BOOKMARK("Bookmark"), PULSE("Timeline"), TUNE("Sliders"),
    MODEL("Intelligence"), PERSON("Profile"), MIC("Microphone"), TEAM("Team"),
    LAB("Science"), GAUGE("Speed"), CODE("Code"), LOCK("Lock"), PHONE("Phone"),
    GRID("Grid"), HEART("Heart"), STAR("Star"), HOME("Home"), SPARK("Sparkles"),
    PEN("Pencil"), GEAR("Gear"), MOON("Moon"), BOLT("Bolt")
}

data class Shortcut(val place: Place, val mark: Mark = place.mark)

data class DockPrefs(
    val tabs: List<Shortcut> = listOf(Place.CHAT, Place.NOTES, Place.ACTIVITY, Place.STUDIO).map { Shortcut(it) },
    val labels: Boolean = false,
    val iconSize: Int = 24,
    val margin: Int = 18,
    val gap: Int = 14,
    val fieldRadius: Int = -1,
    val capsule: Boolean = true,
    val haptics: Boolean = true,
    val fullChat: Boolean = false,
    val start: Place = Place.CHAT
) {
    init {
        require(tabs.size in 2..6 && tabs.map { it.place }.distinct().size == tabs.size)
        require(iconSize in 20..32 && margin in 8..28 && gap in 8..22 && fieldRadius in -1..28)
    }
    fun edit(index: Int, tab: Shortcut) = copy(tabs = tabs.mapIndexed { i, t -> if (i == index) tab else t })
    fun move(from: Int, to: Int) = copy(tabs = tabs.toMutableList().apply { add(to, removeAt(from)) })
    fun encode(): JSONObject = JSONObject().put("version", 1).put("labels", labels).put("capsule", capsule)
        .put("haptics", haptics).put("fullChat", fullChat).put("start", start.name)
        .put("size", iconSize).put("margin", margin).put("gap", gap).put("fields", fieldRadius)
        .put("tabs", JSONArray().apply { tabs.forEach { put(JSONArray(listOf(it.place.name, it.mark.name))) } })

    companion object {
        fun decode(data: JSONObject?): DockPrefs = runCatching {
            require(data != null && data.getInt("version") == 1)
            val rows = data.getJSONArray("tabs")
            require(rows.length() in 2..6)
            DockPrefs(List(rows.length()) { i ->
                val row = rows.getJSONArray(i)
                Shortcut(Place.valueOf(row.getString(0)), Mark.valueOf(row.getString(1)))
            }, data.getBoolean("labels"), data.getInt("size"), data.getInt("margin"),
                data.getInt("gap"), data.getInt("fields"), data.optBoolean("capsule", true),
                data.optBoolean("haptics", true), data.optBoolean("fullChat", false),
                Place.entries.firstOrNull { it.name == data.optString("start") } ?: Place.CHAT)
        }.getOrElse { DockPrefs() }
    }
}

internal enum class Section(val title: String, vararg val places: Place) {
    PERSONAL("Personal", Place.LAYOUT, Place.MEMORY, Place.IDENTITY, Place.VOICE),
    WORK("Workspace", Place.PROJECTS, Place.CENTER, Place.CHAT, Place.NOTES, Place.ACTIVITY),
    AI("AI tools", Place.MODELS, Place.PROVIDERS, Place.TOOLS, Place.AGENTS, Place.LABS, Place.WORKFLOWS, Place.BENCHMARK),
    SYSTEM("System", Place.GITHUB, Place.CONNECTORS, Place.BACKUPS, Place.PRIVACY, Place.DEVICE)
}

// Logical slot coordinates are centered on whole numbers, including in RTL layouts.
internal fun dockPosition(x: Float, width: Int, count: Int, rtl: Boolean): Float {
    val physical = x * count / width.coerceAtLeast(1) - .5f
    return (if (rtl) count - 1 - physical else physical).coerceIn(0f, count - 1f)
}

// Bias a quick release slightly toward the next slot without skipping a destination.
internal fun dockRelease(position: Float, slotsPerSecond: Float, count: Int): Int {
    val projected = position + (slotsPerSecond * .055f).coerceIn(-.32f, .32f)
    return kotlin.math.floor(projected + .5f).toInt().coerceIn(0, count - 1)
}
