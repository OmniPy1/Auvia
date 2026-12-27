package dev.auvia

import com.google.mlkit.genai.prompt.*
import com.google.mlkit.genai.common.FeatureStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class Engines {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(90, TimeUnit.SECONDS).build()
    private val nano by lazy { Generation.getClient() }

    suspend fun availability(): String = when (nano.checkStatus()) {
        FeatureStatus.AVAILABLE -> "Ready"
        FeatureStatus.DOWNLOADABLE -> "Download available"
        FeatureStatus.DOWNLOADING -> "Downloading"
        else -> "Unavailable on this device"
    }

    suspend fun install() {
        check(nano.checkStatus() == FeatureStatus.DOWNLOADABLE)
        nano.download().collect { }
    }

    suspend fun infer(request: Request, localOnly: Boolean, consent: Request?): String {
        require(request.authorized(localOnly, consent))
        if (request.route == Route.DEVICE) {
            check(nano.checkStatus() == FeatureStatus.AVAILABLE) { "Gemini Nano isn’t ready on this device." }
            return nano.generateContent(request.prompt).candidates.firstOrNull()?.text
                ?.takeIf { it.isNotBlank() } ?: error("The model returned no text.")
        }
        return withContext(Dispatchers.IO) {
            val payload = JSONObject().put("model", request.model).put("stream", false)
                .put("messages", JSONArray().put(JSONObject().put("role","user").put("content",request.prompt)))
            val call = okhttp3.Request.Builder().url(request.origin + "/api/chat")
                .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
            http.newCall(call).execute().use { response ->
                check(response.isSuccessful) { "Server returned HTTP " + response.code }
                val data = response.peekBody(524289).bytes()
                check(data.size <= 524288)
                parseReply(data.toString(Charsets.UTF_8))
            }
        }
    }

    fun stop() = http.dispatcher.cancelAll()
}

fun parseReply(raw: String): String {
    val response = JSONObject(raw)
    require(response.optBoolean("done") && !response.has("error"))
    val message = response.getJSONObject("message")
    require(message.getString("role") == "assistant")
    return message.getString("content").also { require(it.isNotBlank() && it.length <= 64000) }
}
