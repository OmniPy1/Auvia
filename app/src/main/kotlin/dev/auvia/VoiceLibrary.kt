package dev.auvia

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import java.util.Locale

internal data class LibraryVoice(
    val id: String, val name: String, val detail: String, val language: String,
    val category: String, val installed: Boolean, val languages: List<String> = listOf(language)
)

internal fun voiceLibrary(available: List<Speaker>, installed: Set<SpeechPack>): List<LibraryVoice> =
    SpeechPack.entries.reversed().flatMap { pack ->
        NeuralVoice.ids.map { id ->
            LibraryVoice(pack.prefix + id, "${pack.title} $id",
                if (id.startsWith("F")) "Female style · ${pack.languages.size} languages · Neural"
                else "Male style · ${pack.languages.size} languages · Neural", "en", pack.title, pack in installed,
                pack.languages)
        }
    } + listOf(LibraryVoice("", "Automatic", "Device language", "", "Android", true)) +
        available.map { speaker ->
            LibraryVoice(speaker.id, speaker.id,
                speaker.locale.displayName + " · Android offline voice", speaker.locale.language, "Android", true)
        }

internal fun matchingVoices(
    entries: List<LibraryVoice>, query: String, filter: String, prefs: VoicePrefs,
    language: String = ""
): List<LibraryVoice> {
    val filtered = entries.filter { entry ->
        (language.isEmpty() || language in entry.languages) &&
            query.trim().split(Regex("\\s+")).filter(String::isNotBlank).all { term ->
                "${entry.name} ${entry.detail} ${entry.category}".contains(term, ignoreCase = true)
            } && when (filter) {
                "Installed" -> entry.installed
                "Favorites" -> entry.id in prefs.favoriteSpeakers
                "Recent" -> entry.id in prefs.recentSpeakers
                "Available to download" -> !entry.installed
                "Supertonic 2", "Supertonic 3" -> entry.category == filter
                "Neural packs" -> entry.category != "Android"
                "Android" -> entry.category == "Android"
                else -> true
            }
    }
    return if (filter == "Recent") filtered.sortedBy { prefs.recentSpeakers.indexOf(it.id) } else filtered
}

