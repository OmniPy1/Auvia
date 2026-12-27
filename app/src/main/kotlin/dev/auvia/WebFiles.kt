package dev.auvia

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.InputStream
import java.util.UUID

internal class WholeFile(
    val chatId: String, val host: String, val name: String, val size: Long?,
    val mime: String = "application/octet-stream", val open: () -> InputStream
) {
    val nonce = UUID.randomUUID().toString()
    val label get() = name + " · " + (size?.let { "$it bytes" } ?: "size unknown")
    fun multipart() = MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("file", name, object : RequestBody() {
            override fun contentType() = mime.toMediaType()
            override fun contentLength() = size ?: -1L
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                open().use { input ->
                    val buffer = ByteArray(65536)
                    var transferred = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        require(n > 0 && (size == null || n <= size - transferred))
                        sink.write(buffer,0,n)
                        transferred += n
                    }
                    require(transferred > 0 && (size == null || size == transferred))
                }
            }
        }).build()
}

internal fun indexedFile(raw: String): String {
    val result = JSONObject(raw)
    val data = result.getJSONObject("data")
    require(data.optString("status") == "completed" && data.isNull("error"))
    return result.getString("id").also { require(it.matches(Regex("[a-zA-Z0-9_-]{1,128}"))) }
}

internal fun safeFilename(raw: String) = raw.substringAfterLast('/').substringAfterLast('\\')
    .filter { it.isLetterOrDigit() || it in " _.-" }.trim().takeLast(160)
    .takeUnless { it.isNullOrBlank() || it.all { c -> c == '.' } } ?: "attachment.bin"

@Composable
internal fun webFilePicker(vm: AuviaModel): () -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    var target by remember { mutableStateOf<Pair<String,String>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val original = target
        target = null
        if (uri != null && original != null && !vm.busy && !vm.importing && uri.scheme == "content") {
            vm.importing = true
            vm.viewModelScope.launch {
                try {
                    val file = withContext(Dispatchers.IO) {
                        val fields = arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
                        val info = resolver.query(uri, fields, null, null, null)?.use {
                            check(it.moveToFirst())
                            val name = it.getString(it.getColumnIndexOrThrow(fields[0])) ?: "attachment.bin"
                            val ix = it.getColumnIndex(fields[1])
                            safeFilename(name) to if (ix < 0 || it.isNull(ix)) null else it.getLong(ix).takeIf { n -> n >= 0 }
                        } ?: error("Metadata unavailable")
                        val mime = resolver.getType(uri)?.takeIf { it.matches(Regex("[a-zA-Z0-9.+_-]{1,64}/[a-zA-Z0-9.+_-]{1,128}")) }
                            ?: "application/octet-stream"
                        WholeFile(original.first, original.second, info.first, info.second, mime) {
                            requireNotNull(resolver.openInputStream(uri))
                        }
                    }
                    check(vm.canAttach && vm.chat.id == file.chatId && file.host == vm.serverHost && !vm.busy)
                    vm.attachment = file
                    vm.notice = "File selected locally. Enter your question and review the upload."
                } catch (_: Exception) {
                    vm.notice = "File unavailable or chat changed. Choose it again."
                } finally { vm.importing = false }
            }
        }
    }
    return {
        target = vm.chat.id to vm.serverHost
        runCatching { picker.launch(arrayOf("*/*")) }.onFailure { vm.notice = "File picker unavailable." }
    }
}

@Composable
internal fun WebKey(vm: AuviaModel) {
    var key by remember(vm.origin) { mutableStateOf("") }
    Text("Open WebUI · API key required. Use your own trusted server. Cost and supported formats depend on its configuration. Files can be stored and indexed there.")
    if (vm.webReady) {
        OutlinedButton(enabled = !vm.busy && !vm.listing, onClick = { vm.bindWebKey("") }) { Text("Forget session key") }
    } else {
        OutlinedTextField(key, { key = it.take(512) }, Modifier.fillMaxWidth(), singleLine = true,
            shape = fieldShape(), label = { Text("Open WebUI key for this session") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation())
        OutlinedButton(enabled = !vm.busy && !vm.listing && validOrigin(vm.serverHost) && key.isNotBlank(),
            onClick = { vm.bindWebKey(key.trim()); key = "" }) { Text("Use key for " + vm.serverHost) }
    }
    Text("List models to check access. In a regular chat, use + and Upload whole file. Only approved sends leave the device.")
}
