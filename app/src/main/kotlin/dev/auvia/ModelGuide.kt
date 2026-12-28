package dev.auvia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal enum class Listing(val title: String) {
    ALL("All"), STANDARD("Regular / unknown"), TAGGED("Uncensored matches");
    fun includes(tag: Boolean) = this == ALL || (this == TAGGED) == tag
}

@Composable
internal fun ListingFilter(group: Listing, change: (Listing) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Listing.entries.forEach { item ->
            FilterChip(group == item, { change(item) }, label = { Text(item.title) })
        }
    }
    Text("Matches use listing language and known model names. Unmarked models have unknown moderation. Hosts can still restrict answers.",
        style = MaterialTheme.typography.bodySmall)
}

internal fun serverDescriptions(raw: String, route: Route): Map<String,String> {
    val data = JSONObject(raw).getJSONArray(if (route == Route.OLLAMA) "models" else "data")
    return buildMap {
        for (i in 0 until minOf(data.length(),1024)) {
            val row = data.optJSONObject(i) ?: continue
            val id = if (route == Route.OLLAMA) row.optString("name",row.optString("model")) else row.optString("id")
            val info = row.optJSONObject("info")?.optJSONObject("meta")
            val details = row.optJSONObject("details")
            val about = listOfNotNull(
                row.opt("description") as? String ?: info?.opt("description") as? String,
                details?.opt("family") as? String, details?.opt("parameter_size") as? String,
                details?.opt("quantization_level") as? String, row.opt("owned_by") as? String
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

internal fun AuviaModel.chatStyle(): String = listOf(state.contextStyle(temporary), state.projectContext(chat.folder, temporary),
    state.styles[preferenceId()].orEmpty()).filter(String::isNotBlank).joinToString("\n\n")

@Composable
internal fun ModelGuide(vm: AuviaModel, voice: () -> Unit) {
    val id = vm.preferenceId()
    if (id.isBlank()) return
    HorizontalDivider()
    Text(if (vm.localOnly) vm.localName else vm.model,style = MaterialTheme.typography.titleMedium)
    val row = vm.offers.firstOrNull { it.id == vm.model }
    when {
        vm.localOnly && vm.state.weightId.isNotEmpty() -> Text("Offline text chat · CPU · up to 4,096 tokens including up to 512 generated tokens. Chat stays on this device.")
        vm.localOnly -> Text("On-device text generation for short questions, summaries and rewrites. Auvia checks readiness and can request the Android download where offered.")
        vm.state.provider == Route.ROUTER -> {
            if (row == null) Text("Refresh the catalog to verify the current listing and access rates.")
            else {
                Text(row.about.ifBlank { "Text chat. No description supplied." })
                if (row.controls.isNotEmpty()) Text("Provider parameters · " + row.controls.joinToString(", "))
                Text("Auvia sends reviewed text with a 2,048-token output limit. Other generation settings use provider defaults.")
                if (row.id == "openrouter/free") Text("The router selects a free model per request. The underlying model and provider may vary.")
            }
        }
        else -> {
            Text(vm.descriptions[vm.model] ?: "Text chat requested. This server supplied no model description. Check its model card before relying on specialist abilities.")
            Text(if (vm.webReady) "File retrieval is handled by this Open WebUI server." else "Text requests only. Your server controls generation defaults.")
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
