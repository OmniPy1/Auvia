package dev.auvia

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal fun Workspace.contextStyle(
    privateChat: Boolean,
    folder: String = chats.firstOrNull { it.id == active }?.folder.orEmpty(),
    query: String = chats.firstOrNull { it.id == active }?.draft.orEmpty()
): String {
    val instructions = persona?.style.orEmpty()
    if (!localOnly || privateChat || !useSummary) return instructions
    val remembered = memoryForPrompt(privateChat, folder, query).joinToString("\n", transform = ::promptFactLine)
    val memory = listOfNotNull(
        summary.takeIf { it.isNotBlank() }?.let { "Personal context supplied by the user:\n" + it },
        remembered.takeIf { it.isNotBlank() }?.let { "Saved facts supplied by the user:\n" + it }
    ).joinToString("\n\n")
    return listOf(instructions, memory).filter(String::isNotBlank).joinToString("\n\n")
}

@Composable
internal fun PersonalContext(vm: AuviaModel, go: (Place) -> Unit) {
    val saved = vm.state
    var draft by vm.summaryDraft
    val text = draft ?: saved.summary
    var deleting by remember { mutableStateOf(false) }
    var removingExpired by remember { mutableStateOf(false) }
    var resolving by remember { mutableStateOf<Pair<MemoryFact, List<MemoryFact>>?>(null) }
    var fact by rememberSaveable { mutableStateOf("") }
    var project by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var onlyPersona by rememberSaveable { mutableStateOf(false) }
    var factPersona by rememberSaveable { mutableStateOf("") }
    var showSelection by rememberSaveable { mutableStateOf(false) }
    var expiryDays by rememberSaveable { mutableStateOf(0) }
    var expiryChanged by rememberSaveable { mutableStateOf(false) }
    fun expiryLabel(value: Long): String = java.time.Instant.ofEpochMilli(value)
        .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
    val scopeProject = vm.chat.folder
    val scopePersona = saved.persona?.name.orEmpty()
    val selected = saved.memoryForPrompt(vm.temporary, scopeProject, vm.draft)
    var hourText by rememberSaveable(saved.morningHour) { mutableStateOf(if (saved.morningHour in 0..23) saved.morningHour.toString() else "8") }
    val memoryReady = saved.summary.isNotBlank() || saved.facts.isNotEmpty()
    val expired = saved.facts.count { it.isExpired() }
    val conflicts = remember(saved.facts) { saved.facts.associate { it.id to saved.memoryConflicts(it) } }
    Text("About you", style = MaterialTheme.typography.titleLarge)
    Text("Write the details you want your on-device assistant to use. Auvia suggests facts from this chat, and saves one only after you confirm it.")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Use saved memory", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(saved.useSummary, { vm.update(vm.state.copy(useSummary = it)) },
            enabled = memoryReady && !vm.busy,
            modifier = Modifier.semantics { contentDescription = "Use saved memory" })
    }
    Text(when {
        saved.summary.isBlank() && saved.facts.isEmpty() -> "Save a summary or a fact to enable memory."
        !saved.useSummary -> "Off · Saved memory stays out of new prompts."
        !saved.localOnly || vm.temporary -> "Paused · Only regular on-device chats use saved memory."
        else -> "On · New on-device chat and voice use relevant saved memory. Online requests do not directly receive it."
    }, color = MaterialTheme.colorScheme.primary)
    TextButton(onClick = { showSelection = !showSelection }) { Text(if (showSelection) "Hide memory for current draft" else "Review memory for current draft") }
    if (showSelection) {
        Text(if (vm.draft.isBlank()) "No draft yet. This is the selection for an empty query." else "Selected for the active draft’s local model prompt.",
            style = MaterialTheme.typography.bodySmall)
        if (saved.useSummary && saved.localOnly && !vm.temporary && saved.summary.isNotBlank()) Text("Your memory summary is also included.")
        if (selected.isEmpty()) Text("No saved facts selected.")
        selected.forEach { item ->
            Text(item.text)
            Text(listOf(if (item.pinned) "Pinned" else "Saved fact", item.project.ifBlank { "All projects" }, item.persona.ifBlank { "All personas" }, item.source.label).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium)
        }
    }
    Text("Answers may quote these details. Review chat history before switching providers or sharing a conversation.",
        style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(text, { if (it.length <= 1500) draft = it }, Modifier.fillMaxWidth(),
        shape = fieldShape(), label = { Text("Memory summary") }, minLines = 3, maxLines = 7,
        supportingText = { Text(text.length.toString() + " / 1500") })
    Button(enabled = !vm.busy && text.isNotBlank() && text.trim() != saved.summary,
        onClick = { vm.update(vm.state.copy(summary = text.trim())); draft = null }) { Text("Save summary") }
    if (draft != null) TextButton(onClick = { draft = null }) { Text("Discard edits") }
    if (saved.summary.isNotBlank()) TextButton(enabled = !vm.busy, onClick = { deleting = true }) { Text("Delete summary") }
    HorizontalDivider()
    Text("Saved facts", style = MaterialTheme.typography.titleMedium)
    Text("Relevant, pinned and explicitly scoped facts can be used in local prompts. Facts can be limited to one project and persona, edited or deleted. Blank scopes apply to all regular on-device chats.")
    if (expired > 0) TextButton(enabled = !vm.busy, onClick = { removingExpired = true }) { Text("Remove expired facts ($expired)") }
    if (saved.facts.isNotEmpty()) {
        OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
            shape = fieldShape(), label = { Text("Search facts") }, singleLine = true)
    }
    var editing by rememberSaveable { mutableStateOf("") }
    val shown = saved.facts.filter { item ->
        item.id == editing || item.matchesMemorySearch(query)
    }.sortedByDescending { it.pinned }
    if (query.isNotBlank() && shown.isEmpty()) Text("No facts match that search.")
    shown.forEach { item ->
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(12.dp)) {
                if (item.pinned) Text("Pinned", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (item.persona.isNotBlank()) Text(item.persona, style = MaterialTheme.typography.labelMedium)
                if (item.project.isNotBlank()) Text(item.project, style = MaterialTheme.typography.labelMedium)
                Text(item.source.label + if (item.savedAt > 0) " · " + expiryLabel(item.savedAt) else "", style = MaterialTheme.typography.labelMedium)
                if (item.expiresAt > 0) Text(if (item.isExpired()) "Expired · retained until deleted" else "Expires " + expiryLabel(item.expiresAt),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                val competing = conflicts[item.id].orEmpty().filterNot { it.isExpired() }
                if (competing.isNotEmpty() && !item.isExpired()) {
                    Text("Possible conflict · excluded from new prompts until reviewed", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    TextButton(enabled = !vm.busy, onClick = { resolving = item to competing }) { Text("Review this fact") }
                }
                if (editing == item.id) {
                    OutlinedTextField(fact, { if (it.length <= 280) fact = it }, Modifier.fillMaxWidth(), shape = fieldShape(),
                        label = { Text("Fact") }, singleLine = true)
                    OutlinedTextField(project, { project = it.take(50) }, Modifier.fillMaxWidth(), shape = fieldShape(),
                        label = { Text("Project name (optional, exact match)") }, singleLine = true)
                    OutlinedTextField(factPersona, { factPersona = it.take(40) }, Modifier.fillMaxWidth(), shape = fieldShape(),
                        label = { Text("Persona name (optional, exact match)") }, singleLine = true)
                    Text(if (!expiryChanged) "Keep current expiration" else "New expiration", style = MaterialTheme.typography.bodySmall)
                    MemoryExpirySelector(if (expiryChanged) expiryDays else -1) { expiryDays = it; expiryChanged = true }
                    Button(enabled = !vm.busy && fact.trim().isNotEmpty(), onClick = {
                        runCatching { saved.replaceFact(item.id, fact, project, persona = factPersona.trim(), expiresAt = if (expiryChanged) memoryDeadline(expiryDays) else null) }
                            .onSuccess { vm.update(it); editing = ""; fact = ""; project = ""; factPersona = ""; expiryDays = 0; expiryChanged = false }
                            .onFailure { vm.notice = "Could not update. Check fact text, scope and duplicates." }
                    }) { Text("Update fact") }
                    if (saved.chosen.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Only " + saved.chosen, Modifier.weight(1f))
                            Switch(factPersona.equals(saved.chosen, true), { on ->
                                factPersona = if (on) saved.chosen else ""
                            }, enabled = !vm.busy)
                        }
                    }
                    TextButton(onClick = { editing = ""; fact = ""; project = ""; factPersona = ""; expiryDays = 0; expiryChanged = false }) { Text("Cancel") }
                } else Text(item.text)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = !vm.busy, onClick = { vm.update(saved.pinFact(item.id, !item.pinned)) }) {
                        Text(if (item.pinned) "Unpin" else "Pin")
                    }
                    TextButton(enabled = !vm.busy, onClick = {
                        editing = item.id
                        fact = item.text
                        project = item.project
                        factPersona = item.persona
                        expiryDays = 0
                        expiryChanged = false
                    }) { Text("Edit") }
                    Switch(item.enabled && !item.isExpired(), { vm.update(saved.factEnabled(item.id, it)) }, enabled = !vm.busy && !item.isExpired(),
                        modifier = Modifier.semantics { contentDescription = "Use fact" })
                    TextButton(enabled = !vm.busy, onClick = {
                        val next = saved.withoutFact(item.id)
                        if (editing == item.id) { editing = ""; fact = ""; project = ""; factPersona = ""; expiryDays = 0; expiryChanged = false }
                        vm.update(if (next.summary.isBlank() && next.facts.isEmpty()) next.copy(useSummary = false) else next)
                    }) { Text("Delete") }
                }
            }
        }
    }
    if (saved.facts.size >= FACT_CAP) Text("$FACT_CAP facts saved. Delete one before adding another.")
    if (editing.isBlank()) {
        OutlinedTextField(project, { if (it.length <= 50) project = it }, Modifier.fillMaxWidth(),
            shape = fieldShape(), label = { Text("Project name (optional, exact match)") }, singleLine = true)
        if (scopeProject.isNotBlank()) TextButton(onClick = { project = scopeProject }) { Text("Use current project · $scopeProject") }
        OutlinedTextField(fact, { if (it.length <= 280) fact = it }, Modifier.fillMaxWidth(),
            shape = fieldShape(), label = { Text("Add a fact") }, singleLine = true,
            supportingText = { Text(fact.trim().length.toString() + " / 280") })
        MemoryExpirySelector(expiryDays) { expiryDays = it }
        Text("Expired facts are not used in answers. Edit or delete them here.", style = MaterialTheme.typography.bodySmall)
        Button(enabled = !vm.busy && fact.trim().isNotEmpty() && saved.facts.size < FACT_CAP && editing.isBlank(), onClick = {
            val persona = if (onlyPersona) saved.chosen else ""
            runCatching { saved.withFact(fact, project = project, persona = persona, expiresAt = memoryDeadline(expiryDays)) }.onSuccess { next ->
                vm.update(next.copy(useSummary = true))
                fact = ""
                project = ""
                expiryDays = 0
            }.onFailure { vm.notice = "Could not save. Check fact text, scope and duplicates." }
        }) { Text("Save fact") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Only the current persona", Modifier.weight(1f))
            Switch(onlyPersona, { onlyPersona = it }, enabled = saved.chosen.isNotBlank())
        }
    }
    val suggestions = if (vm.temporary || !saved.localOnly) emptyList() else vm.chat.turns.asReversed().take(24)
        .flatMap { memoryCandidates(it.question) }.distinct()
        .filterNot { line -> saved.hasMemory(line, scopeProject, scopePersona) }.take(6)
    if (suggestions.isNotEmpty()) {
        Text("From this chat", style = MaterialTheme.typography.titleMedium)
        Text("Nothing is saved until you tap it. Facts apply to ${scopeProject.ifBlank { "all projects" }} and ${scopePersona.ifBlank { "all personas" }}.")
        suggestions.forEach { line ->
            TextButton(enabled = !vm.busy && saved.facts.size < FACT_CAP, onClick = { vm.saveFacts(listOf(line), scopeProject, scopePersona) }) { Text("Save · " + line) }
        }
    }
    HorizontalDivider()
    Text("Morning brief", style = MaterialTheme.typography.titleMedium)
    Text("An optional local notification. It can include enabled, non-expiring global pinned facts, the last confirmed forecast, and the next reminder. It does not contact a server.")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (saved.morningHour in 0..23) "On at " + saved.morningHour + ":00" else "Off", Modifier.weight(1f))
        Switch(saved.morningHour in 0..23, { on ->
            val hour = hourText.toIntOrNull()?.takeIf { it in 0..23 } ?: 8
            vm.update(vm.state.copy(morningHour = if (on) hour else -1))
        }, enabled = !vm.busy)
    }
    OutlinedTextField(hourText, { hourText = it.filter(Char::isDigit).take(2) }, Modifier.fillMaxWidth(),
        shape = fieldShape(), singleLine = true, label = { Text("Hour, 0–23") })
    TextButton(enabled = !vm.busy && saved.morningHour in 0..23, onClick = {
        val hour = hourText.toIntOrNull()
        if (hour != null && hour in 0..23) vm.update(vm.state.copy(morningHour = hour))
        else vm.notice = "Use an hour from 0 to 23."
    }) { Text("Set this hour") }
    val briefContext = LocalContext.current
    val briefLines = (saved.briefMemoryLines() + listOf(ForecastBoard.read(briefContext).line, nextReminderLine(briefContext)))
        .filter { it.isNotBlank() }.take(6)
    val day = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM d"))
    val digest = writtenBrief(day, saved.morningHour, briefLines)
    Text("Today’s brief", style = MaterialTheme.typography.titleMedium)
    Text("Written on this phone from pinned facts, the last forecast, and the next reminder. Nothing is invented and nothing is sent.")
    Text(digest)
    TextButton(onClick = {
        vm.draft = digest
        vm.notice = "The brief is in the chat draft. Nothing was sent."
        go(Place.CHAT)
    }) { Text("Use in chat") }
    var reminderTick by remember { mutableIntStateOf(0) }
    val reminders = remember(reminderTick) { savedReminders(briefContext) }
    Text("Upcoming reminders", style = MaterialTheme.typography.titleMedium)
    if (reminders.isEmpty()) Text("No reminders queued.")
    reminders.forEach { item ->
        Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            .format(java.util.Date(item.at)) + " · " + item.text)
        TextButton(enabled = !vm.busy, onClick = {
            cancelReminder(briefContext, item.id)
            reminderTick++
        }) { Text("Cancel reminder") }
    }
    HorizontalDivider()
    Text("Memory file", style = MaterialTheme.typography.titleMedium)
    Text("Export shares an unencrypted JSON copy. Choose a trusted destination. Import adds facts without deleting existing ones.")
    val context = LocalContext.current
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri).use { input ->
                val raw = requireNotNull(input).reader().use { reader ->
                    val out = StringBuilder()
                    val buffer = CharArray(4096)
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        require(out.length + count <= MEMORY_IMPORT_CAP)
                        out.append(buffer, 0, count)
                    }
                    out.toString()
                }
                vm.update(applyMemoryFile(vm.state, raw))
                vm.notice = "Memory file added. Turn on Use saved memory if it is off."
            }
        }.onFailure { vm.notice = "That memory file was not imported." }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("application/json")
                .putExtra(android.content.Intent.EXTRA_TEXT, memoryDocument(vm.state))
            runCatching { context.startActivity(android.content.Intent.createChooser(send, "Export memory")) }
                .onFailure { vm.notice = "No app could share the memory file." }
        }) { Text("Export memory") }
        OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "text/plain")) }) { Text("Import memory") }
    }
    HorizontalDivider()
    Text("Bubble over other apps", style = MaterialTheme.typography.titleMedium)
    Text("A small bubble can stay on screen so you can open Auvia or voice without leaving the other app. Android asks for permission to draw over apps.")
    if (PrivacySettings.locked(context)) Text("The floating bubble is unavailable while the app lock is enabled.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !PrivacySettings.locked(context), onClick = {
            if (!android.provider.Settings.canDrawOverlays(context)) {
                runCatching {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + context.packageName)))
                }
            } else {
                androidx.core.content.ContextCompat.startForegroundService(context, android.content.Intent(context, BubbleService::class.java))
            }
        }) { Text("Show bubble") }
        OutlinedButton(onClick = { context.stopService(android.content.Intent(context, BubbleService::class.java)) }) { Text("Hide bubble") }
    }
    HorizontalDivider()
    Text("Data and preferences", style = MaterialTheme.typography.titleMedium)
    ToolLine(Place.IDENTITY) { go(Place.IDENTITY) }
    ToolLine(Place.CONNECTORS) { go(Place.CONNECTORS) }
    ToolLine(Place.GITHUB) { go(Place.GITHUB) }
    ToolLine(Place.NOTES) { go(Place.NOTES) }
    if (removingExpired) ActionSheet(scrollBody = true, onDismissRequest = { removingExpired = false }, title = { Text("Remove expired facts?") },
        text = { Text("Permanently remove expired facts from saved memory. Other facts, the summary, current conversations and exported copies are not changed.") },
        confirmButton = { TextButton(enabled = !vm.busy, onClick = {
            vm.update(vm.state.removeExpiredMemory())
            if (editing.isNotBlank() && vm.state.facts.none { it.id == editing }) { editing = ""; fact = ""; project = ""; factPersona = ""; expiryDays = 0; expiryChanged = false }
            removingExpired = false
        }) { Text("Remove expired") } }, dismissButton = { TextButton(onClick = { removingExpired = false }) { Text("Cancel") } })
    resolving?.let { (kept, competing) ->
        ActionSheet(scrollBody = true, onDismissRequest = { resolving = null }, title = { Text("Review possible conflict") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Keep active", style = MaterialTheme.typography.labelMedium)
                    Text(kept.text)
                    Text("Disable these competing facts", style = MaterialTheme.typography.labelMedium)
                    competing.forEach { Text(it.text) }
                    Text("Disabled facts stay in your memory list, where you can edit or re-enable them. Nothing is deleted or sent.")
                }
            }, confirmButton = { TextButton(enabled = !vm.busy, onClick = {
                runCatching {
                    val current = vm.state
                    require(current.facts.firstOrNull { it.id == kept.id } == kept &&
                        competing.all { old -> current.facts.firstOrNull { it.id == old.id } == old })
                    current.resolveMemoryConflict(kept.id, competing.map { it.id }.toSet())
                }.onSuccess { vm.update(it) }.onFailure { vm.notice = "Memory changed. Review the current facts again." }
                resolving = null
            }) { Text("Keep this fact") } }, dismissButton = { TextButton(onClick = { resolving = null }) { Text("Cancel") } })
    }
    if (deleting) ActionSheet(scrollBody = true, onDismissRequest = { deleting = false }, title = { Text("Delete saved summary?") },
        text = { Text(if (saved.facts.isEmpty()) "Memory will switch off. Earlier answers and exported copies stay unchanged."
            else "The summary is removed. Saved facts stay until you delete them.") },
        confirmButton = { TextButton(onClick = {
            val keep = vm.state.facts.isNotEmpty() && vm.state.useSummary
            vm.update(vm.state.copy(summary = "", useSummary = keep))
            draft = null
            deleting = false
        }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
}


@Composable
private fun MemoryExpirySelector(days: Int, select: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = when (days) { -1 -> "Keep existing"; 0 -> "Never"; else -> "$days days" }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("Expiration: $label") }
        DropdownMenu(open, { open = false }) {
            memoryDurations.forEach { duration ->
                DropdownMenuItem(text = { Text(if (duration == 0) "Never" else "After $duration days") },
                    onClick = { select(duration); open = false })
            }
        }
    }
}
