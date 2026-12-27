package dev.auvia

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

private const val PHOTO_LIMIT = 8 * 1024 * 1024

internal fun profileBytes(stream: InputStream, limit: Int = PHOTO_LIMIT): ByteArray {
    require(limit in 1..(16 * 1024 * 1024))
    val buffer = ByteArray(8192)
    val data = ByteArrayOutputStream()
    while (true) {
        val n = stream.read(buffer)
        if (n < 0) break
        require(n > 0 && data.size() + n <= limit)
        data.write(buffer, 0, n)
    }
    require(data.size() > 0)
    return data.toByteArray()
}

internal fun profileSample(width: Int, height: Int): Int {
    require(width in 1..12000 && height in 1..12000 && width.toLong() * height <= 50000000L)
    var sample = 1
    while (maxOf(width, height) > 1024 * sample) sample *= 2
    return sample
}

// Decode a bounded thumbnail and re-encode only its pixels. Never retain the original URI.
private fun profilePhoto(bytes: ByteArray): Bitmap {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    require(options.outMimeType in listOf("image/jpeg", "image/png", "image/webp"))
    options.inSampleSize = profileSample(options.outWidth, options.outHeight)
    options.inJustDecodeBounds = false
    val raw = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
    return orientedImage(bytes, raw, square = true)
}

internal fun orientedImage(bytes: ByteArray, raw: Bitmap, square: Boolean): Bitmap {
    val orientation = runCatching {
        bytes.inputStream().use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(270f); postScale(-1f, 1f) }
            else -> Unit
        }
    }
    if (!square) return if (matrix.isIdentity) raw else Bitmap.createBitmap(raw,0,0,raw.width,raw.height,matrix,true)
    val edge = minOf(raw.width, raw.height)
    val crop = Bitmap.createBitmap(raw, (raw.width - edge) / 2, (raw.height - edge) / 2, edge, edge, matrix, true)
    return if (edge <= 240) crop else Bitmap.createScaledBitmap(crop, 240, 240, true)
}

internal class LocalProfile(private val app: Application, private val scope: CoroutineScope) {
    private val vault = SealedRecord(app, "profile_v1", "auvia.profile.v1")
    var name by mutableStateOf("")
        private set
    var photo by mutableStateOf<Bitmap?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set
    var ready by mutableStateOf(false)
        private set
    val editingDraft = mutableStateOf(false)
    var draftName by mutableStateOf("")
    var draftPhoto by mutableStateOf<Bitmap?>(null)

    private fun perform(message: String, task: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                task()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = message
            } finally {
                busy = false
            }
        }
    }

    fun load() = perform("Could not open the local profile. Unlock the device and retry.") {
        val record = vault.read()
        if (record != null) {
            val json = JSONObject(record)
            require(json.getInt("version") == 1)
            val encoded = json.getString("photo")
            val thumbnail = if (encoded.isEmpty()) null else withContext(Dispatchers.IO) {
                require(encoded.length <= 400000)
                profilePhoto(Base64.decode(encoded, Base64.NO_WRAP))
            }
            name = json.getString("name").also { require(it.length <= 48) }
            photo = thumbnail
        }
        ready = true
    }

    init { load() }

    fun resetDraft() {
        draftName = name
        draftPhoto = photo
        if (ready) error = ""
    }

    fun choose(uri: Uri) = perform("Choose a readable JPEG, PNG or WebP under 8 MiB and 50 megapixels.") {
        require(uri.scheme == "content")
        draftPhoto = withContext(Dispatchers.IO) {
            val bytes = requireNotNull(app.contentResolver.openInputStream(uri)).use { profileBytes(it) }
            profilePhoto(bytes)
        }
    }

    fun save(done: () -> Unit) = perform("Could not save. Check device storage and try again.") {
        require(ready)
        val label = draftName.trim()
        require(label.length <= 48 && label.none { it.isISOControl() })
        val image = draftPhoto
        val record = withContext(Dispatchers.IO) {
            val pixels = if (image == null) "" else {
                val output = ByteArrayOutputStream()
                check(image.compress(Bitmap.CompressFormat.PNG, 100, output))
                Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP).also { require(it.length <= 400000) }
            }
            JSONObject().put("version", 1).put("name", label).put("photo", pixels).toString()
        }
        vault.write(record)
        name = label
        photo = image
        resetDraft()
        done()
    }
}

