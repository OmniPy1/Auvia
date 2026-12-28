package dev.auvia

import android.graphics.BitmapFactory
import java.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import android.content.Intent
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal fun imageRequest(model: String, prompt: String): String {
    require(model.length in 1..128 && model.none { it.isISOControl() || it.isWhitespace() })
    require(!model.contains("://") && !model.contains("..") && Regex("[a-zA-Z0-9._:/~-]+").matches(model))
    require(prompt.length in 1..1000 && prompt.none { it.isISOControl() && it != '\n' })
    return JSONObject()
        .put("model", model)
        .put("prompt", prompt)
        .put("n", 1)
        .put("size", "1024x1024")
        .put("output_format", "png")
        .toString()
}

internal fun imagePng(raw: String): ByteArray {
    require(raw.length <= 8_000_000)
    val row = JSONObject(raw).getJSONArray("data").getJSONObject(0)
    require(!row.has("url"))
    val type = row.optString("media_type")
    require(type.isBlank() || type == "image/png")
    val encoded = row.getString("b64_json")
    require(encoded.length in 32..8_000_000)
    val bytes = Base64.getDecoder().decode(encoded)
    require(bytes.size in 32..4_000_000)
    require(bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte())
    return bytes
}

private val pictureClient = OkHttpClient.Builder()
    .callTimeout(90, TimeUnit.SECONDS)
    .retryOnConnectionFailure(false)
    .addNetworkInterceptor { chain ->
        val used = requireNotNull(chain.request().tag(java.util.concurrent.atomic.AtomicBoolean::class.java))
        check(used.compareAndSet(false, true))
        chain.proceed(chain.request())
    }
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

internal fun fetchImage(token: String, model: String, prompt: String): ByteArray {
    require(validProviderKey(token))
    val payload = imageRequest(model, prompt)
    val request = Request.Builder()
        .url("https://api.openai.com/v1/images/generations")
        .tag(java.util.concurrent.atomic.AtomicBoolean::class.java, java.util.concurrent.atomic.AtomicBoolean())
        .header("Authorization", "Bearer $token")
        .header("Accept", "application/json")
        .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android)")
        .post(payload.toRequestBody("application/json".toMediaType()))
        .build()
    return pictureClient.newCall(request).execute().use { response ->
        check(response.isSuccessful)
        val text = response.peekBody(8_000_001).string()
        imagePng(text)
    }
}

internal data class PictureJob(val model: String, val prompt: String, val path: String = "", val status: String = "Review before creating.")

@Composable
internal fun PictureSheet(vm: AuviaModel, close: () -> Unit) {
    val context = LocalContext.current
    var model by rememberSaveable { mutableStateOf("gpt-image-1.5") }
    var prompt by rememberSaveable { mutableStateOf(vm.pictureSeed.ifBlank { vm.draft.take(1000) }) }
    LaunchedEffect(vm.pictureSeed) {
        if (vm.pictureSeed.isNotBlank()) prompt = vm.pictureSeed
    }
    val job = vm.picture
    AuviaSheet(close, allowClose = !vm.pictureBusy) {
        SheetHeader(close, enabled = !vm.pictureBusy) { Text("Create an image") }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
            Text("OpenAI receives your prompt and API key at api.openai.com/v1/images/generations. One square PNG. Charges may apply.")
            OutlinedTextField(model, { model = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true,
                shape = fieldShape(), label = { Text("Image model id") }, placeholder = { Text("gpt-image-1.5") },
                enabled = !vm.pictureBusy && job == null)
            OutlinedTextField(prompt, { prompt = it.take(1000) }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 6,
                shape = fieldShape(), label = { Text("Prompt") }, enabled = !vm.pictureBusy && job == null)
            if (job == null) {
                Button(enabled = !vm.pictureBusy && vm.imageReady, onClick = { vm.reviewPicture(model, prompt) }) { Text("Review") }
                if (!vm.imageReady) Text("Select OpenAI, save a key and allow charges in Models.")
            } else {
                Text(job.model, color = MaterialTheme.colorScheme.primary)
                Text(job.prompt)
                Text(job.status)
                if (job.path.isBlank()) {
                    Button(enabled = !vm.pictureBusy, onClick = vm::makePicture) { Text("Create and charge the key") }
                    TextButton(enabled = !vm.pictureBusy, onClick = { vm.picture = null }) { Text("Back") }
                } else {
                    val bitmap = BitmapFactory.decodeFile(job.path)
                    if (bitmap != null) {
                        Image(bitmap.asImageBitmap(), "Generated image",
                            Modifier.fillMaxWidth().heightIn(max = 360.dp), contentScale = ContentScale.Fit)
                    }
                    TextButton(onClick = {
                        val file = File(job.path)
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".capture", file)
                        val send = Intent(Intent.ACTION_SEND).setType("image/png")
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { context.startActivity(Intent.createChooser(send, "Share image")) }
                            .onFailure { vm.notice = "No app can share this image." }
                    }) { Text("Share image") }
                }
            }
        }
    }
}
