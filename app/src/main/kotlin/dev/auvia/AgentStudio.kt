package dev.auvia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

internal fun teamReady(localOnly: Boolean, availability: String, goal: String, count: Int, review: Boolean, limit: Int) =
    localOnly && availability == "Ready" && validTeamRequest(goal, count, review, limit)

@Composable
internal fun AgentStudio(vm: AuviaModel) {
    var name by vm.agentName
    var brief by vm.agentInstructions
    var selected by vm.agentSelection
    val members = vm.state.agents
    var preview by remember { mutableStateOf<TeamPlan?>(null) }
    Text("Agent Studio", style = MaterialTheme.typography.titleLarge)
    Text("Compare up to four perspectives on the same device model. Each role sees only the draft and its own instructions. No files, tools or external actions.")
    if (vm.temporary) {
        Text("Use a regular chat for team runs.")
        return
    }
    if (!vm.localOnly || vm.localStatus != "Ready") {
        Text("Requires a ready local model. Select on-device generation and check availability under Model.")
    }
    members.forEach { role ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(role.name in selected, { checked ->
                selected = if (checked) selected + role.name else selected - role.name
            }, enabled = !vm.busy && (role.name in selected || selected.size < 4))
            Text(role.name, Modifier.weight(1f))
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(enabled = !vm.busy, onClick = { name = role.name; brief = role.instructions }) { Text("Edit") }
            TextButton(enabled = !vm.busy, onClick = {
                selected = selected - role.name
                vm.update(vm.state.copy(agents = members - role))
            }) { Text("Retire") }
        }
    }
    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth().testTag("agent-name"), shape = fieldShape(), singleLine = true, label = { Text("Role name") })
    OutlinedTextField(brief, { brief = it.take(1000) }, Modifier.fillMaxWidth().testTag("agent-brief"), shape = fieldShape(), maxLines = 6, label = { Text("Instructions") })
    val role = Specialist(name.trim(), brief.trim())
    val updating = members.any { it.name.equals(role.name, true) }
    OutlinedButton(enabled = !vm.busy && validRole(role) && (updating || members.size < 12), onClick = {
        val revised = members.filterNot { it.name.equals(role.name, true) } + role
        vm.update(vm.state.copy(agents = revised))
        val remaining = selected.filterNot { it.equals(role.name, true) }.toSet()
        selected = if (remaining.size < 4) remaining + role.name else remaining
        name = ""
        brief = ""
    }) { Text(if (updating) "Update role" else "Save role") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(vm.state.synthesize, { vm.update(vm.state.copy(synthesize = it)) }, enabled = !vm.busy)
        Text("  Synthesize results")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Call limit · " + vm.state.callLimit, Modifier.weight(1f))
        TextButton(enabled = !vm.busy && vm.state.callLimit > 1, onClick = {
            vm.update(vm.state.copy(callLimit = vm.state.callLimit - 1))
        }) { Text("−1") }
        TextButton(enabled = !vm.busy && vm.state.callLimit < 5, onClick = {
            vm.update(vm.state.copy(callLimit = vm.state.callLimit + 1))
        }) { Text("+1") }
    }
    val chosen = members.filter { it.name in selected }
    val count = if (chosen.isEmpty()) 0 else chosen.size + (if (vm.state.synthesize) 1 else 0)
    Text("Draft · " + vm.draft.length + "/2000 characters · " + count + " calls planned")
    if (vm.draft.isBlank()) Text("Enter the question in your chat draft without sending it.")
    if (count > vm.state.callLimit) Text("Choose fewer roles, turn off synthesis or raise the call limit.")
    Text("Runs are sequential. Results stay in memory until you clear them, start another run or leave the chat.")
    val plan = TeamPlan(vm.draft, chosen, vm.state.synthesize, vm.state.callLimit)
    val eligible = vm.foreground && vm.attachment == null && !vm.busy && !vm.importing && !vm.probing &&
        teamReady(vm.localOnly, vm.localStatus, vm.draft, chosen.size, vm.state.synthesize, vm.state.callLimit)
    Button(enabled = eligible, onClick = { preview = plan }) { Text("Review team run") }
    preview?.let { approved ->
        ActionSheet(onDismissRequest = { preview = null },
            title = { Text("Run on " + vm.localName + "?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Up to 3 minutes and " + approved.limit + " calls. Each answer must fit 2,000 characters.")
                    if (approved.review) Text("Synthesis receives the draft and the role answers.")
                    Text(approved.goal)
                    approved.members.forEach { Text(it.name + " · " + it.instructions) }
                }
            }, confirmButton = { TextButton(enabled = eligible && approved == plan, onClick = {
                preview = null
                vm.runSpecialists(approved.members)
            }) { Text("Run once") } },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancel") } })
    }
    TeamResults(vm)
}

@Composable
internal fun TeamResults(vm: AuviaModel) {
    if (vm.teamStatus.isNotEmpty()) {
        Text(vm.teamStatus, color = MaterialTheme.colorScheme.primary)
        vm.findings.forEach { result ->
            Text(result.name, style = MaterialTheme.typography.titleMedium)
            SelectionContainer { Text(result.answer) }
            if (result.answer.length > NOTE_CHARS) Text("Select or copy part of this finding to save a shorter note.", style = MaterialTheme.typography.bodySmall)
            TextButton(enabled = vm.state.notes.size < 50 && validNoteText(result.answer) && result.answer !in vm.state.notes, onClick = {
                vm.update(vm.state.addNote(result.answer))
                vm.notice = "Copied this finding to your saved notes."
            }) { Text(if (result.answer in vm.state.notes) "Saved" else "Save as note") }
            if (!vm.temporary && vm.chat.folder.isNotBlank()) {
                val title = ("Team · " + result.name).take(100)
                TextButton(enabled = !vm.busy && vm.state.newProjectWork(vm.chat.folder, title, result.answer, 1L) != null, onClick = {
                    if (!vm.busy && !vm.temporary) vm.state.newProjectWork(vm.chat.folder, title, result.answer)?.let {
                        vm.update(it)
                        vm.notice = "Saved finding to project work products."
                    }
                }) { Text("Save to project") }
            }
        }
        if (!vm.busy) TextButton(onClick = vm::clearTeam) { Text("Clear team results") }
    }
}
