package dev.auvia

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.heading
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable
internal fun StudioHome(vm: AuviaModel, list: LazyListState, go: (Place) -> Unit) {
    var group by rememberSaveable { mutableStateOf(Section.PERSONAL) }
    var filter by rememberSaveable { mutableStateOf("") }
    Column {
        SearchPill(filter, { filter = it.take(80) }, "Search settings", Modifier.testTag("settings-search"))
        if (filter.isNotBlank()) {
            val matches = Section.entries.flatMap { it.places.toList() }.filter { p ->
                placeSearchText(p).contains(filter.trim(), true)
            }
            val looks = appearanceSearch(filter)
            val guides = settingGuides(filter)
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(top = 6.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp)) {
                if (looks) item { AppearanceControls(vm) }
                items(matches, key = { it.name }) { p ->
                    PreferenceRow(p.title, p.summary, p.mark, Modifier.testTag("open-" + p.name)) { go(p) }
                }
                items(guides, key = { "guide-" + it.title }) { guide ->
                    PreferenceRow(guide.title, guide.detail, guide.place.mark,
                        Modifier.testTag("guide-" + guide.place.name)) { go(guide.place) }
                }
                if (!looks && matches.isEmpty() && guides.isEmpty()) item {
                    Text("No matching settings", Modifier.padding(18.dp))
                }
            }
            return
        }
        SectionTabs(Section.entries.map { it.title }, group.ordinal) { group = Section.entries[it] }
        val positions = Section.entries.map { section ->
            if (section == Section.PERSONAL) list else key(section) { rememberLazyListState() }
        }
        val position = positions[group.ordinal]
        val panelBorder = if (vm.state.appearance.highContrast)
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null
        LazyColumn(modifier = Modifier.enterPage(group), state = position, verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 22.dp)) {
            item {
                Surface(shape = MaterialTheme.shapes.large,
                    border = panelBorder,
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = vm.state.appearance.alpha)) {
                    Column(Modifier.fillMaxWidth()) {
                        if (group == Section.PERSONAL) AppearanceControls(vm)
                        group.places.forEachIndexed { index, place ->
                            if (index > 0 || group == Section.PERSONAL) {
                                HorizontalDivider(Modifier.padding(start = (vm.state.appearance.padding + 38).dp, end = vm.state.appearance.padding.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            PreferenceRow(
                                title = if (place == Place.LAYOUT) "Navigation & layout" else place.title,
                                subtitle = when (place) {
                                    Place.IDENTITY -> vm.state.persona?.name ?: place.summary
                                    Place.MODELS -> if (vm.localOnly) vm.localName + " · on device" else vm.model.ifBlank { place.summary }
                                    Place.LAYOUT -> vm.state.dock.tabs.size.toString() + " shortcuts · " + place.summary
                                    else -> place.summary
                                },
                                mark = place.mark, modifier = Modifier.testTag("open-" + place.name)
                            ) { go(place) }
                        }
                    }
                }
            }
            if (group == Section.SYSTEM) item {
                Text("Private build " + BuildConfig.VERSION_NAME + " · Stored on this device. Optional direct Wi-Fi sync. Export before uninstalling.",
                    Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                UpdateActions(vm)
            }
            val guides = settingCatalog.filter { it.section == group }
            if (guides.isNotEmpty()) item {
                Text("Also available", Modifier.semantics { heading() }.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.titleSmall)
                Surface(shape = MaterialTheme.shapes.large, border = panelBorder,
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = vm.state.appearance.alpha)) {
                    Column(Modifier.fillMaxWidth()) {
                        guides.forEachIndexed { index, guide ->
                            if (index > 0) HorizontalDivider(
                                Modifier.padding(start = (vm.state.appearance.padding + 38).dp, end = vm.state.appearance.padding.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            PreferenceRow(guide.title, guide.detail, guide.place.mark,
                                Modifier.testTag("guide-" + guide.title)) { go(guide.place) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PreferenceRow(title: String, subtitle: String, mark: Mark, modifier: Modifier = Modifier, open: () -> Unit) {
    val style = LocalStyle.current
    Row(modifier.fillMaxWidth().softTap(role = Role.Button, onClick = open)
        .heightIn(min = 60.dp).padding(horizontal = style.padding.dp, vertical = (LocalDock.current.gap * .78f).dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(mark.vector, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurface)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) Text(subtitle, color = if (style.highContrast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.mirrorInRtl(), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LayoutPreview(prefs: DockPrefs, fields: Boolean) {
    if (LocalStyle.current.reduceMotion || LocalStyle.current.transitionMs == 0) LayoutPreviewBody(prefs, fields, Modifier)
    else LayoutPreviewLive(prefs, fields)
}

@Composable
private fun LayoutPreviewLive(prefs: DockPrefs, fields: Boolean) {
    val loop = rememberInfiniteTransition(label = "Layout preview")
    val breathe by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse),
        label = "Field")
    LayoutPreviewBody(prefs, fields, Modifier.graphicsLayer { translationY = (-3).dp.toPx() * breathe })
}

@Composable
private fun LayoutPreviewBody(prefs: DockPrefs, fields: Boolean, lift: Modifier) {
    if (fields) {
        Column(Modifier.fillMaxWidth().then(lift).padding(horizontal = prefs.margin.dp),
            verticalArrangement = Arrangement.spacedBy(prefs.gap.dp)) {
            Text("Field preview", style = MaterialTheme.typography.labelMedium)
            OutlinedTextField("Sample message", {}, readOnly = true, singleLine = true,
                modifier = Modifier.fillMaxWidth(), shape = fieldShape(prefs))
        }
    } else {
        Box(Modifier.fillMaxWidth().then(lift), contentAlignment = Alignment.Center) { DockPreview(prefs) }
    }
}

@Composable
internal fun NavigationEditor(vm: AuviaModel, list: LazyListState) {
    val saved = vm.state.dock
    var raw by rememberSaveable { mutableStateOf(saved.encode().toString()) }
    val prefs = remember(raw) { DockPrefs.decode(JSONObject(raw)) }
    fun change(value: DockPrefs) {
        val next = if (value.start == Place.CHAT || value.tabs.any { it.place == value.start }) value
            else value.copy(start = Place.CHAT)
        raw = next.encode().toString()
    }
    var picker by remember { mutableIntStateOf(-1) }
    val unused = Place.entries.filter { p -> prefs.tabs.none { it.place == p } }
    var fields by rememberSaveable { mutableStateOf(false) }
    val fieldList = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val previewLimit = maxHeight * .34f
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    listOf("Shortcuts", "Spacing & fields").forEachIndexed { index, title ->
                        val active = fields == (index == 1)
                        Box(Modifier.heightIn(min = 48.dp).softChoice(active, role = Role.RadioButton,
                            onClick = { fields = index == 1; picker = -1 }), contentAlignment = Alignment.Center) {
                            Text(title, style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                Button(enabled = prefs != saved, onClick = {
                    vm.update(vm.state.copy(dock = prefs))
                }) { Text("Apply layout") }
            }
            key(fields) {
                Column(Modifier.fillMaxWidth().heightIn(max = previewLimit)
                    .verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                    Text(if (prefs == saved) "Applied · " + saved.tabs.size + " icons" else "Preview · apply to save",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LayoutPreview(prefs, fields)
                }
            }
            LazyColumn(state = if (fields) fieldList else list, verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
                if (!fields) {
                    item {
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
                                    if (picker == index) AuviaSheet({ picker = -1 }) {
                                        SheetHeader({ picker = -1 }, "Close icon picker") {
                                            Text("Icon for " + tab.place.title)
                                        }
                                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                                            .selectableGroup().padding(bottom = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Mark.entries.chunked(3).forEach { row ->
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    row.forEach { mark ->
                                                        val selected = mark == tab.mark
                                                        val colors = MaterialTheme.colorScheme
                                                        Surface(Modifier.weight(1f), shape = RoundedCornerShape(20.dp),
                                                            color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh) {
                                                            Column(Modifier.selectable(selected, role = Role.RadioButton) {
                                                                picker = -1
                                                                change(prefs.edit(index, tab.copy(mark = mark)))
                                                            }.heightIn(min = 76.dp).padding(6.dp),
                                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                                                                Icon(mark.vector, null)
                                                                Text(mark.title, style = MaterialTheme.typography.labelMedium,
                                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                                            }
                                                        }
                                                    }
                                                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                                }
                                            }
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
                            LayoutSwitch("Show labels when they fit", prefs.labels, Modifier.testTag("dock-labels")) {
                                change(prefs.copy(labels = it))
                            }
                            LayoutSwitch("Highlight the active icon", prefs.capsule, Modifier.testTag("dock-capsule")) {
                                change(prefs.copy(capsule = it))
                            }
                            Adjust("Icon size", prefs.iconSize, 20..32, " dp") { change(prefs.copy(iconSize = it)) }
                        }
                    }
                    item {
                        AuviaPanel {
                            var choosing by remember { mutableStateOf(false) }
                            Box {
                                Row(Modifier.fillMaxWidth().softTap { choosing = true }.heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text("Default tab", Modifier.weight(1f))
                                    Text(prefs.start.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Icon(Icons.Rounded.UnfoldMore, null)
                                }
                                DropdownMenu(choosing, { choosing = false }, Modifier.heightIn(max = 320.dp)) {
                                    (listOf(Place.CHAT) + prefs.tabs.map { it.place }).distinct().forEach { place ->
                                        DropdownMenuItem(text = { Text(place.title) },
                                            leadingIcon = { Icon(place.mark.vector, null) },
                                            onClick = { change(prefs.copy(start = place)); choosing = false })
                                    }
                                }
                            }
                            LayoutSwitch("Haptic feedback on tabs", prefs.haptics) {
                                change(prefs.copy(haptics = it))
                            }
                            LayoutSwitch("Full screen in chat", prefs.fullChat,
                                detail = if (LocalLayoutDirection.current == LayoutDirection.Rtl)
                                    "Hide the tab bar. Swipe left for conversations or tap the gear."
                                else "Hide the tab bar. Swipe right for conversations or tap the gear.") {
                                change(prefs.copy(fullChat = it))
                            }
                        }
                    }
                } else item {
                    AuviaPanel {
                        Adjust("Side margins", prefs.margin, 8..28, " dp") { change(prefs.copy(margin = it)) }
                        Adjust("Section spacing", prefs.gap, 8..22, " dp") { change(prefs.copy(gap = it)) }
                        Adjust("Field corners", if (prefs.fieldRadius < 0) vm.state.appearance.corner / 2 else prefs.fieldRadius,
                            0..28, " dp") { change(prefs.copy(fieldRadius = it)) }
                        TextButton(enabled = prefs.fieldRadius >= 0, onClick = {
                            change(prefs.copy(fieldRadius = -1))
                        }) { Text("Use theme corners") }
                        Text("Use Appearance Studio for text size, panel padding and theme colors.")
                    }
                }
                item {
                    TextButton(onClick = { change(saved) }, enabled = saved != prefs) { Text("Discard changes") }
                    OutlinedButton(onClick = { change(DockPrefs()) }) { Text("Restore defaults") }
                }
            }
        }
    }
}

@Composable
internal fun LayoutSwitch(label: String, checked: Boolean, modifier: Modifier = Modifier,
                          detail: String? = null, change: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp)
        .semantics { contentDescription = label }
        .toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
internal fun fieldShape(prefs: DockPrefs = LocalDock.current) =
    if (prefs.fieldRadius < 0) MaterialTheme.shapes.small else RoundedCornerShape(prefs.fieldRadius.dp)
