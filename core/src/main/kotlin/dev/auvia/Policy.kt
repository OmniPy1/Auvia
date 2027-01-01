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
    CEREBRAS("Cerebras", fixedOrigin = "https://api.cerebras.ai"),
    OPENROUTER("OpenRouter", "/api/v1/chat/completions", "/api/v1/models", "https://openrouter.ai");

    val direct get() = fixedOrigin.isNotEmpty() || this == CUSTOM

    // This describes the implemented photo request protocol, not every model's capability.
    val photoRequestSupported get() = direct && this !in setOf(ANTHROPIC, COHERE, PERPLEXITY, CEREBRAS)

    fun accepts(origin: String): Boolean {
        if (this == DEVICE || !validOrigin(origin)) return false
        if (fixedOrigin.isNotEmpty()) return origin == fixedOrigin
        // Require explicit gateway selection. Never accept it as a custom host.
        val host = URI(origin).host.trimEnd('.').lowercase()
        return host != "openrouter.ai" && !host.endsWith(".openrouter.ai")
    }
}

enum class ReasoningLevel(val label: String, val effort: String?) {
    DEFAULT("Auto", null), INSTANT("Instant", "none"), MINIMAL("Minimal", "minimal"),
    QUICK("Quick", "low"), BALANCED("Balanced", "medium"), DEEP("Deep", "high"), EXTRA("Extra", "xhigh");

    val depthInstruction: String get() = when (this) {
        DEFAULT -> ""
        INSTANT, MINIMAL, QUICK -> "Answer directly and concisely. Prioritize the key result."
        BALANCED -> "Consider relevant details and tradeoffs, and give a clear, proportionate explanation."
        DEEP, EXTRA -> "Check assumptions, consider alternatives and edge cases, and give a thorough explanation with uncertainties. Provide a concise rationale, not private reasoning."
    }

    companion object {
        fun restore(value: String) = entries.firstOrNull { it.name == value } ?: DEFAULT
    }
}

private val defaultDepthLevels = listOf(ReasoningLevel.DEFAULT, ReasoningLevel.QUICK,
    ReasoningLevel.BALANCED, ReasoningLevel.DEEP)

// Only send levels supported by this provider/model on the implemented chat endpoint.
// Do not use Responses-only max or assume the ChatGPT product's model names imply API access.
fun nativeReasoningLevels(route: Route, model: String): List<ReasoningLevel>? = when (route) {
    Route.OPENAI -> when (model) {
        "gpt-6.3-astra" -> defaultDepthLevels + ReasoningLevel.EXTRA
        "gpt-6.2-astra", "gpt-6.2-sol", "gpt-6.1-sol", "gpt-6-astra",
        "o3", "o3-mini", "o4-mini" -> defaultDepthLevels
        "gpt-5.4", "gpt-5.5" -> listOf(ReasoningLevel.DEFAULT, ReasoningLevel.INSTANT,
            ReasoningLevel.QUICK, ReasoningLevel.BALANCED, ReasoningLevel.DEEP)
        "gpt-5", "gpt-5-mini", "gpt-5-nano" -> listOf(ReasoningLevel.DEFAULT, ReasoningLevel.MINIMAL,
            ReasoningLevel.QUICK, ReasoningLevel.BALANCED, ReasoningLevel.DEEP)
        else -> null
    }
    Route.GROQ -> if (model in setOf("openai/gpt-oss-20b", "openai/gpt-oss-120b")) defaultDepthLevels else null
    Route.ANTHROPIC -> if (model in setOf("claude-opus-4-6", "claude-sonnet-4-6")) defaultDepthLevels else null
    else -> null
}
fun nativeReasoning(route: Route, model: String) = nativeReasoningLevels(route, model) != null
fun reasoningLevels(route: Route, model: String): List<ReasoningLevel> =
    nativeReasoningLevels(route, model) ?: defaultDepthLevels

fun reasoningLabel(level: ReasoningLevel, native: Boolean): String =
    if (!native) level.label else when (level) {
        ReasoningLevel.QUICK -> "Light"
        ReasoningLevel.BALANCED -> "Medium"
        ReasoningLevel.DEEP -> "High"
        else -> level.label
    }

fun reasoningPreferenceKey(route: Route, origin: String, model: String): String {
    val host = origin.trim().trimEnd('/').let { if (route == Route.CUSTOM) it.removeSuffix("/v1") else it }
    return route.name + "\n" + host + "\n" + model.trim()
}
fun responseDepthStyle(style: String, level: ReasoningLevel, route: Route, model: String): String =
    listOf(style, if (nativeReasoning(route, model)) "" else level.depthInstruction)
        .filter(String::isNotBlank).joinToString("\n")

data class Request(val route: Route, val origin: String, val model: String, val prompt: String,
                   val attachmentId: String? = null, val reasoning: ReasoningLevel = ReasoningLevel.DEFAULT) {
    val nativeEffort get() = if (nativeReasoningLevels(route, model)?.contains(reasoning) == true) reasoning.effort else null
    val reasoningDescription get() = if (nativeReasoning(route, model)) "Thinking effort · " + reasoningLabel(reasoning, true)
        else "Answer depth · " + reasoning.label

    fun authorized(localOnly: Boolean, approved: Request?): Boolean {
        if (reasoning !in reasoningLevels(route, model)) return false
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
