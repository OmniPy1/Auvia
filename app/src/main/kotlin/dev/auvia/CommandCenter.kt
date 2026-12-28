package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal data class SessionStats(val projects: Int, val drafts: Int, val answers: Int, val measured: Int, val median: Long?)

internal fun sessionStats(chats: List<Conversation>): SessionStats {
    val times = chats.flatMap { c -> c.turns.map { it.milliseconds } }.filter { it > 0 }.sorted()
    val mid = times.size / 2
    val median = when {
        times.isEmpty() -> null
        times.size % 2 == 1 -> times[mid]
        else -> times[mid-1] + (times[mid]-times[mid-1]) / 2
    }
    return SessionStats(chats.map { it.folder }.filter(String::isNotBlank).distinct().size,
        chats.count { it.draft.isNotBlank() }, chats.sumOf { it.turns.size }, times.size, median)
}

@Composable
internal fun CommandCenter(vm: AuviaModel, list: LazyListState, go: (Place) -> Unit) {
    val state = vm.state
    val stats = remember(state.chats) { sessionStats(state.chats) }
    val selected = when {
        vm.localOnly -> vm.localName + " · " + vm.localStatus
        state.provider.direct && !vm.hasKey -> state.provider.label + " · API key required"
        vm.model.isBlank() -> state.provider.label + " · choose a model"
        else -> state.provider.label + " · " + vm.model
    }
    val now = when {
        vm.benchmark.running -> vm.benchmark.status
        vm.teamBusy -> vm.teamStatus.ifBlank { "Starting team" }
        vm.busy -> "Generating an answer"
        vm.voice.capturing -> "Listening"
        vm.voice.running -> vm.voice.status
        vm.importing -> "Processing input"
        vm.probing || vm.listing -> "Checking models"
        else -> "No foreground task"
    }
    LazyColumn(state = list, contentPadding = PaddingValues(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(state.dock.gap.dp)) {
        item {
            AuviaPanel {
                Text("Now", style = MaterialTheme.typography.titleLarge)
                Text(now, color = MaterialTheme.colorScheme.primary)
                Text(selected)
                Text(previewPath("", state.localOnly, state.provider).detail, style = MaterialTheme.typography.bodySmall)
                if (vm.busy || vm.voice.running)
                    Button(onClick = vm::stop) { Text("Stop current task") }
                if (vm.teamBusy || vm.findings.isNotEmpty()) TeamResults(vm)
                Text("Your model cannot access GitHub connections. Online requests need a separate approval for each send.")
                TextButton(onClick = { go(Place.MODELS) }) { Text("Review model route") }
            }
        }
        item { AuviaPanel { BackgroundSkills(vm) } }
        item {
            AuviaPanel {
                Text("Saved work", style = MaterialTheme.typography.titleLarge)
                Text("${stats.projects} projects · ${stats.drafts} drafts · ${state.notes.size} notes")
                Text("${stats.answers} answers in ${state.chats.size} regular chats")
                stats.median?.let { Text("Median response time · $it ms across ${stats.measured} measured answers") }
                Text(if (vm.approvedSends == 0) "No approved online sends recorded on this phone."
                    else vm.approvedSends.toString() + " approved online sends on this phone. This is not a provider bill.")
                Text(routeAdvice(state.localOnly, state.freeOnly, false, vm.localStatus == "Ready"),
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { go(Place.PROJECTS) }) { Text("Search workspace") }
            }
        }
        item {
            AuviaPanel {
                Text("Privacy and storage", style = MaterialTheme.typography.titleLarge)
                Text(vm.storage.ifBlank { "Encrypted workspace open" })
                Text(if (!state.useSummary) "Memory off" else if (!vm.localOnly || vm.temporary)
                    "Personal memory paused" else "Personal memory enabled on device")
                Text(if (state.voice.readReplies) "Regular replies may play aloud" else "Automatic playback off")
                listOf(Place.MEMORY, Place.CONNECTORS, Place.GITHUB, Place.BACKUPS, Place.DEVICE).forEach { p -> ToolLine(p) { go(p) } }
            }
        }
        item {
            AuviaPanel {
                Text("Recent activity", style = MaterialTheme.typography.titleLarge)
                if (state.events.isEmpty()) Text("No saved activity")
                state.events.take(5).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                TextButton(onClick = { go(Place.ACTIVITY) }) { Text("All activity") }
            }
        }
    }
}
