package dev.auvia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal enum class Listing(val title: String) {
    ALL("All"), STANDARD("Regular / unknown"), TAGGED("Uncensored matches");
    fun includes(tag: Boolean) = this == ALL || (this == TAGGED) == tag
}

@Composable
internal fun ListingFilter(group: Listing, change: (Listing) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Listing.entries.forEach { item ->
            AuviaChip(group == item, { change(item) }, item.title)
        }
    }
    Text("Matches use listing language and known model names. Unmarked models have unknown moderation. Hosts can still restrict answers.",
        style = MaterialTheme.typography.bodySmall)
}

internal fun serverDescriptions(raw: String, route: Route): Map<String,String> {
    return buildMap {
        for ((id, row) in catalogRows(raw, route)) {
            val info = row.optJSONObject("info")?.optJSONObject("meta")
            val details = row.optJSONObject("details")
            val about = listOfNotNull(
                row.opt("displayName") as? String,
                row.opt("description") as? String ?: info?.opt("description") as? String,
                details?.opt("family") as? String, details?.opt("parameter_size") as? String,
                details?.opt("quantization_level") as? String, row.opt("owned_by") as? String,
                ((row.opt("context_length") as? Number) ?: (row.opt("context_window") as? Number) ?: (row.opt("inputTokenLimit") as? Number))
                    ?.toLong()?.takeIf { it > 0 }?.let { "Reported context/input limit $it tokens" },
                (row.opt("outputTokenLimit") as? Number)?.toLong()?.takeIf { it > 0 }?.let { "Reported output limit $it tokens" },
                if (route == Route.FIREWORKS && row.has("supportsServerless") && !row.optBoolean("supportsServerless"))
                    "May require deployment" else null
            ).filter(String::isNotBlank)
            if (about.isNotEmpty()) put(id,about.joinToString(" · ").take(900))
        }
    }
}

internal fun AuviaModel.preferenceId() = currentSpeakerKey().orEmpty()

internal fun Workspace.projectContext(folder: String, privateChat: Boolean): String {
    if (privateChat || !localOnly || folder.isBlank()) return ""
    return projectBriefs[folder]?.let { "Project instructions supplied by the user:\n" + it }.orEmpty()
}

internal fun AuviaModel.chatStyle(): String = listOf(state.contextStyle(temporary, chat.folder, chat.draft), state.projectContext(chat.folder, temporary),
    state.styles[preferenceId()].orEmpty()).filter(String::isNotBlank).joinToString("\n\n")

@Composable
internal fun ModelGuide(vm: AuviaModel, voice: () -> Unit) {
    val id = vm.preferenceId()
    if (id.isBlank()) return
    HorizontalDivider()
    Text(if (vm.localOnly) vm.localName else vm.model,style = MaterialTheme.typography.titleMedium)
    when {
        vm.localOnly && vm.state.autoLocalModel -> Text("Chooses a ready on-device model for each request. Manual model preferences are retained.")
        vm.localOnly && vm.state.weightId.isNotEmpty() -> Text("Offline text chat · CPU · up to 4,096 tokens. Answers use up to 512 tokens. Available memory, thermal status and battery saver reduce the native token and thread budget when needed. Chat stays on this device.")
        vm.localOnly -> Text("On-device text generation for short questions, summaries and rewrites. Auvia checks readiness and can request the Android download where offered.")
        vm.state.provider.direct -> Text(vm.descriptions[vm.model] ?: "Direct text chat. Model access and charges depend on your provider account.")
        else -> {
            Text("Check your server’s model and privacy settings.")
            Text("You will review the server address and exact message before sending.")
        }
    }
    Text("Settings for this model", style = MaterialTheme.typography.titleSmall)
    val saved = vm.state.styles[id].orEmpty()
    var value by remember(id,saved) { mutableStateOf(saved) }
    OutlinedTextField(value, { value = it.take(600) }, Modifier.fillMaxWidth(), shape = fieldShape(),
        minLines = 2, maxLines = 5, label = { Text("Response instructions") },
        placeholder = { Text("For example, lead with a concise answer.") })
    Text("Adds to the assistant style in regular and temporary chats. These instructions are included in the request.", style = MaterialTheme.typography.bodySmall)
    Button(enabled = !vm.busy && saved != value.trim(), onClick = {
        vm.dismiss()
        val styles = if (value.isBlank()) vm.state.styles - id else vm.state.styles + (id to value.trim())
        vm.update(vm.state.copy(styles = styles))
        vm.notice = if (value.isBlank()) "Model instructions cleared." else "Model instructions updated."
    }) { Text(if (value.isBlank() && saved.isNotBlank()) "Clear instructions" else "Apply instructions") }
    OutlinedButton(onClick = voice) { Text("Voice and playback for this model") }
}
