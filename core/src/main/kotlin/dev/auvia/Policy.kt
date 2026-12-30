package dev.auvia

import java.net.URI

enum class Route(
    val label: String,
    val chatPath: String = "/v1/chat/completions",
    val catalogPath: String = "/v1/models",
    val fixedOrigin: String = ""
) {
    DEVICE("Gemini Nano", "", ""),
    OLLAMA("Ollama", "/api/chat", "/api/tags"),
    LLAMA("llama.cpp"),
    WEBUI("Open WebUI", "/api/chat/completions", "/api/models"),
    OPENAI("OpenAI", fixedOrigin = "https://api.openai.com"),
    ANTHROPIC("Anthropic", "/v1/messages", fixedOrigin = "https://api.anthropic.com"),
    GEMINI("Google Gemini", "/v1beta/openai/chat/completions", "/v1beta/openai/models",
        "https://generativelanguage.googleapis.com"),
    XAI("xAI Grok", fixedOrigin = "https://api.x.ai"),
    GROQ("Groq", "/openai/v1/chat/completions", "/openai/v1/models", "https://api.groq.com"),
    MISTRAL("Mistral", fixedOrigin = "https://api.mistral.ai"),
    DEEPSEEK("DeepSeek", "/chat/completions", "/models", "https://api.deepseek.com"),
    TOGETHER("Together", fixedOrigin = "https://api.together.ai"),
    CUSTOM("Custom OpenAI-compatible"),
    COHERE("Cohere", "/v2/chat", "/v1/models", "https://api.cohere.com"),
    PERPLEXITY("Perplexity", "/v1/responses", "/v1/models", "https://api.perplexity.ai"),
    FIREWORKS("Fireworks AI", "/inference/v1/chat/completions", "/v1/accounts/fireworks/models", "https://api.fireworks.ai"),
    CEREBRAS("Cerebras", fixedOrigin = "https://api.cerebras.ai");

    val direct get() = fixedOrigin.isNotEmpty() || this == CUSTOM

    // This describes the implemented photo request protocol, not every model's capability.
    val photoRequestSupported get() = direct && this !in setOf(ANTHROPIC, COHERE, PERPLEXITY, CEREBRAS)

    fun accepts(origin: String): Boolean {
        if (this == DEVICE || !validOrigin(origin)) return false
        if (fixedOrigin.isNotEmpty()) return origin == fixedOrigin
        // Deny the retired destination even via manual HTTPS settings.
        val host = URI(origin).host.trimEnd('.').lowercase()
        return host != "openrouter.ai" && !host.endsWith(".openrouter.ai")
    }
}

data class Request(val route: Route, val origin: String, val model: String, val prompt: String, val attachmentId: String? = null) {
    fun authorized(localOnly: Boolean, approved: Request?): Boolean {
        if (prompt.isBlank() || prompt.length > chatBudget(route, model).characters) return false
        if (attachmentId != null && route != Route.WEBUI) return false
        if (route == Route.DEVICE) return true
        if (route == Route.PERPLEXITY && !model.startsWith("perplexity/")) return false
        return !localOnly && approved == this && route.accepts(origin) &&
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
