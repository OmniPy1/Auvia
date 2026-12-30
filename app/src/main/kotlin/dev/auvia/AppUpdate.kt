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
    if (uri.scheme != "https" || uri.userInfo != null || uri.fragment != null ||
        (uri.port != -1 && uri.port != 443)) return false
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

private const val PERSONAL_RELEASES = "https://api.github.com/repos/OmniPy1/Auvia/releases"
private val personalReleaseTag = Regex("personal-v[0-9]+\\.[0-9]+\\.[0-9]+")
private val personalAssetPath = Regex("/repos/OmniPy1/Auvia/releases/assets/[1-9][0-9]*")

internal fun privateUpdateAssetUrl(raw: String): String? {
    val rows = JSONArray(raw)
    require(rows.length() <= 20)
    for (i in 0 until rows.length()) {
        val row = rows.getJSONObject(i)
        if (row.optBoolean("draft") || row.optBoolean("prerelease") ||
            !personalReleaseTag.matches(row.optString("tag_name"))) continue
        val assets = row.optJSONArray("assets") ?: continue
        for (j in 0 until minOf(assets.length(), 100)) {
            val item = assets.optJSONObject(j) ?: continue
            if (item.optString("name") != "Auvia.apk" || item.optString("state") != "uploaded") continue
            val id = item.optLong("id", -1)
            if (id > 0) return "$PERSONAL_RELEASES/assets/$id"
        }
    }
    return null
}

/** Credentials are never forwarded to the release CDN or any redirected host. */
internal fun privateUpdateAuthAllowed(url: String): Boolean {
    if (!updateHostAllowed(url)) return false
    val uri = java.net.URI(url)
    return uri.host.equals("api.github.com", ignoreCase = true) && uri.rawQuery == null &&
        personalAssetPath.matches(uri.rawPath)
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
private fun updateClient() = networkPolicy.builder().followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false).callTimeout(90, TimeUnit.SECONDS).build()

internal fun readIdentity(context: Context, archive: String? = null): InstallIdentity? {
    val manager = context.packageManager
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
    val info = if (archive == null) manager.getPackageInfo(context.packageName, flags)
        else manager.getPackageArchiveInfo(archive, flags) ?: return null
    val certs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners
        else @Suppress("DEPRECATION") info.signatures
    val cert = certs?.singleOrNull()?.toByteArray() ?: return null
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

private fun downloadUpdate(url: String, dest: File, token: String? = null) {
    var current = url
    repeat(4) {
        if (!updateHostAllowed(current)) error("The download address was not accepted.")
        val request = Request.Builder().url(current)
            .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android)")
            .header("Accept", if (token != null) "application/octet-stream" else
                "application/vnd.android.package-archive, application/octet-stream, */*")
        if (token != null && current == url && privateUpdateAuthAllowed(current)) {
            request.header("Authorization", "Bearer " + token)
                .header("X-GitHub-Api-Version", "2026-03-10")
        }
        val response = updateClient().newCall(request.build()).execute()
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
    var committed = false
    try {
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
            committed = true
        }
    } finally {
        if (!committed) runCatching { installer.abandonSession(sessionId) }
    }
}

internal fun installPrivateUpdate(context: Context, token: String) {
    require(context.packageName == "dev.auvia.personal" && isFineGrained(token))
    val request = Request.Builder().url("$PERSONAL_RELEASES?per_page=10")
        .header("Authorization", "Bearer " + token)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android)")
        .header("X-GitHub-Api-Version", "2026-03-10").build()
    val raw = updateClient().newCall(request).execute().use {
        if (!it.isSuccessful) error("Cannot read private Auvia releases. Check the account's repository access and Contents: read permission.")
        val bytes = it.peekBody(1024 * 1024 + 1L).bytes()
        check(bytes.size <= 1024 * 1024)
        String(bytes, Charsets.UTF_8)
    }
    val url = privateUpdateAssetUrl(raw) ?: error("No signed personal update has been published yet.")
    val dest = File.createTempFile("auvia-update-", ".apk", context.cacheDir)
    try {
        downloadUpdate(url, dest, token)
        commitUpdate(context, dest)
    } finally { dest.delete() }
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
internal fun UpdateActions(vm: AuviaModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    val personal = context.packageName == "dev.auvia.personal"
    val accounts = vm.github
    LaunchedEffect(personal) { if (personal) accounts.load() }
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
    fun start(block: suspend () -> Unit) {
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
        Text(if (personal)
            "Updates must have this install's signature and a higher version. Use a private release from your connected GitHub account or choose a signed APK. Android asks before installation."
        else "This test or legacy install cannot turn into Auvia Personal through an update. Keep it installed, export an encrypted backup, and install Auvia Personal separately.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .76f))
        Button(enabled = !working, onClick = {
            if (allowed()) picker.launch(arrayOf("application/vnd.android.package-archive"))
        }) { Text("Choose signed APK") }
        if (personal) {
            if (accounts.waiting) Text("Reading connected accounts…", style = MaterialTheme.typography.bodySmall)
            else if (accounts.identities.isEmpty()) {
                Text("To check private releases here, connect a GitHub account with Contents: read access to OmniPy1/Auvia in Settings. No credentials are stored in the update file.",
                    style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = !working, onClick = accounts::load) { Text("Refresh connected accounts") }
            } else accounts.identities.forEach { account ->
                TextButton(enabled = !working && !networkPolicy.offline, onClick = {
                    start { accounts.installPersonalRelease(context.applicationContext, account) }
                }) { Text(if (working) "Checking…" else "Check and install as @" + account.login) }
            }
            if (networkPolicy.offline) Text("Offline mode blocks private release checks. A local signed APK still works.",
                style = MaterialTheme.typography.bodySmall)
        }
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
    }
}
