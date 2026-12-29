package dev.auvia

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

internal const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.readonly"
internal const val GMAIL_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
internal const val CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar.readonly"

private val googleScopes by lazy { listOf(
    Scope("https://www.googleapis.com/auth/userinfo.email"),
    Scope("https://www.googleapis.com/auth/userinfo.profile"),
    Scope(DRIVE_SCOPE),
    Scope(GMAIL_SCOPE),
    Scope(CALENDAR_SCOPE)
) }

internal data class GoogleGrant(val token: String, val email: String, val scopes: Set<String>, val savedAt: Long = 0)

internal fun grantFresh(savedAt: Long, now: Long) = savedAt > 0 && now - savedAt in 0..(50 * 60 * 1000L)

internal fun googleEmail(raw: String): String {
    val email = JSONObject(raw).getString("email").trim()
    require(email.length in 3..254 && email.count { it == '@' } == 1)
    require(email.none { it.isISOControl() || it.isWhitespace() })
    return email
}

internal fun encodeGrant(grant: GoogleGrant): String = JSONObject()
    .put("token", grant.token)
    .put("email", grant.email)
    .put("at", grant.savedAt)
    .put("scopes", JSONArray(grant.scopes.sorted()))
    .toString()

internal fun parseGrant(raw: String): GoogleGrant {
    val json = JSONObject(raw)
    val token = json.getString("token")
    require(token.length in 20..4096 && token.none { it.isISOControl() })
    val rows = json.getJSONArray("scopes")
    val scopes = List(rows.length()) { rows.getString(it) }.toSet()
    require(scopes.all { it.startsWith("https://www.googleapis.com/") && it.length < 120 })
    return GoogleGrant(token, googleEmail(json.toString()), scopes, json.optLong("at"))
}

internal fun driveNames(raw: String): List<String> {
    val files = JSONObject(raw).optJSONArray("files") ?: return emptyList()
    return List(minOf(files.length(), 5)) { files.getJSONObject(it).optString("name").trim() }
        .filter { it.length in 1..180 && it.none { char -> char.isISOControl() } }
}

internal fun gmailIds(raw: String): List<String> {
    val rows = JSONObject(raw).optJSONArray("messages") ?: return emptyList()
    return List(minOf(rows.length(), 3)) { rows.getJSONObject(it).getString("id") }
        .filter { it.matches(Regex("[A-Za-z0-9]{8,40}")) }
}

internal fun gmailSubject(raw: String): String {
    val headers = JSONObject(raw).getJSONObject("payload").getJSONArray("headers")
    val subject = (0 until headers.length()).firstNotNullOfOrNull { index ->
        val header = headers.getJSONObject(index)
        header.optString("name").takeIf { it.equals("Subject", true) }?.let { header.optString("value").trim() }
    }.orEmpty().ifBlank { "(No subject)" }
    require(subject.length <= 180 && subject.none { it.isISOControl() })
    return subject
}

internal fun calendarLines(raw: String): List<String> {
    val items = JSONObject(raw).optJSONArray("items") ?: return emptyList()
    return List(minOf(items.length(), 5)) { index ->
        val row = items.getJSONObject(index)
        val title = row.optString("summary").trim().ifBlank { "(No title)" }
        val start = row.optJSONObject("start")
        val whenLabel = start?.optString("dateTime").orEmpty().ifBlank { start?.optString("date").orEmpty() }
        val line = if (whenLabel.isBlank()) title else "$whenLabel · $title"
        require(line.length <= 220 && line.none { it.isISOControl() })
        line
    }
}

internal fun signingSha1(context: Context): String = runCatching {
    // The PackageInfoFlags overload only exists on API 33+. Keep the int overload for API 26–32.
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
    @Suppress("DEPRECATION")
    val info = context.packageManager.getPackageInfo(context.packageName, flags)
    val cert = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners?.firstOrNull()
    else {
        @Suppress("DEPRECATION")
        info.signatures?.firstOrNull()
    } ?: return ""
    MessageDigest.getInstance("SHA-1").digest(cert.toByteArray()).joinToString(":") { "%02X".format(it) }
}.getOrDefault("")

