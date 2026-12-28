package dev.auvia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/** Closed vocabulary. No evaluator, executable hooks, substitutions or provider access. */
enum class DraftStep(val title: String) {
    TRIM("Trim each line"),
    REMOVE_EMPTY("Drop blank lines"),
    UNIQUE("Keep the first copy of each line"),
    SORT("Sort lines by Unicode order"),
    BULLETS("Turn lines into a list"),
    UPPER("Uppercase"),
    LOWER("Lowercase"),
    WRAP("Wrap long lines"),
    HEADING("Add a heading"),
    DATES("Keep dated lines");

    fun apply(text: String): String = when (this) {
        TRIM -> text.lines().joinToString("\n") { it.trim() }
        REMOVE_EMPTY -> text.lines().filter(String::isNotBlank).joinToString("\n")
        UNIQUE -> text.lines().distinct().joinToString("\n")
        SORT -> text.lines().sorted().joinToString("\n")
        BULLETS -> text.lines().joinToString("\n") { if (it.isBlank()) it else "• $it" }
        UPPER -> text.uppercase()
        LOWER -> text.lowercase()
        WRAP -> text.lines().joinToString("\n") { line ->
            if (line.length <= 72) line else line.chunked(72).joinToString("\n")
        }
        HEADING -> if (text.lineSequence().firstOrNull()?.startsWith("# ") == true) text else "# Notes\n$text"
        DATES -> {
            val dated = text.lines().filter { dateLine.containsMatchIn(it) }
            if (dated.isEmpty()) "No dates found" else dated.joinToString("\n")
        }
    }
}

private val dateLine = Regex("""\b\d{4}-\d{2}-\d{2}\b|\b\d{1,2}/\d{1,2}/\d{2,4}\b""")

data class SkillRecipe(val name: String, val revision: Int, val steps: List<DraftStep>) {
    init {
        require(name.length in 1..48 && name.isNotBlank() && name == name.trim())
        require(name.none { it.isISOControl() || it.category == CharCategory.FORMAT })
        require(revision in 1..100000 && steps.size in 1..6)
    }

    fun run(input: String): String {
        require(input.length in 1..12000 && input.isNotBlank())
        return steps.fold(input) { text, step ->
            step.apply(text).also { require(it.length <= 12000 && it.isNotBlank()) }
        }
    }

    fun encode(): JSONObject = JSONObject().put("format", "auvia-skill-1")
        .put("name", name).put("revision", revision).put("steps", JSONArray(steps.map { it.name }))

    companion object {
        fun decode(json: JSONObject): SkillRecipe {
            require(json.length() == 4 && json.get("format") == "auvia-skill-1")
            val values = json.getJSONArray("steps")
            require(values.length() in 1..6)
            return SkillRecipe(json.get("name") as String, json.get("revision") as Int,
                List(values.length()) { DraftStep.valueOf(values.get(it) as String) })
        }

        fun parse(raw: String): SkillRecipe {
            require(raw.length in 1..2048 && raw.count { it == '[' || it == '{' } <= 52)
            val tokener = org.json.JSONTokener(raw)
            val recipe = decode(tokener.nextValue() as JSONObject)
            require(tokener.nextClean() == '\u0000')
            return recipe
        }
    }
}

internal data class DraftPreview(val chatId: String, val recipe: SkillRecipe, val before: String) {
    val after = recipe.run(before)
    fun canApply(active: String, draft: String, current: SkillRecipe?) =
        active == chatId && draft == before && recipe == current && before != after
    fun canUndo(active: String, draft: String) = active == chatId && draft == after
}

@Composable
fun LabsControls(vm: AuviaModel) {
    Text("Auvia Labs", style = MaterialTheme.typography.titleLarge)
    Text("Combine local text operations into reusable skills. They only change your draft after you review the result.")
    if (vm.temporary) {
        Text("Return to a saved conversation to use Skills Studio.")
        return
    }
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("Skills Studio") }
    if (open) key(vm.chat.id) {
        SkillEditor(vm) { open = false }
    }
}

