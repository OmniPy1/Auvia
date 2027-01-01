package dev.auvia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun WorkspaceHeader(vm: AuviaModel, page: Place, compact: Boolean, back: () -> Unit,
                             library: (Boolean) -> Unit, open: (Place) -> Unit, find: () -> Unit,
                             jump: (Int) -> Unit) {
    val chat = page == Place.CHAT
    val ready = vm.loaded && !vm.busy && !vm.importing
    val colors = MaterialTheme.colorScheme
    val fill = colors.surfaceContainerHigh
    val current = vm.chat
    val active = chat && current.turns.isNotEmpty()
    var menu by remember(page, current.id) { mutableStateOf(false) }
    var outline by remember(page, current.id) { mutableStateOf(false) }
    @Composable fun button(icon: ImageVector, label: String, enabled: Boolean = true, action: () -> Unit) {
        Box(Modifier.size(48.dp).softTap(enabled) { action() }, contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = colors.onSurface.copy(alpha = if (enabled) 1f else .42f))
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = if (compact) 2.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clip(CircleShape).background(fill)) {
            if (chat) button(Icons.Rounded.Menu, "Conversations", ready) { library(false) }
            else button(Icons.Rounded.ArrowBack, "Back") { back() }
        }
        val title = when {
            page == Place.STUDIO -> "Settings"
            page == Place.VOICE -> "Voice and dictation"
            !chat -> page.title
            vm.temporary -> "Temporary"
            active -> current.label
            else -> ""
        }
        if (title.isEmpty()) Spacer(Modifier.weight(1f))
        else Text(title, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (chat && !vm.livePanel && !vm.voice.sessionVisible && android.os.Build.VERSION.SDK_INT >= 34) {
                val focus = androidx.compose.ui.platform.LocalFocusManager.current
                Box(Modifier.heightIn(min = 48.dp).softTap(enabled = ready) {
                    focus.clearFocus()
                    vm.openLive(LiveSource.VOICE)
                }, contentAlignment = Alignment.Center) {
                    Text("Live", Modifier.background(colors.primaryContainer, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 8.dp), maxLines = 1,
                        color = colors.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
            if (chat) Box(Modifier.background(fill, CircleShape)) {
                if (active) button(Icons.Rounded.MoreVert, "Conversation menu") { menu = true }
                else button(Icons.Rounded.Search, "Search conversations", ready) { library(true) }
                DropdownMenu(menu, { menu = false }, shape = MaterialTheme.shapes.large) {
                    if (!vm.temporary) DropdownMenuItem(text = { Text(if (current.pinned) "Unpin" else "Pin") },
                        leadingIcon = { Icon(Icons.Rounded.PushPin, null) }, enabled = ready,
                        onClick = {
                            vm.update(vm.state.copy(chats = vm.state.chats.map {
                                if (it.id == current.id) it.copy(pinned = !it.pinned) else it
                            }))
                            menu = false
                        })
                    DropdownMenuItem(text = { Text("Conversation outline") },
                        leadingIcon = { Icon(Icons.Rounded.List, null) }, onClick = { menu = false; outline = true })
                    DropdownMenuItem(text = { Text("Find in chat") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) }, onClick = { menu = false; find() })
                    DropdownMenuItem(text = { Text("Search conversations") }, enabled = ready,
                        leadingIcon = { Icon(Icons.Rounded.History, null) }, onClick = { menu = false; library(true) })
                    if (!vm.temporary) DropdownMenuItem(text = { Text("Start new chat") }, enabled = ready,
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; vm.open(); jump(0) })
                }
            }
            if (!chat && vm.busy) button(Icons.Rounded.Stop, "Stop request") { vm.stop() }
            if (page != Place.STUDIO) Box(Modifier.background(fill, CircleShape)) {
                button(Icons.Rounded.Settings, "All tools and settings", vm.loaded) { open(Place.STUDIO) }
            }
            if (chat || page == Place.STUDIO) Box(Modifier.background(fill, CircleShape)) {
                ProfileMenu(vm, open)
            }
        }
    }
    if (outline) AuviaSheet({ outline = false }) {
        SheetHeader({ outline = false }) { Text("Conversation outline") }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth()) {
            items(current.turns.size) { i ->
                val question = current.turns[i].question
                Text((i + 1).toString() + ".  " + question,
                    Modifier.fillMaxWidth().softTap {
                        outline = false
                        jump(current.turns.size - i)
                    }.padding(16.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