internal class GoogleSession(context: Context, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    private val vault = SealedRecord(app, "google_grant_v1", "auvia.google.v1")
    private val http = networkPolicy.builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(20, TimeUnit.SECONDS).build()
    internal var email by mutableStateOf("")
        private set
    internal var scopes by mutableStateOf(emptySet<String>())
        private set
    internal var savedAt by mutableStateOf(0L)
        private set
    internal var status by mutableStateOf("")
        private set
    internal var busy by mutableStateOf(false)
        private set
    internal var readResult by mutableStateOf<GoogleReadResult?>(null)
        private set
    internal var reading by mutableStateOf<GoogleReadApproval?>(null)
        private set
    internal var readNotice by mutableStateOf("")
        private set
    private var readJob: Job? = null
    private var readSerial = 0L
    private var token = ""
    internal val fresh get() = grantFresh(savedAt, System.currentTimeMillis()) && token.isNotBlank()

    init {
        scope.launch {
            val saved = runCatching { vault.read()?.let(::parseGrant) }.getOrNull() ?: return@launch
            token = saved.token
            email = saved.email
            scopes = saved.scopes
            savedAt = saved.savedAt
            if (!grantFresh(saved.savedAt, System.currentTimeMillis())) status = "The Google sign-in on this device expired. Sign in again."
        }
    }

    fun begin() {
        clearRead()
        busy = true
        status = ""
    }

    fun fail(message: String) {
        busy = false
        status = message
    }

    fun accept(token: String?, scopeUris: Collection<String>) {
        if (networkPolicy.offline) { fail(OFFLINE_NOTICE); return }
        if (token.isNullOrBlank()) {
            fail("Google did not return a token.")
            return
        }
        busy = true
        status = ""
        scope.launch {
            try {
                val account = withContext(Dispatchers.IO) { googleEmail(userInfo(token)) }
                val whenSaved = System.currentTimeMillis()
                val grant = GoogleGrant(token, account, scopeUris.toSet(), whenSaved)
                vault.write(encodeGrant(grant))
                this@GoogleSession.token = token
                email = account
                scopes = grant.scopes
                savedAt = whenSaved
                status = "Signed in on this device."
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                this@GoogleSession.token = ""
                email = ""
                scopes = emptySet()
                savedAt = 0L
                status = "Google closed the popup, but the account check failed. Nothing was saved."
            } finally {
                busy = false
            }
        }
    }

    fun disconnect() {
        if (busy) return
        clearRead()
        busy = true
        scope.launch {
            try {
                vault.write("")
                token = ""
                email = ""
                scopes = emptySet()
                savedAt = 0L
                status = "Signed out on this device. Remove Auvia in the Google account’s app permissions if you want the grant revoked there too."
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                status = "Could not remove the saved grant. Revoke Auvia in your Google account permissions and retry."
            } finally {
                busy = false
            }
        }
    }

    internal fun clearRead() {
        readSerial++
        if (reading != null) {
            readJob?.cancel()
            http.dispatcher.cancelAll()
            busy = false
        }
        reading = null
        readJob = null
        readResult = null
        readNotice = ""
    }

    fun search(approval: GoogleReadApproval) {
        if (busy || !approval.matches(email, savedAt, scopes, fresh)) return
        clearRead()
        if (networkPolicy.offline) {
            readNotice = OFFLINE_NOTICE
            return
        }
        val current = token
        val serial = readSerial
        busy = true
        reading = approval
        readJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val context = coroutineContext
                    googleRead(approval, java.time.Instant.now()) { url ->
                        context.ensureActive()
                        fetch(url, current)
                    }
                }
                if (serial == readSerial && !networkPolicy.offline &&
                    approval.matches(email, savedAt, scopes, fresh)) {
                    readResult = result
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (expired: ExpiredGoogleGrant) {
                if (serial == readSerial) {
                    savedAt = 0L
                    readNotice = "The sign-in expired. Sign in again."
                    status = readNotice
                }
            } catch (_: Exception) {
                if (serial == readSerial) readNotice = if (networkPolicy.offline) OFFLINE_NOTICE
                    else "Could not read the service. Check connectivity, query syntax and account permissions."
            } finally {
                if (serial == readSerial) {
                    busy = false
                    reading = null
                    readJob = null
                }
            }
        }
    }

    private fun userInfo(token: String): String = fetch("https://www.googleapis.com/oauth2/v2/userinfo".toHttpUrl(), token)

    private class ExpiredGoogleGrant : java.io.IOException()

    private fun fetch(url: HttpUrl, token: String): String {
        require(url.scheme == "https" && url.host in setOf("www.googleapis.com", "gmail.googleapis.com") &&
            url.port == 443 && url.username.isEmpty() && url.password.isEmpty())
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android)")
            .build()
        return http.newCall(request).execute().use { response ->
            if (response.code == 401) throw ExpiredGoogleGrant()
            check(response.isSuccessful)
            val bytes = response.peekBody(256L * 1024 + 1).bytes()
            check(bytes.size <= 256 * 1024)
            String(bytes, Charsets.UTF_8)
        }
    }


}

@Composable
internal fun rememberGoogleSignIn(session: GoogleSession): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            session.fail("Google sign-in was cancelled.")
            return@rememberLauncherForActivityResult
        }
        val auth = runCatching {
            Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data)
        }.getOrElse {
            session.fail("Google did not return an account.")
            return@rememberLauncherForActivityResult
        }
        session.accept(auth.accessToken, auth.grantedScopes.orEmpty())
    }
    return {
        if (networkPolicy.offline) session.fail(OFFLINE_NOTICE)
        else if (!session.busy) {
        session.begin()
        val request = AuthorizationRequest.builder().setRequestedScopes(googleScopes).build()
        Identity.getAuthorizationClient(context).authorize(request)
            .addOnSuccessListener { pending ->
                if (networkPolicy.offline) session.fail(OFFLINE_NOTICE)
                else if (pending.hasResolution()) {
                    val intent = pending.pendingIntent
                    if (intent == null) session.fail("Google did not open the account popup.")
                    else launcher.launch(IntentSenderRequest.Builder(intent).build())
                } else {
                    session.accept(pending.accessToken, pending.grantedScopes.orEmpty())
                }
            }
            .addOnFailureListener { error ->
                val code = (error as? ApiException)?.statusCode
                val sha = signingSha1(context)
                session.fail(when (code) {
                    10 -> "Google has no sign-in client for " + context.packageName +
                        " and certificate " + sha + ". Register that Android client once in Google Cloud. Auvia still does not use a server."
                    12501 -> "Google sign-in was cancelled."
                    else -> "Google sign-in failed" + (code?.let { " ($it)" } ?: "") + "."
                })
            }
        }
    }
}
