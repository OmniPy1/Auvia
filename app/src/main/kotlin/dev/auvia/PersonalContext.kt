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

internal fun Workspace.contextStyle(privateChat: Boolean): String {
    val instructions = persona?.style.orEmpty()
    if (!localOnly || privateChat || !useSummary) return instructions
    val person = persona?.name.orEmpty()
    val remembered = facts.filter { it.enabled && (it.persona.isBlank() || it.persona.equals(person, true)) }
        .sortedByDescending { it.pinned }
        .joinToString("\n") { fact ->
        val pin = if (fact.pinned) "Pinned · " else ""
        val tag = fact.project.takeIf { it.isNotBlank() }?.let { "[$it] " }.orEmpty()
        "• " + pin + tag + fact.text
    }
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
    var fact by rememberSaveable { mutableStateOf("") }
    var project by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var onlyPersona by rememberSaveable { mutableStateOf(false) }
    var factPersona by rememberSaveable { mutableStateOf("") }
    var hourText by rememberSaveable(saved.morningHour) { mutableStateOf(if (saved.morningHour in 0..23) saved.morningHour.toString() else "8") }
    val memoryReady = saved.summary.isNotBlank() || saved.facts.isNotEmpty()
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
        else -> "On · New on-device chat and voice include saved memory. Online requests do not."
    }, color = MaterialTheme.colorScheme.primary)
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
    Text("Each fact can be pinned, limited to one persona, left out of new prompts, edited, or deleted. Blank persona means every on-device persona can use it. Up to $FACT_CAP facts stay on this phone.")
    if (saved.facts.isNotEmpty()) {
        OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
            shape = fieldShape(), label = { Text("Search facts") }, singleLine = true)
    }
    var editing by rememberSaveable { mutableStateOf("") }
    val shown = saved.facts.filter { item ->
        item.id == editing || query.isBlank() || item.text.contains(query, true) || item.project.contains(query, true) || item.persona.contains(query, true)
    }.sortedByDescending { it.pinned }
    if (query.isNotBlank() && shown.isEmpty()) Text("No facts match that search.")
    shown.forEach { item ->
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(12.dp)) {
                if (item.pinned) Text("Pinned", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (item.persona.isNotBlank()) Text(item.persona, style = MaterialTheme.typography.labelMedium)
                if (item.project.isNotBlank()) Text(item.project, style = MaterialTheme.typography.labelMedium)
                if (editing == item.id) {
                    OutlinedTextField(fact, { if (it.length <= 280) fact = it }, Modifier.fillMaxWidth(), shape = fieldShape(),
                        label = { Text("Fact") }, singleLine = true)
                    Button(enabled = !vm.busy && fact.trim().isNotEmpty(), onClick = {
                        runCatching { saved.replaceFact(item.id, fact, project, persona = factPersona.trim()) }
                            .getOrNull()?.let { vm.update(it); editing = "" }
                    }) { Text("Update fact") }
                    if (saved.chosen.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Only " + saved.chosen, Modifier.weight(1f))
                            Switch(factPersona.equals(saved.chosen, true), { on ->
                                factPersona = if (on) saved.chosen else ""
                            }, enabled = !vm.busy)
                        }
                    }
                    TextButton(onClick = { editing = "" }) { Text("Cancel") }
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
                    }) { Text("Edit") }
                    Switch(item.enabled, { vm.update(saved.factEnabled(item.id, it)) }, enabled = !vm.busy,
                        modifier = Modifier.semantics { contentDescription = "Use fact" })
                    TextButton(enabled = !vm.busy, onClick = {
                        val next = saved.withoutFact(item.id)
                        if (editing == item.id) editing = ""
                        vm.update(if (next.summary.isBlank() && next.facts.isEmpty()) next.copy(useSummary = false) else next)
                    }) { Text("Delete") }
                }
            }
        }
    }
    if (saved.facts.size >= FACT_CAP) Text("$FACT_CAP facts saved. Delete one before adding another.")
    OutlinedTextField(project, { if (it.length <= 40) project = it }, Modifier.fillMaxWidth(),
        shape = fieldShape(), label = { Text("Project tag (optional)") }, singleLine = true)
    OutlinedTextField(fact, { if (it.length <= 280) fact = it }, Modifier.fillMaxWidth(),
        shape = fieldShape(), label = { Text("Add a fact") }, singleLine = true,
        supportingText = { Text(fact.trim().length.toString() + " / 280") })
    Button(enabled = !vm.busy && fact.trim().isNotEmpty() && saved.facts.size < FACT_CAP && editing.isBlank(), onClick = {
        val persona = if (onlyPersona) saved.chosen else ""
        runCatching { saved.withFact(fact, project = project, persona = persona) }.getOrNull()?.let { next ->
            vm.update(next.copy(useSummary = true))
            fact = ""
            project = ""
        }
    }) { Text("Save fact") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Only the current persona", Modifier.weight(1f))
        Switch(onlyPersona, { onlyPersona = it }, enabled = saved.chosen.isNotBlank())
    }
    val suggestions = vm.chat.turns.flatMap { memoryCandidates(it.question) }.distinct()
        .filter { line -> saved.facts.none { it.text.equals(line, true) } }.take(6)
    if (suggestions.isNotEmpty()) {
        Text("From this chat", style = MaterialTheme.typography.titleMedium)
        Text("Nothing here is saved until you tap it.")
        suggestions.forEach { line ->
            TextButton(enabled = !vm.busy && saved.facts.size < FACT_CAP, onClick = { vm.saveFacts(listOf(line)) }) { Text("Save · " + line) }
        }
    }
    HorizontalDivider()
    Text("Morning brief", style = MaterialTheme.typography.titleMedium)
    Text("An optional local notification. It can include pinned facts, the last confirmed forecast, and the next reminder. It does not contact a server.")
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
    val pins = saved.facts.filter { it.enabled && it.pinned }.map { it.text }
    val shared = if (pins.isNotEmpty()) emptyList() else saved.facts.filter { it.enabled && it.persona.isBlank() }.map { it.text }
    val briefLines = (pins + shared + listOf(ForecastBoard.read(briefContext).line, nextReminderLine(briefContext)))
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
    Text("Export is a JSON copy of the summary and facts. Import adds facts and does not delete the ones already here.")
    val context = LocalContext.current
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri).use { input ->
                val raw = input?.reader()?.readText().orEmpty()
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
