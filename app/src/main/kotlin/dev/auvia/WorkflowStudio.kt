package dev.auvia

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val workflowLock = Mutex()

@Composable
internal fun WorkflowStudio(vm: AuviaModel) {
    if (vm.temporary) {
        AuviaPanel { Text("Return to a regular chat to use workflows.") }
        return
    }
    val context = LocalContext.current.applicationContext
    val vault = remember(context) { SealedRecord(context, "workflows_v1", "auvia.workflows.v1") }
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<WorkflowBook?>(null) }
    var load by remember { mutableIntStateOf(0) }
    var storage by remember { mutableStateOf("") }
    var writing by remember { mutableStateOf(false) }
    LaunchedEffect(load) {
        storage = "Opening workflows…"
        try {
            saved = withContext(Dispatchers.IO) { workflowLock.withLock { WorkflowBook.decode(vault.read()) } }
            storage = ""
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { storage = "Unable to open workflows. Unlock the device and reload." }
    }
    val book = saved
    if (book == null) {
        AuviaPanel {
            Text(storage)
            TextButton(onClick = { load++ }) { Text("Reload workflows") }
        }
        return
    }

    fun write(next: WorkflowBook, message: String) {
        if (writing) return
        writing = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    workflowLock.withLock {
                        check(WorkflowBook.decode(vault.read()) == book)
                        vault.write(next.encode())
                    }
                }
                saved = next
                storage = message
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                saved = null
                storage = "Could not confirm the change. Reload to check the saved list."
            } finally { writing = false }
        }
    }

    val skills = vm.state.recipes
    var name by remember { mutableStateOf("") }
    var stages by remember { mutableStateOf(emptyList<SkillRecipe>()) }
    var json by remember { mutableStateOf("") }
    var transfer by remember { mutableStateOf("") }
    var removal by remember { mutableStateOf<Workflow?>(null) }
    val cost = stages.sumOf { it.steps.size }
    val plan = remember(name, stages) { runCatching { Workflow(name.trim(), stages) }.getOrNull() }
    val previous = book.find(name)
    val ready = plan != null && plan.available(skills)
    val editable = vm.loaded && !vm.busy && !vm.importing && !writing
    var review by remember(plan, vm.chat.id, vm.draft, skills) { mutableStateOf<WorkflowReview?>(null) }
    var error by remember(plan, vm.chat.id, vm.draft, skills) { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var undo by remember(vm.chat.id) { mutableStateOf<WorkflowReview?>(null) }
    val controls = editable && !working
    fun select(item: Workflow?) {
        name = item?.name.orEmpty()
        stages = item?.stages.orEmpty()
        review = null
        storage = ""
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp),
        contentPadding = PaddingValues(vertical = 10.dp)) {
        item {
            AuviaPanel {
                Text("Workflow Studio", style = MaterialTheme.typography.titleLarge)
                Text("Chain tested Labs skills on your unsent draft. All steps run here. Only you can replace the draft.")
                if (skills.isEmpty()) Text("Create, test and save a skill in AI tools → Labs → Skills Studio first.")
                Text("Saved on this device · " + book.items.size + "/" + MAX_WORKFLOWS)
                if (storage.isNotBlank()) Text(storage, color = MaterialTheme.colorScheme.primary)
                book.items.forEach { item ->
                    Row(Modifier.fillMaxWidth()) {
                        TextButton(enabled = controls, modifier = Modifier.weight(1f), onClick = { select(item) }) {
                            Text(item.name + if (item.available(skills)) "" else " · needs review")
                        }
                        TextButton(enabled = controls, onClick = { removal = item }) { Text("Delete") }
                    }
                }
                if (name.isNotEmpty() || stages.isNotEmpty()) TextButton(enabled = controls, onClick = { select(null) }) {
                    Text("Clear editor")
                }
            }
        }
        item {
            AuviaPanel {
                OutlinedTextField(name, { if (it.length <= 48) name = it }, Modifier.fillMaxWidth(),
                    label = { Text("Workflow name") }, singleLine = true, shape = fieldShape(), enabled = controls)
                Text("${stages.size}/$MAX_STAGES skills · $cost/$MAX_OPERATIONS operations")
                stages.forEachIndexed { index, skill ->
                    HorizontalDivider()
                    Text("${index + 1} · ${skill.name} · v${skill.revision}", style = MaterialTheme.typography.titleMedium)
                    Text(skill.steps.joinToString(" → ") { it.title }, style = MaterialTheme.typography.bodySmall)
                    if (skill !in skills) {
                        Text("Missing or changed skill. Remove this step and add its tested local version.", color = MaterialTheme.colorScheme.error)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(enabled = controls && index > 0, onClick = {
                            stages = stages.toMutableList().apply { add(index - 1, removeAt(index)) }
                        }) { Text("Move up") }
                        TextButton(enabled = controls, onClick = {
                            stages = stages.filterIndexed { i, _ -> i != index }
                        }) { Text("Remove step") }
                    }
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(enabled = controls && skills.isNotEmpty() && stages.size < MAX_STAGES &&
                        skills.any { cost + it.steps.size <= MAX_OPERATIONS }, onClick = { menu = true }) {
                        Text("Add saved skill")
                    }
                    DropdownMenu(menu, { menu = false }, modifier = Modifier.heightIn(max = 270.dp)) {
                        skills.forEach { skill ->
                            DropdownMenuItem(enabled = controls && cost + skill.steps.size <= MAX_OPERATIONS,
                                text = { Text(skill.name + " · v" + skill.revision) },
                                onClick = { stages = stages + skill; menu = false })
                        }
                    }
                }
                if (previous == null && book.items.size == MAX_WORKFLOWS) Text("Delete a workflow to save another.")
                Button(enabled = controls && ready && previous != plan &&
                    (previous != null || book.items.size < MAX_WORKFLOWS), onClick = {
                    if (plan != null && plan.available(vm.state.recipes)) write(book.store(plan), "Saved " + plan.name)
                }) { Text(if (previous == null) "Save workflow" else "Replace " + previous.name) }
            }
        }
        item {
            AuviaPanel {
                Text("Review", style = MaterialTheme.typography.titleMedium)
                Text("Active draft · ${vm.draft.length} characters. No step may exceed 12,000.")
                if (vm.draft.isBlank()) Text("Write a draft in Chat and leave it unsent.")
                Button(enabled = controls && ready && vm.draft.isNotBlank(), onClick = {
                    if (plan != null) {
                        val source = vm.chat
                        working = true
                        error = ""
                        scope.launch {
                            try {
                                review = withContext(Dispatchers.Default) { plan.preview(source.id, source.draft, skills) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                error = "Check the skills and draft length. The draft was left unchanged."
                            } finally { working = false }
                        }
                    }
                }) { Text(if (working) "Running locally…" else "Preview all steps") }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                undo?.takeIf { it.canUndo(vm.chat) }?.let { last ->
                    Text("Draft updated. Undo before leaving this screen or editing the draft.")
                    OutlinedButton(enabled = controls, onClick = {
                        if (last.canUndo(vm.chat) && !vm.busy && !vm.importing && !vm.temporary) {
                            vm.draft = last.before
                            vm.flush()
                            undo = null
                        }
                    }) { Text("Undo workflow") }
                }
            }
        }
        item {
            AuviaPanel {
                Text("Transfer a workflow", style = MaterialTheme.typography.titleMedium)
                Text("Copy the definition or paste JSON to review. It includes skill names, revisions and operations. Drafts and credentials stay out. Only matching local skills can run.")
                OutlinedTextField(json, { json = it.take(8193) }, Modifier.fillMaxWidth(), shape = fieldShape(),
                    label = { Text("Workflow JSON") }, maxLines = 6, enabled = controls)
                TextButton(enabled = controls && ready, onClick = {
                    if (plan != null) { json = plan.encode().toString(); transfer = "Definition ready to copy." }
                }) { Text("Export definition") }
                TextButton(enabled = controls && json.isNotBlank(), onClick = {
                    val imported = runCatching { Workflow.parse(json) }.getOrNull()
                    if (imported == null) transfer = "Invalid definition. No changes made."
                    else {
                        select(imported)
                        transfer = "Loaded " + imported.name + " for review. Inspect the steps above before saving."
                    }
                }) { Text("Import for review") }
                if (transfer.isNotEmpty()) Text(transfer)
            }
        }
    }
    review?.let { result ->
        var page by remember(result) { mutableIntStateOf(result.results.size) }
        ActionSheet(onDismissRequest = { review = null },
            title = { Text("Review " + result.plan.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (0..result.results.size).forEach { i ->
                            AuviaChip(page == i, { page = i }, if (i == 0) "Original" else "Step $i")
                        }
                    }
                    Text(if (page == 0) "Original draft" else result.plan.stages[page - 1].name)
                    SelectionContainer { Text(if (page == 0) result.before else result.results[page - 1]) }
                    if (result.after == result.before) Text("The final draft is unchanged.")
                    if (!vm.temporary && vm.chat.folder.isNotBlank() && page == result.results.size) {
                        val title = ("Workflow · " + result.plan.name).take(100)
                        TextButton(enabled = controls && result.canApply(vm.chat, plan, skills) && vm.state.newProjectWork(vm.chat.folder, title, result.after, 1L) != null, onClick = {
                            if (!vm.busy && !vm.importing && !vm.temporary && result.canApply(vm.chat, plan, vm.state.recipes)) {
                                vm.state.newProjectWork(vm.chat.folder, title, result.after)?.let {
                                    vm.update(it)
                                    vm.notice = "Saved workflow output to project work products. The draft is unchanged."
                                    review = null
                                }
                            }
                        }) { Text("Save final step to project") }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = controls && page == result.results.size && result.canApply(vm.chat, plan, skills),
                    onClick = {
                        if (!vm.busy && !vm.importing && !vm.temporary && result.canApply(vm.chat, plan, vm.state.recipes)) {
                            vm.draft = result.after
                            vm.flush()
                            undo = result
                        }
                        review = null
                    }) { Text("Apply final step") }
            },
            dismissButton = { TextButton(onClick = { review = null }) { Text("Keep draft") } })
    }
    removal?.let { target ->
        ActionSheet(scrollBody = true, onDismissRequest = { removal = null },
            title = { Text("Delete " + target.name + "?") },
            text = { Text("Your saved skills and draft will stay unchanged.") },
            confirmButton = {
                TextButton(enabled = controls, onClick = {
                    removal = null
                    write(WorkflowBook(book.items - target), "Deleted " + target.name)
                }) { Text("Delete workflow") }
            },
            dismissButton = { TextButton(onClick = { removal = null }) { Text("Cancel") } })
    }
}