@Composable
private fun SkillEditor(vm: AuviaModel, close: () -> Unit) {
    val recipes = vm.state.recipes
    var name by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf(listOf(DraftStep.TRIM, DraftStep.REMOVE_EMPTY)) }
    var data by remember { mutableStateOf("") }
    var tested by remember { mutableStateOf<SkillRecipe?>(null) }
    var result by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<DraftPreview?>(null) }
    var undo by remember { mutableStateOf<DraftPreview?>(null) }
    val old = recipes.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
    val matching = old != null && old.steps == steps && old.name == name.trim()
    val version = (old?.revision ?: 0) + if (matching) 0 else 1
    val current = runCatching { SkillRecipe(name.trim(), version, steps) }.getOrNull()
    val editable = !vm.busy && !vm.importing && !vm.temporary
    fun load(skill: SkillRecipe) {
        name = skill.name
        steps = skill.steps
        tested = null
        result = ""
        preview = null
    }
    ActionSheet(
        onDismissRequest = close,
        title = { Text("Skills Studio") },
        confirmButton = { TextButton(onClick = close) { Text("Done") } },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (recipes.isNotEmpty()) Text("Saved on this device")
                recipes.forEach { recipe ->
                    TextButton(onClick = { load(recipe) }) { Text(recipe.name + " · v" + recipe.revision) }
                }
                OutlinedTextField(name, { name = it.take(48) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Skill name") }, singleLine = true)
                Text("Steps · " + steps.size + "/6")
                steps.forEachIndexed { i, step ->
                    TextButton(onClick = { steps = steps.filterIndexed { j, _ -> i != j } }) {
                        Text("Remove " + (i + 1) + " · " + step.title)
                    }
                }
                var add by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { add = true }, enabled = steps.size < 6) { Text("Add step") }
                    DropdownMenu(add, { add = false }) {
                        DraftStep.entries.forEach { step ->
                            DropdownMenuItem(text = { Text(step.title) }, onClick = { steps = steps + step; add = false })
                        }
                    }
                }
                Text("Sample input")
                val sample = "  blue  \n\nAmber\nblue"
                Text(sample)
                Button(enabled = current != null, onClick = {
                    current?.let {
                        result = it.run(sample)
                        tested = it
                    }
                }) { Text("Test on sample") }
                if (current != null && tested == current) {
                    Text("Sample output")
                    Text(result)
                    if (!matching) OutlinedButton(enabled = old != null || recipes.size < 24, onClick = {
                        vm.update(vm.state.copy(recipes = listOf(current) + recipes.filterNot { it == old }))
                    }) { Text(if (old == null) "Save skill" else "Replace with v$version") }
                    if (matching) {
                        OutlinedButton(enabled = editable && vm.draft.isNotBlank(), onClick = {
                            preview = runCatching { DraftPreview(vm.chat.id, current, vm.draft) }.getOrNull()
                            if (preview == null) result = "Draft would exceed the 12,000-character limit. It was left intact."
                        }) { Text("Preview on draft") }
                        if (vm.draft.isBlank()) Text("Add text to Chat to preview this skill.")
                    }
                    OutlinedButton(onClick = { data = current.encode().toString() }) { Text("Export recipe as JSON") }
                }
                preview?.takeIf { it.recipe == current && matching && it.before == vm.draft }?.let { change ->
                    Column(Modifier.fillMaxWidth().enterPage(change.after)) {
                    Text("Proposed draft")
                    SelectionContainer { Text(change.after) }
                    if (change.after == change.before) Text("The draft is already in this format.")
                    Button(enabled = editable && change.canApply(vm.chat.id, vm.draft, current),
                        onClick = {
                            if (change.canApply(vm.chat.id, vm.draft, current) && !vm.busy && !vm.importing && !vm.temporary) {
                                vm.draft = change.after
                                undo = change
                                preview = null
                            }
                        }) { Text("Apply to draft") }
                    }
                }
                undo?.takeIf { it.canUndo(vm.chat.id, vm.draft) }?.let { change ->
                    Text("Draft updated. Undo is available until you leave this editor or change the draft.")
                    OutlinedButton(enabled = editable, onClick = {
                        if (change.canUndo(vm.chat.id, vm.draft) && !vm.busy && !vm.importing && !vm.temporary) {
                            vm.draft = change.before
                            undo = null
                        }
                    }) { Text("Undo draft change") }
                }
                if (old != null) TextButton(onClick = {
                    vm.update(vm.state.copy(recipes = recipes - old))
                    tested = null
                    preview = null
                }) { Text("Remove saved skill · " + old.name) }
                Text("Copy or paste recipe data below. Draft text and credentials are excluded. Imported recipes must be tested and saved locally.")
                OutlinedTextField(data, { data = it.take(2049) }, Modifier.fillMaxWidth(), shape = fieldShape(), maxLines = 5, label = { Text("Recipe JSON") })
                var message by remember { mutableStateOf("") }
                TextButton(enabled = data.isNotBlank(), onClick = {
                    val recipe = runCatching { SkillRecipe.parse(data) }.getOrNull()
                    if (recipe == null) message = "Invalid or unsupported recipe. No changes made."
                    else {
                        load(recipe)
                        message = "Loaded " + recipe.name + " for review. Check the steps above."
                    }
                }) { Text("Import for review") }
                if (message.isNotBlank()) Text(message)
            }
        }
    )
}
