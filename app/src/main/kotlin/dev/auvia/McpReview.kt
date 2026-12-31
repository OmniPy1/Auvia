package dev.auvia

import org.json.JSONObject

/** Session-bound, time-limited review for exactly one remote request; not an authorization to run a workflow. */
internal data class McpReviewedRequest(
    val address: String, val version: String, val session: String, val method: String,
    val id: Int, val body: String, val tool: McpTool?, val createdMs: Long
) {
    fun matches(address: String, version: String, session: String, method: String,
                id: Int, body: String, tool: McpTool?, nowMs: Long): Boolean =
        this.address == address && this.version == version && this.session == session &&
            this.method == method && this.id == id && this.body == body && this.tool == tool &&
            nowMs >= createdMs && nowMs - createdMs <= 120_000L

    fun matchesArgs(current: String): Boolean {
        if (tool == null) return true
        return runCatching {
            val posted = JSONObject(body).getJSONObject("params").getJSONObject("arguments")
            posted.toString() == JSONObject(current).toString()
        }.getOrDefault(false)
    }
}
