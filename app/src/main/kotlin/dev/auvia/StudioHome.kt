package dev.auvia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable
internal fun StudioHome(vm: AuviaModel, list: LazyListState, go: (Place) -> Unit) {
    var group by rememberSaveable { mutableStateOf(Section.PERSONAL) }
    val scroll = rememberScrollState()
    Column {
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Section.entries.forEach { section ->
                val active = group == section
                Box(Modifier.heightIn(min = 48.dp).selectable(active, role = Role.RadioButton,
                    onClick = { group = section }), contentAlignment = Alignment.Center) {
                    Text(section.title, style = MaterialTheme.typography.titleSmall,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        val position = if (group == Section.PERSONAL) list else key(group) { rememberLazyListState() }
        LazyColumn(state = position, verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 22.dp)) {
            if (group == Section.PERSONAL) item {
                AppearanceControls(vm)
            }
            items(group.places.toList(), key = { it.name }) { place ->
                Surface(shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = vm.state.appearance.alpha),
                    modifier = Modifier.fillMaxWidth().testTag("open-" + place.name).clickable { go(place) }) {
                    Row(Modifier.padding(vm.state.appearance.padding.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(place.mark.vector, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(if (place == Place.LAYOUT) "Navigation & layout" else place.title,
                                style = MaterialTheme.typography.titleMedium)
                            Text(place.summary, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Rounded.ChevronRight, null)
                    }
                }
            }
            if (group == Section.SYSTEM) item {
                Text("Private preview 0.4.0 · One encrypted workspace on this device. No cloud sync. Export before changing installations. Uninstalling removes local data.")
            }
        }
    }
}

@Composable
internal fun NavigationEditor(vm: AuviaModel, list: LazyListState) {
    val saved = vm.state.dock
    var raw by rememberSaveable { mutableStateOf(saved.encode().toString()) }
    val prefs = remember(raw) { DockPrefs.decode(JSONObject(raw)) }
    fun change(value: DockPrefs) { raw = value.encode().toString() }
    var picker by remember { mutableIntStateOf(-1) }
    val unused = Place.entries.filter { p -> prefs.tabs.none { it.place == p } }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Navigation & layout", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Button(enabled = prefs != saved, onClick = {
                vm.update(vm.state.copy(dock = prefs))
            }) { Text("Apply layout") }
        }
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(if (prefs == saved) "Applied · " + saved.tabs.size + " icons" else "Preview · apply to save your changes",
                    color = MaterialTheme.colorScheme.primary)
                DockPreview(prefs)
                Text("Choose 2–6 shortcuts. Use the gear to reach all sections, even when Studio is hidden.",
                    style = MaterialTheme.typography.bodyMedium)
                Box {
                    OutlinedButton(enabled = prefs.tabs.size < 6, onClick = { picker = prefs.tabs.size }) {
                        Icon(Icons.Rounded.Add, null)
                        Text("Add shortcut")
                    }
                    DropdownMenu(picker == prefs.tabs.size, { picker = -1 }, Modifier.heightIn(max = 320.dp)) {
                        unused.forEach { place ->
                            DropdownMenuItem(text = { Text(place.title) }, leadingIcon = { Icon(place.mark.vector, null) },
                                modifier = Modifier.testTag("add-" + place.name), onClick = {
                                    picker = -1
                                    change(prefs.copy(tabs = prefs.tabs + Shortcut(place)))
                                })
                        }
                    }
                }
            }
            itemsIndexed(prefs.tabs, key = { _, t -> t.place.name }) { index, tab ->
                AuviaPanel {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(tab.mark.vector, null, tint = MaterialTheme.colorScheme.primary)
                        Text(tab.place.title, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.titleMedium)
                        IconButton(enabled = prefs.tabs.size > 2, onClick = {
                            change(prefs.copy(tabs = prefs.tabs - tab))
                        }) { Icon(Icons.Rounded.Close, "Remove " + tab.place.title) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            TextButton(onClick = { picker = index }, modifier = Modifier.testTag("icon-" + tab.place.name)) {
                                Text("Change icon")
                            }
                            DropdownMenu(picker == index, { picker = -1 }, Modifier.heightIn(max = 320.dp)) {
                                Mark.entries.forEach { mark ->
                                    DropdownMenuItem(text = { Text(mark.title) }, leadingIcon = { Icon(mark.vector, null) },
                                        onClick = {
                                            picker = -1
                                            change(prefs.edit(index, tab.copy(mark = mark)))
                                        })
                                }
                            }
                        }
                        IconButton(enabled = index > 0, onClick = { change(prefs.move(index, index - 1)) }) {
                            Icon(Icons.Rounded.KeyboardArrowUp, "Move " + tab.place.title + " earlier")
                        }
                        IconButton(enabled = index < prefs.tabs.lastIndex, onClick = { change(prefs.move(index, index + 1)) }) {
                            Icon(Icons.Rounded.KeyboardArrowDown, "Move " + tab.place.title + " later")
                        }
                    }
                }
            }
            item {
                AuviaPanel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Show labels when they fit", Modifier.weight(1f))
                        Switch(prefs.labels, { change(prefs.copy(labels = it)) }, modifier = Modifier.testTag("dock-labels"))
                    }
                    Adjust("Icon size", prefs.iconSize, 20..32, " dp") { change(prefs.copy(iconSize = it)) }
                    Adjust("Side margins", prefs.margin, 8..28, " dp") { change(prefs.copy(margin = it)) }
                    Adjust("Section spacing", prefs.gap, 8..22, " dp") { change(prefs.copy(gap = it)) }
                    Adjust("Field corners", if (prefs.fieldRadius < 0) vm.state.appearance.corner / 2 else prefs.fieldRadius,
                        0..28, " dp") { change(prefs.copy(fieldRadius = it)) }
                    Column(Modifier.fillMaxWidth().padding(horizontal = (prefs.margin / 2).dp),
                        verticalArrangement = Arrangement.spacedBy(prefs.gap.dp)) {
                        Text("Field preview", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField("Sample message", {}, readOnly = true, modifier = Modifier.fillMaxWidth(),
                            shape = fieldShape(prefs))
                    }
                    Text("Use Appearance Studio for text size, panel padding and theme colors.")
                    TextButton(onClick = { change(saved) }, enabled = saved != prefs) { Text("Discard changes") }
                    OutlinedButton(onClick = { change(DockPrefs()) }) { Text("Restore defaults") }
                }
            }
        }
    }
}

@Composable
internal fun fieldShape(prefs: DockPrefs = LocalDock.current) =
    if (prefs.fieldRadius < 0) MaterialTheme.shapes.small else RoundedCornerShape(prefs.fieldRadius.dp)
