package dev.auvia

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class GitIdentity(val id: Long, val login: String)
internal fun parseIdentity(raw: String, expected: Long? = null): GitIdentity {
    val obj = JSONObject(raw)
    val id = obj.getLong("id")
    val login = obj.getString("login")
    require(id > 0 && (expected == null || expected == id))
    require(login.matches(Regex("[A-Za-z0-9-]{1,39}")))
    return GitIdentity(id, login)
}

internal fun repoNames(raw: String): List<String> {
    val rows = JSONArray(raw)
    require(rows.length() <= 30)
    return List(rows.length()) { i ->
        rows.getJSONObject(i).getString("full_name").also {
            require(it.matches(Regex("[A-Za-z0-9-]+/[A-Za-z0-9._-]+")))
        }
    }.distinct()
}

internal fun isFineGrained(value: String) = value.matches(Regex("github_pat_[A-Za-z0-9_]{20,240}"))

/** Separate key and DataStore field. Only provider IDs and display names enter Compose state. */
class GitHubAccounts(app: Application, private val scope: CoroutineScope) {
    private val vault = SealedRecord(app, "gh_v1", "auvia.github.v1")
    private val http = networkPolicy.builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(30, TimeUnit.SECONDS).build()
    internal var identities by mutableStateOf(emptyList<GitIdentity>())
        private set
    internal var selected by mutableStateOf<GitIdentity?>(null)
        private set
    internal var results by mutableStateOf(emptyList<String>())
        private set
    internal var status by mutableStateOf("")
        private set
    internal var waiting by mutableStateOf(false)
        private set

    private fun request(token: String, list: Boolean = false): String {
        require(isFineGrained(token))
        val path = if (list) "user/repos?sort=updated&per_page=30" else "user"
        val request = okhttp3.Request.Builder().url("https://api.github.com/" + path)
            .header("Authorization","Bearer " + token)
            .header("Accept","application/vnd.github+json")
            .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android)")
            .header("X-GitHub-Api-Version","2026-03-10").build()
        return http.newCall(request).execute().use {
            check(it.isSuccessful)
            val bytes = it.peekBody(1024 * 1024 + 1L).bytes()
            check(bytes.size <= 1024 * 1024)
            String(bytes,Charsets.UTF_8)
        }
    }

    private fun transact(block: suspend (JSONObject) -> String) {
        if (waiting) return
        waiting = true
        status = ""
        results = emptyList()
        selected = null
        scope.launch {
            try {
                val records = JSONObject(vault.read() ?: "{}")
                status = block(records)
                identities = records.keys().asSequence().map {
                    GitIdentity(it.toLong(), records.getJSONObject(it).getString("login"))
                }.sortedBy { it.login }.toList()
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                results = emptyList()
                selected = null
                status = "Couldn’t verify access. Check connectivity, token expiry, repository permissions or device storage. No other account was used."
            } finally { waiting = false }
        }
    }
    internal fun load() = transact { "Connections stored on this device" }

    internal fun connect(token: String, expected: Long?) = transact { records ->
        val account = withContext(Dispatchers.IO) { parseIdentity(request(token), expected) }
        val key = account.id.toString()
        if (expected == null && records.has(key)) return@transact "Already connected. Select Reconnect to rotate this token."
        require(expected == null || records.has(key))
        records.put(key, JSONObject().put("login",account.login).put("token",token))
        vault.write(records.toString())
        "Verified @" + account.login
    }

    internal fun disconnect(account: GitIdentity) = transact { records ->
        records.remove(account.id.toString())
        vault.write(records.toString())
        "Removed from this device. Revoke the token separately on GitHub."
    }

    internal fun list(account: GitIdentity) = transact { records ->
        val token = records.getJSONObject(account.id.toString()).getString("token")
        val (identity, names) = withContext(Dispatchers.IO) {
            val subject = parseIdentity(request(token), account.id)
            subject to repoNames(request(token,true))
        }
        selected = identity
        results = names
        "Verified @" + identity.login + " · " + names.size + " recent repositories"
    }
    /** Explicit account choice only. The decrypted token stays in this service/installer call. */
    internal suspend fun installPersonalRelease(context: android.content.Context, account: GitIdentity) {
        check(!networkPolicy.offline)
        val records = JSONObject(vault.read() ?: "{}")
        val row = records.optJSONObject(account.id.toString()) ?: error("This GitHub account is no longer connected.")
        val token = row.getString("token")
        require(isFineGrained(token))
        withContext(Dispatchers.IO) {
            parseIdentity(request(token), account.id)
            installPrivateUpdate(context, token)
        }
    }

    internal suspend fun executeDev(plan: GitPlan, stillAllowed: () -> Boolean): GitActionResult {
        require(validGitPlan(plan) && stillAllowed())
        fun tokenFrom(raw: String?): String {
            val row = JSONObject(raw ?: "{}").getJSONObject(plan.account.id.toString())
            check(row.getString("login") == plan.account.login)
            return row.getString("token").also { require(isFineGrained(it)) }
        }
        val token = tokenFrom(vault.read())
        val client = GitDevClient()
        client.verify(plan.account, token)
        check(stillAllowed() && token == tokenFrom(vault.read()))
        return client.execute(plan, token)
    }

    fun close() = http.dispatcher.cancelAll()
}

@Composable
internal fun GitHubControls(vm: AuviaModel) {
    val service = vm.github
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<GitIdentity?>(null) }
    Text("GitHub accounts", style = MaterialTheme.typography.titleLarge)
    OutlinedButton(onClick = {
        open = !open
        token = ""
        target = null
        if (open) service.load()
    }) { Text(if (open) "Close accounts" else "Manage connections") }
    if (!open) return
    Text("Private preview for personal use. Create a short-lived fine-grained token for only the repositories and operations you intend to use. Start read-only, grant write permission only if needed. Never enter it in chat. Auvia contacts GitHub directly and stores the token encrypted on this device.")
    TextButton(onClick = {
        runCatching { openOnline { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/settings/personal-access-tokens"))) } }
            .onFailure { vm.notice = if (networkPolicy.offline) OFFLINE_NOTICE else "Open GitHub Settings to create or revoke your fine-grained token." }
    }) { Text("Manage or revoke on GitHub") }
    Text("Identity and up to 30 repository names are requested here. The personal update screen may explicitly check and download a signed private Auvia release with the account you select. No model or agent receives the token. Removing a local connection does not revoke the token on GitHub.")
    if (service.waiting) LinearProgressIndicator(Modifier.fillMaxWidth())
    Text(service.status)
    service.identities.forEach { account ->
        Text("@" + account.login + " · " + account.id)
        TextButton(enabled = !service.waiting, onClick = { service.list(account) }) { Text("Verify and list repositories") }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(enabled = !service.waiting, onClick = { target = account; token = "" }) { Text("Reconnect") }
            TextButton(enabled = !service.waiting, onClick = { target = null; token = ""; service.disconnect(account) }) { Text("Disconnect") }
        }
        if (service.selected?.id == account.id) service.results.forEach { Text(it) }
    }
    OutlinedTextField(token, { token = it.trim().take(260) }, Modifier.fillMaxWidth(), shape = fieldShape(), singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        label = { Text("Fine-grained token") }, enabled = !service.waiting)
    Button(enabled = !service.waiting && isFineGrained(token), onClick = {
        service.connect(token, target?.id)
        token = ""
        target = null
    }) { Text(target?.let { "Reconnect @" + it.login } ?: "Verify and connect") }
    if (target != null) TextButton(onClick = { target = null; token = "" }) { Text("Cancel reconnection") }
    GitHubDevPanel(vm)
}
