package dev.auvia

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal data class InstallIdentity(val packageName: String, val versionCode: Long, val certSha256: String)

internal fun updateDecision(installed: InstallIdentity, file: InstallIdentity): String? = when {
    file.packageName != installed.packageName -> "This file is a different app. It was not installed."
    !file.certSha256.equals(installed.certSha256, true) -> "The signature does not match this install. Chats were not touched."
    file.versionCode <= installed.versionCode -> "This build is not newer than the one already installed."
    else -> null
}

internal fun updateHostAllowed(url: String): Boolean {
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
    if (uri.scheme != "https") return false
    val host = uri.host?.lowercase() ?: return false
    return host == "github.com" || host == "api.github.com" || host.endsWith(".githubusercontent.com")
}

internal fun nextUpdateUrl(current: String, location: String?): String? {
    if (location.isNullOrBlank()) return null
    val next = when {
        location.startsWith("https://") -> location
        location.startsWith("/") -> {
            val host = java.net.URI(current).host ?: return null
            "https://$host$location"
        }
        else -> return null
    }
    return next.takeIf { updateHostAllowed(it) }
}

internal fun releaseApkUrl(raw: String): String? {
    val rows = JSONArray(raw)
    require(rows.length() <= 20)
    for (i in 0 until rows.length()) {
        val assets = rows.getJSONObject(i).optJSONArray("assets") ?: continue
        for (j in 0 until assets.length()) {
            val item = assets.getJSONObject(j)
            val name = item.optString("name")
            val url = item.optString("browser_download_url")
            if (name.endsWith(".apk", true) && name.length <= 180 && updateHostAllowed(url)) return url
        }
    }
    return null
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) return
        val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
        if (confirm == null) return
        val target = confirm.component?.packageName ?: confirm.`package` ?: return
        val allowed = target == "android" || target.contains("packageinstaller") || target.contains("permissioncontroller")
        if (!allowed) return
        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(confirm)
    }
}

private const val UPDATE_LIMIT = 180L * 1024 * 1024
private fun updateClient() = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false).callTimeout(90, TimeUnit.SECONDS).build()

internal fun readIdentity(context: Context, archive: String? = null): InstallIdentity? {
    val manager = context.packageManager
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
    val info = if (archive == null) manager.getPackageInfo(context.packageName, flags)
        else manager.getPackageArchiveInfo(archive, flags) ?: return null
    val certs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners
        else @Suppress("DEPRECATION") info.signatures
    val cert = certs?.firstOrNull()?.toByteArray() ?: return null
    val sha = MessageDigest.getInstance("SHA-256").digest(cert).joinToString("") { "%02x".format(it) }
    val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    val name = info.packageName ?: return null
    return InstallIdentity(name, code, sha)
}

private fun copyLimited(input: java.io.InputStream, dest: File) {
    dest.outputStream().use { out ->
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > UPDATE_LIMIT) error("The file is larger than 180 MB. It was not installed.")
            out.write(buffer, 0, count)
        }
    }
}

private fun downloadUpdate(url: String, dest: File) {
    var current = url
    repeat(4) {
        if (!updateHostAllowed(current)) error("The download address was not accepted.")
        val response = updateClient().newCall(Request.Builder().url(current)
            .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android)")
            .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
            .build()).execute()
        response.use {
            if (it.code in 300..399) {
                current = nextUpdateUrl(current, it.header("Location")) ?: error("The download redirect was not accepted.")
                return@use
            }
            if (!it.isSuccessful) error("No update file was downloaded.")
            val body = it.body ?: error("No update file was downloaded.")
            copyLimited(body.byteStream(), dest)
            return
        }
    }
    error("The download did not finish.")
}

private fun commitUpdate(context: Context, file: File) {
    val installed = readIdentity(context) ?: error("This install could not be read. Nothing was changed.")
    val incoming = readIdentity(context, file.path) ?: error("This file is not an installable app.")
    updateDecision(installed, incoming)?.let { error(it) }
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
    val sessionId = installer.createSession(params)
    installer.openSession(sessionId).use { session ->
        file.inputStream().use { input ->
            session.openWrite("auvia.apk", 0, file.length()).use { out ->
                input.copyTo(out)
                session.fsync(out)
            }
        }
        val callback = Intent(context, UpdateReceiver::class.java).setPackage(context.packageName)
        val pending = PendingIntent.getBroadcast(context, sessionId, callback,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        session.commit(pending.intentSender)
    }
}

internal fun installFromGitHub(context: Context) {
    val request = Request.Builder().url("https://api.github.com/repos/OmniPy1/Auvia/releases?per_page=5")
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android)")
        .header("X-GitHub-Api-Version", "2026-03-10").build()
    val raw = updateClient().newCall(request).execute().use {
        if (it.code == 404) error("No public release list was found. This repository is private, so choose an update file instead.")
        if (!it.isSuccessful) error("The release list could not be read. Choose an update file instead.")
        val bytes = it.peekBody(1024 * 1024 + 1).bytes()
        check(bytes.size <= 1024 * 1024)
        String(bytes, Charsets.UTF_8)
    }
    val url = releaseApkUrl(raw) ?: error("The latest public releases do not include an APK. Choose an update file instead.")
    val dest = File(context.cacheDir, "update.apk")
    try {
        downloadUpdate(url, dest)
        commitUpdate(context, dest)
    } finally { dest.delete() }
}

internal fun installLocal(context: Context, uri: Uri) {
    val dest = File(context.cacheDir, "update.apk")
    try {
        context.contentResolver.openInputStream(uri).use { input ->
            copyLimited(requireNotNull(input), dest)
        }
        commitUpdate(context, dest)
    } finally { dest.delete() }
}

@Composable
internal fun UpdateActions() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    fun allowed(): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.packageName)))
            }
            message = "Allow Auvia to install unknown apps, then try again. Nothing was changed."
            return false
        }
        return true
    }
    fun start(block: () -> Unit) {
        if (working || !allowed()) return
        working = true
        message = ""
        scope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
                message = "Confirm the Android prompt. This updates the same app and keeps chats."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = error.message?.takeIf { it.isNotBlank() && it.length < 200 }
                    ?: "The update was not installed. This app was left as it is."
            } finally { working = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) start { installLocal(context.applicationContext, uri) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("An update must be a newer build with this install’s signature. Chats and settings stay. There is no Auvia update server. Check for update only sees a public release list, so a private build needs a file you choose.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .76f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !working, onClick = {
                if (allowed()) picker.launch(arrayOf("application/vnd.android.package-archive"))
            }) { Text("Choose file") }
            TextButton(enabled = !working, onClick = { start { installFromGitHub(context.applicationContext) } }) {
                Text(if (working) "Checking…" else "Check for update")
            }
        }
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
    }
}
