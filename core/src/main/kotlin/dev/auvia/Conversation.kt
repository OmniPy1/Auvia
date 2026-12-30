package dev.auvia

import java.util.UUID

data class Turn(
    val question: String,
    val answer: String,
    val via: String,
    val milliseconds: Long = 0L,
    val firstTextMs: Long = 0L
)

data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val turns: List<Turn> = emptyList(),
    val title: String = "",
    val folder: String = "",
    val pinned: Boolean = false,
    val draft: String = ""
) {
    val label: String get() = title.ifBlank {
        (turns.firstOrNull()?.question ?: draft).lineSequence().first().take(60).ifBlank { "New conversation" }
    }
    fun matches(search: String): Boolean = listOf(label, folder, draft).any { it.contains(search, true) } ||
        turns.any { it.question.contains(search, true) || it.answer.contains(search, true) }

    fun branch(index: Int, edit: Boolean): Conversation {
        require(index in turns.indices)
        return Conversation(turns = turns.take(if (edit) index else index + 1),
            title = "Branch · " + label.take(48), folder = folder, draft = if (edit) turns[index].question else "")
    }

    fun transcript(): String = buildString {
        appendLine("# " + label)
        turns.forEach { turn ->
            appendLine("\n## You\n")
            appendLine(turn.question)
            appendLine("\n## " + turn.via + "\n")
            appendLine(turn.answer)
        }
    }
}

data class Persona(val name: String, val greeting: String, val style: String)
data class ContextWindow(val prompt: String, val count: Int, val omitted: Int)

// Application safety budgets, not claims about a provider's context size.
data class ChatBudget(val characters: Int, val exchanges: Int) {
    init { require(characters in 12000..48000 && exchanges in 1..64) }
}

fun chatBudget(route: Route, model: String): ChatBudget = when {
    route == Route.DEVICE && model == "Gemini Nano" -> ChatBudget(12000, 8)
    route == Route.DEVICE -> ChatBudget(12000, 16)
    route.fixedOrigin.isEmpty() -> ChatBudget(12000, 24)
    model.contains("mini", true) || model.contains("lite", true) ||
        model.contains("small", true) -> ChatBudget(24000, 32)
    else -> ChatBudget(48000, 64)
}

// Keep a contiguous suffix of complete exchanges. Never silently truncate a user's latest text.
fun contextWindow(thread: Conversation, style: String = "", useHistory: Boolean = true,
                  budget: ChatBudget = ChatBudget(12000, 8)): ContextWindow {
    val question = thread.draft.trim()
    require(question.isNotEmpty())
    val intro = if (style.isBlank()) "" else "Response style:\n" + style.trim() + "\n\n"
    val plain = intro + question
    require(question.length <= 12000 && plain.length <= budget.characters)
    val pairs = ArrayDeque<String>()
    var remaining = budget.characters - plain.length - "Current question:\n".length
    if (useHistory) for (turn in thread.turns.asReversed().take(budget.exchanges)) {
        val pair = "Earlier question:\n" + turn.question + "\nEarlier response:\n" + turn.answer + "\n\n"
        if (pair.length > remaining) break
        pairs.addFirst(pair)
        remaining -= pair.length
    }
    val prompt = if (pairs.isEmpty()) plain else intro + pairs.joinToString("") + "Current question:\n" + question
    return ContextWindow(prompt, pairs.size, thread.turns.size - pairs.size)
}

fun List<Conversation>.upsert(chat: Conversation): List<Conversation> =
    listOf(chat) + filterNot { it.id == chat.id }