@Composable
private fun ProfilePortrait(photo: Bitmap?, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = .16f)),
        contentAlignment = Alignment.Center) {
        if (photo == null) Icon(Icons.Rounded.Person, null, Modifier.fillMaxSize(.62f), tint = MaterialTheme.colorScheme.primary)
        else Image(photo.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
internal fun ProfileMenu(vm: AuviaModel, go: (Place) -> Unit) {
    val profile = vm.profile
    var show by rememberSaveable { mutableStateOf(false) }
    var editing by profile.editingDraft
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && show && editing) profile.choose(uri)
    }
    IconButton(onClick = { show = true }, modifier = Modifier.semantics { contentDescription = "Open profile" }) {
        ProfilePortrait(profile.photo, 32.dp)
    }
    if (!show) return

    fun close() {
        if (editing && profile.busy) return
        profile.resetDraft()
        editing = false
        show = false
    }
    Dialog(onDismissRequest = { close() },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (editing) "Edit profile" else "On this device", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { close() }, enabled = !editing || !profile.busy) {
                        Icon(Icons.Rounded.Close, "Close profile")
                    }
                }
                if (profile.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (profile.error.isNotEmpty()) Text(profile.error, color = MaterialTheme.colorScheme.error)
                if (editing) {
                    Box(Modifier.align(Alignment.CenterHorizontally)) { ProfilePortrait(profile.draftPhoto, 100.dp) }
                    OutlinedTextField(profile.draftName, { if (it.length <= 48 && it.none { c -> c.isISOControl() }) profile.draftName = it },
                        Modifier.fillMaxWidth(), shape = fieldShape(), enabled = !profile.busy,
                        singleLine = true, label = { Text("Display name") })
                    Text("Only a cropped copy and your display name are saved locally. These stay out of model requests and text exports.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled = !profile.busy, onClick = {
                        runCatching { picker.launch(arrayOf("image/jpeg","image/png","image/webp")) }
                            .onFailure { vm.notice = "No image picker was available." }
                    }) { Text("Choose photo") }
                    if (profile.draftPhoto != null) TextButton(enabled = !profile.busy,
                        onClick = { profile.draftPhoto = null }) { Text("Remove photo") }
                    Button(onClick = { profile.save { editing = false } }, enabled = !profile.busy,
                        modifier = Modifier.fillMaxWidth()) { Text("Save profile") }
                    TextButton(enabled = !profile.busy, onClick = { profile.resetDraft(); editing = false }) { Text("Cancel") }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ProfilePortrait(profile.photo, 56.dp)
                        Text(profile.name.ifBlank { "Personal profile" }, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    }
                    if (profile.ready) OutlinedButton(onClick = { profile.resetDraft(); editing = true }) { Text("Edit profile") }
                    else if (!profile.busy) TextButton(onClick = profile::load) { Text("Retry") }
                    listOf(Place.MEMORY, Place.IDENTITY, Place.VOICE, Place.GITHUB, Place.STUDIO).forEach { place ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .1f))
                        Row(Modifier.fillMaxWidth().clickable { close(); go(place) }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(place.mark.vector, null, tint = MaterialTheme.colorScheme.primary)
                            Text(when (place) {
                                Place.IDENTITY -> "Assistant · " + (vm.state.persona?.name ?: "Auvia")
                                Place.GITHUB -> "GitHub accounts"
                                Place.STUDIO -> "Settings"
                                else -> place.title
                            }, Modifier.weight(1f))
                            Icon(Icons.Rounded.ChevronRight, null)
                        }
                    }
                }
            }
        }
    }
}