@Composable
internal fun VoiceLibrarySheet(
    vm: AuviaModel, output: VoicePrefs, close: () -> Unit, choose: (VoicePrefs) -> Unit
) {
    val voice = vm.voice
    val prefs = vm.state.voice
    val entries = voiceLibrary(voice.speakers, voice.installedPacks)
    val languages = listOf("") + entries.flatMap { it.languages }.filter(String::isNotBlank).distinct().sorted()
    val filters = listOf("All", "Installed", "Available to download", "Favorites", "Recent", "Neural packs", "Supertonic 2", "Supertonic 3", "Android")
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var language by remember { mutableStateOf("") }
    var page by remember(query, filter, language) { mutableIntStateOf(0) }
    var filterOpen by remember { mutableStateOf(false) }
    var languageOpen by remember { mutableStateOf(false) }
    val matches = matchingVoices(entries, query, filter, prefs, language)
    val currentPage = page.coerceAtMost((matches.size - 1).coerceAtLeast(0) / 8)
    fun dismiss() {
        if (voice.previewing) voice.stop()
        close()
    }
    DisposableEffect(Unit) { onDispose { if (voice.previewing) voice.stop() } }
    ActionSheet(onDismissRequest = ::dismiss, scrollBody = true,
        title = { Text("Voice library") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it.take(128) }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("Search voices") })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Box {
                        TextButton(onClick = { filterOpen = true }) { Text(filter + " ▾") }
                        DropdownMenu(filterOpen, { filterOpen = false }) {
                            filters.forEach { option ->
                                DropdownMenuItem(text = { Text(option) }, onClick = {
                                    filter = option
                                    filterOpen = false
                                })
                            }
                        }
                    }
                    Box {
                        TextButton(onClick = { languageOpen = true }) {
                            Text(if (language.isEmpty()) "Any language ▾" else Locale.forLanguageTag(language).displayLanguage)
                        }
                        DropdownMenu(languageOpen, { languageOpen = false }, modifier = Modifier.heightIn(max = 300.dp)) {
                            languages.forEach { option ->
                                DropdownMenuItem(text = { Text(if (option.isEmpty()) "Any language" else Locale.forLanguageTag(option).displayLanguage) },
                                    onClick = { language = option; languageOpen = false })
                            }
                        }
                    }
                }
                if (voice.previewing && prefs.showVisual) {
                    val live = voice.speaking || voice.paused
                    VoiceGraphic(output.copy(look = prefs.look, showVisual = prefs.showVisual),
                        if (live) VoicePhase.SPEAK else VoicePhase.THINK, level = voice.level,
                        beat = voice.speechBeat, trace = voice.trace, height = 62.dp, paused = voice.paused)
                }
                if (matches.isEmpty()) Text("No voices match. Try another filter.")
                matches.drop(currentPage * 8).take(8).forEach { item ->
                    key(item.category, item.id) {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, style = MaterialTheme.typography.titleSmall)
                                        Text(item.detail, style = MaterialTheme.typography.bodySmall)
                                        if (!item.installed) SpeechPack.fromId(item.id)?.let { pack ->
                                            Text("Pack · ${pack.megabytes} MB · Get from Voices", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    if (item.id.isNotEmpty()) IconButton(onClick = {
                                        val now = vm.state
                                        vm.update(now.copy(voice = now.voice.toggleFavoriteSpeaker(item.id)))
                                    }) {
                                        val favorite = item.id in prefs.favoriteSpeakers
                                        Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            if (favorite) "Remove favorite ${item.name}" else "Favorite ${item.name}")
                                    }
                                }
                                val selectedOutput = output.previewOutput(item.id).let { selected ->
                                    val pack = SpeechPack.fromId(item.id)
                                    if (pack != null && language in pack.languages) selected.copy(neuralLanguage = language)
                                    else selected
                                }
                                val isSelected = item.id == output.voiceName && selectedOutput.neuralLanguage == output.neuralLanguage
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(enabled = item.installed && vm.foreground && !voice.capturing && !voice.sessionVisible,
                                        onClick = {
                                            voice.preview(voicePreview(selectedOutput), selectedOutput)
                                        }) {
                                        Text("Preview")
                                    }
                                    TextButton(enabled = item.installed && !isSelected, onClick = {
                                        dismiss()
                                        choose(selectedOutput)
                                    }) { Text(if (isSelected) "Selected" else "Use voice") }
                                }
                            }
                        }
                    }
                }
                if (matches.size > 8) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = currentPage > 0, onClick = { page = currentPage - 1 }) { Text("Previous") }
                    Text("${currentPage * 8 + 1}–${minOf(matches.size, currentPage * 8 + 8)} of ${matches.size}",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(enabled = (currentPage + 1) * 8 < matches.size, onClick = { page = currentPage + 1 }) { Text("Next") }
                }
                if (voice.status.isNotBlank()) Text(voice.status, style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton(onClick = ::dismiss) { Text("Done") } },
        dismissButton = { if (voice.previewing) TextButton(onClick = voice::stop) { Text("Stop preview") } })
}

@Composable
internal fun AdditionalSpeechEngines(vm: AuviaModel) {
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("More on-device voice engines", style = MaterialTheme.typography.titleMedium)
            Text("Use compatible Android speech engines installed on your phone. They have separate model downloads and settings.")
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Hide options" else "Explore Kokoro, Pocket TTS and Piper")
            }
            if (expanded) {
                Text("Kokoro, Pocket TTS, Piper and other local models are available through compatible external Android speech engines. These engines are not bundled with Auvia. Install the engine separately, set it as Android's preferred speech engine and refresh Auvia's library. Auvia offers only voices reported as installed and offline; the external engine controls its own privacy.")
                OutlinedButton(onClick = {
                    runCatching { openOnline { uri.openUri("https://k2-fsa.github.io/sherpa/onnx/tts/apk-engine.html") } }
                        .onFailure { vm.notice = if (networkPolicy.offline) OFFLINE_NOTICE else "Could not open the project page." }
                }) { Text("Official Sherpa Kokoro and Piper engines") }
                OutlinedButton(onClick = {
                    runCatching { openOnline { uri.openUri("https://github.com/HayaiApp/HayaiTTS/releases") } }
                        .onFailure { vm.notice = if (networkPolicy.offline) OFFLINE_NOTICE else "Could not open the project page." }
                }) { Text("HayaiTTS releases") }
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                        .recoverCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                        .onFailure { vm.notice = "Find Text-to-speech output in Android settings." }
                }) { Text("Android speech settings") }
            }
        }
    }
}
