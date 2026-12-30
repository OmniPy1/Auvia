package dev.auvia

import org.json.JSONArray
import org.json.JSONObject

internal const val MCP_PROFILE_LIMIT = 6
internal data class McpProfile(val url: String, val token: String) {
    init { require(mcpAddress(url) && (token.isEmpty() || validProviderKey(token))) }
}

/** Registry is stored only in the existing encrypted MCP record; legacy single-server data migrates on save. */
internal object McpRegistry {
    fun parse(raw: String): List<McpProfile> {
        if (raw.isBlank()) return emptyList()
        require(raw.length <= 32_768)
        val root = JSONObject(raw)
        if (!root.has("servers")) return listOf(McpProfile(root.getString("url"), root.getString("token")))
        val rows = root.getJSONArray("servers")
        require(rows.length() <= MCP_PROFILE_LIMIT)
        return (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            McpProfile(row.getString("url"), row.getString("token"))
        }.also { require(it.map(McpProfile::url).distinct().size == it.size) }
    }

    fun encode(profiles: List<McpProfile>): String {
        require(profiles.size <= MCP_PROFILE_LIMIT && profiles.map(McpProfile::url).distinct().size == profiles.size)
        val rows = JSONArray()
        profiles.forEach { rows.put(JSONObject().put("url", it.url).put("token", it.token)) }
        return JSONObject().put("servers", rows).toString().also { require(it.length <= 32_768) }
    }

    fun save(before: List<McpProfile>, profile: McpProfile): List<McpProfile> =
        (before.filterNot { it.url == profile.url } + profile).also { require(it.size <= MCP_PROFILE_LIMIT) }
}
