package dev.auvia

// The WorkRequest UUID supplies a per-run nonce. Keep even chat identifiers out of Data.
internal data class WorkflowTicket(val nonce: String, val target: String, val binding: String) {
    companion object {
        fun create(nonce: String, chat: Conversation, plan: Workflow): WorkflowTicket {
            require(chat.id.isNotBlank() && chat.draft.isNotBlank() && chat.draft.length <= 12000)
            val target = draftBinding(listOf("workflow-chat-v1", nonce, chat.id))
            val binding = draftBinding(buildList {
                add("workflow-input-v1")
                add(nonce)
                add(target)
                add(chat.draft)
                add(plan.name)
                for (skill in plan.stages) {
                    add(skill.name)
                    add(skill.revision.toString())
                    add(skill.steps.joinToString(",") { it.name })
                }
            })
            return WorkflowTicket(nonce, target, binding)
        }
    }

    fun targets(id: String) = target == draftBinding(listOf("workflow-chat-v1", nonce, id))

    fun evaluate(
        state: Workspace, book: WorkflowBook, beforeStage: (Int) -> Unit = {}
    ): WorkflowReview? {
        val chat = state.chats.singleOrNull { targets(it.id) } ?: return null
        if (chat.id.isBlank() || chat.draft.isBlank() || chat.draft.length > 12000) return null
        val plan = book.items.singleOrNull { create(nonce, chat, it) == this } ?: return null
        if (!plan.available(state.recipes)) return null
        return plan.preview(chat.id, chat.draft, state.recipes, beforeStage)
    }

    fun receipt(review: WorkflowReview) =
        draftBinding(listOf("workflow-output-v1", nonce, target, binding) + review.results)

    fun verify(state: Workspace, book: WorkflowBook, active: String, proof: String): WorkflowReview? {
        if (!targets(active)) return null
        return evaluate(state, book)?.takeIf { receipt(it) == proof }
    }
}
