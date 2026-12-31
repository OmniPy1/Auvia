package dev.auvia

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Never saved to disk or state bundles. Shared data is untrusted and cannot execute a request. */
internal sealed interface AndroidShare {
    data class Text(val value: String) : AndroidShare
    data class Image(val uri: Uri) : AndroidShare
}

internal fun reviewedShareText(value: CharSequence?): String? =
    value?.takeIf { it.length in 1..12000 }?.toString()?.trim()
        ?.takeIf { it.isNotBlank() && it.none { ch -> ch.isISOControl() && ch !in "\n\r\t" } }

internal fun sharedDraft(target: ScanTarget, current: Conversation, text: String): String? =
    reviewedShareText(text)?.let { target.combine(current, it) }

/** Accept only one supported share. Never follow arbitrary file, HTTP, or nested intent URIs. */
@Suppress("DEPRECATION")
internal fun decodeAndroidShare(intent: Intent): AndroidShare? = runCatching {
    if (intent.action != Intent.ACTION_SEND || intent.data != null) return@runCatching null
    val clip = intent.clipData
    if (clip != null && clip.itemCount != 1) return@runCatching null
    val item = clip?.getItemAt(0)
    if (item?.intent != null) return@runCatching null
    when (intent.type?.lowercase(java.util.Locale.ROOT)) {
        "text/plain" -> {
            if (item?.uri != null || intent.hasExtra(Intent.EXTRA_STREAM)) return@runCatching null
            reviewedShareText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: item?.text)?.let { AndroidShare.Text(it) }
        }
        "image/*", "image/jpeg", "image/jpg", "image/png", "image/webp" -> {
            val extra = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            val uri = extra ?: item?.uri ?: return@runCatching null
            if (item?.uri != null && item.uri != uri) return@runCatching null
            if (uri.scheme != "content" || uri.authority.isNullOrBlank() ||
                uri.toString().length > 2048 || intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) null
            else AndroidShare.Image(uri)
        }
        else -> null
    }
}.getOrNull()

@Composable
internal fun AndroidShareReview(vm: AuviaModel, scans: ScanActions) {
    val share = vm.androidShare ?: return
    if (vm.scans.review != null || vm.importing || vm.busy || !vm.loaded || !vm.foreground) return
    val target = remember(share) { ScanTarget(vm.chat.id, vm.draft) }
    val usable = target.matches(vm.chat) && vm.androidShare === share && vm.foreground &&
        !vm.busy && !vm.importing && vm.attachment == null
    var text by remember(share) { mutableStateOf((share as? AndroidShare.Text)?.value.orEmpty()) }
    val combined = sharedDraft(target, vm.chat, text)
    fun close() { if (vm.androidShare === share) vm.androidShare = null }
    ActionSheet(onDismissRequest = ::close, scrollBody = true, title = {
        Text(if (share is AndroidShare.Image) "Review shared image" else "Review shared text")
    }, text = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Shared from another Android app. Nothing is sent or added automatically.")
            if (share is AndroidShare.Text) {
                OutlinedTextField(text, { if (it.length <= 12000) text = it },
                    Modifier.fillMaxWidth(), label = { Text("Shared text") }, maxLines = 10)
                if (combined == null) Text("The reviewed text and existing draft must fit in 12,000 characters.")
            } else Text("Open the image in Auvia’s screenshot review. You can crop it, extract text when permitted, or explicitly approve a supported AI description.")
            if (!target.matches(vm.chat)) Text("The conversation or draft changed. Discard and share again.")
            if (vm.attachment != null) Text("Remove the current attachment before adding shared content.")
        }
    }, confirmButton = {
        when (share) {
            is AndroidShare.Text -> Button(enabled = usable && combined != null, onClick = {
                val next = sharedDraft(target, vm.chat, text)
                if (usable && next != null) {
                    vm.draft = next
                    vm.flush()
                    close()
                }
            }) { Text("Add to draft") }
            is AndroidShare.Image -> Button(enabled = usable, onClick = {
                if (usable) {
                    close()
                    scans.sharedImage(share.uri)
                }
            }) { Text("Open image review") }
        }
    }, dismissButton = { TextButton(onClick = ::close) { Text("Discard") } })
}
