package dev.auvia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun SearchPill(value: String, change: (String) -> Unit, hint: String,
                        modifier: Modifier = Modifier, autoFocus: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    LaunchedEffect(autoFocus) { if (autoFocus) focus.requestFocus() }
    BasicTextField(value, change,
        modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = hint }
            .clip(CircleShape).background(colors.surfaceContainerHighest),
        singleLine = true,
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { manager.clearFocus() }),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        decorationBox = { field ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, Modifier.size(21.dp), tint = colors.onSurfaceVariant)
                Box(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 10.dp)) {
                    if (value.isEmpty()) Text(hint, color = colors.onSurface.copy(alpha = .68f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (value.isNotEmpty()) IconButton(onClick = { change(""); focus.requestFocus() }) {
                    Icon(Icons.Rounded.Close, "Clear " + hint.replaceFirstChar { it.lowercase() })
                }
            }
        })
}
