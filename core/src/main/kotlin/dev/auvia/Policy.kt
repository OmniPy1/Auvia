package dev.auvia

import java.net.URI

const val ROUTER_HOST = "https://openrouter.ai"

enum class Route(val label: String, val chatPath: String, val catalogPath: String) {
    DEVICE("Gemini Nano", "", ""),
    OLLAMA("Ollama", "/api/chat", "/api/tags"),
    LLAMA("llama.cpp", "/v1/chat/completions", "/v1/models"),
    WEBUI("Open WebUI", "/api/chat/completions", "/api/models"),
    ROUTER("OpenRouter", "/api/v1/chat/completions", "/api/v1/models"),
    DIRECT("Direct", "/v1/chat/completions", "/v1/models")
}

data class Request(val route: Route, val origin: String, val model: String, val prompt: String, val attachmentId: String? = null) {
    fun authorized(localOnly: Boolean, approved: Request?): Boolean {
        if (prompt.isBlank() || prompt.length > 12000) return false
        if (attachmentId != null && route != Route.WEBUI) return false
        if (route == Route.DEVICE) return true
        if (route == Route.ROUTER && origin != ROUTER_HOST) return false
        if (route == Route.DIRECT && origin !in setOf(
            "https://api.openai.com", "https://api.anthropic.com", "https://generativelanguage.googleapis.com",
            "https://api.x.ai", "https://api.groq.com", "https://api.mistral.ai",
            "https://api.deepseek.com", "https://api.together.xyz")) return false
        return !localOnly && approved == this && validOrigin(origin) &&
            model.matches(Regex("[a-zA-Z0-9._:/~-]{1,128}"))
    }
}

fun validOrigin(value: String) = runCatching {
    val uri = URI(value)
    uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
        uri.rawQuery == null && uri.rawFragment == null && uri.rawPath == "" &&
        (uri.port == -1 || uri.port in 1..65535)
}.getOrDefault(false)

fun safePrompt(text: String) = text.trim().take(12001)
