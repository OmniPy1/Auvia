package dev.auvia

import java.time.Instant
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Explicit, read-only Google operations. No caller supplies an endpoint or a token in a URL. */
internal enum class GoogleReadKind(val id: String, val title: String, val scope: String,
                                   val hint: String, val limit: Int) {
    DRIVE("drive", "Google Drive", DRIVE_SCOPE, "File name starts with", 5),
    GMAIL("gmail", "Gmail", GMAIL_SCOPE, "Gmail search (e.g. is:unread)", 3),
    CALENDAR("calendar", "Google Calendar", CALENDAR_SCOPE, "Upcoming event keywords", 5);

    companion object {
        fun fromId(id: String) = entries.firstOrNull { it.id == id }
    }
}

internal fun googleQueryValid(query: String): Boolean =
    query.length <= 160 && query == query.trim() && query.none { it.isISOControl() }

internal data class GoogleReadApproval(val kind: GoogleReadKind, val query: String,
                                       val email: String, val savedAt: Long) {
    init { require(googleQueryValid(query)) }
}

internal fun GoogleReadApproval.matches(email: String, savedAt: Long, scopes: Set<String>, fresh: Boolean): Boolean =
    fresh && this.email == email && email.isNotBlank() && this.savedAt == savedAt && kind.scope in scopes

internal data class GoogleReadResult(val approval: GoogleReadApproval, val rows: List<String>)

internal fun googleListUrl(kind: GoogleReadKind, query: String, now: Instant): HttpUrl {
    require(googleQueryValid(query))
    return when (kind) {
        GoogleReadKind.DRIVE -> {
            // Drive's name contains operator performs prefix matching. Escape its query language
            // separately from HTTP query encoding so user input cannot add another predicate.
            val name = query.replace("\\", "\\\\").replace("'", "\\'")
            val q = "trashed = false" + if (name.isBlank()) "" else " and name contains '$name'"
            "https://www.googleapis.com/drive/v3/files".toHttpUrl().newBuilder()
                .addQueryParameter("pageSize", kind.limit.toString())
                .addQueryParameter("fields", "files(name)")
                .addQueryParameter("q", q).build()
        }
        GoogleReadKind.GMAIL ->
            "https://gmail.googleapis.com/gmail/v1/users/me/messages".toHttpUrl().newBuilder()
                .addQueryParameter("maxResults", kind.limit.toString())
                .addQueryParameter("fields", "messages(id)")
                .apply { if (query.isNotBlank()) addQueryParameter("q", query) }.build()
        GoogleReadKind.CALENDAR ->
            "https://www.googleapis.com/calendar/v3/calendars/primary/events".toHttpUrl().newBuilder()
                .addQueryParameter("maxResults", kind.limit.toString())
                .addQueryParameter("singleEvents", "true")
                .addQueryParameter("orderBy", "startTime")
                .addQueryParameter("timeMin", now.toString())
                .addQueryParameter("fields", "items(summary,start)")
                .apply { if (query.isNotBlank()) addQueryParameter("q", query) }.build()
    }
}

internal fun googleMessageUrl(id: String): HttpUrl {
    require(id.matches(Regex("[A-Za-z0-9]{8,40}")))
    return "https://gmail.googleapis.com/gmail/v1/users/me/messages".toHttpUrl().newBuilder()
        .addPathSegment(id).addQueryParameter("format", "metadata")
        .addQueryParameter("metadataHeaders", "Subject").addQueryParameter("fields", "payload(headers)").build()
}

/** The fetcher is supplied only by the authenticated session (or a test fixture). */
internal fun googleRead(approval: GoogleReadApproval, now: Instant, fetch: (HttpUrl) -> String): GoogleReadResult {
    val raw = fetch(googleListUrl(approval.kind, approval.query, now))
    val rows = when (approval.kind) {
        GoogleReadKind.DRIVE -> driveNames(raw)
        GoogleReadKind.GMAIL -> gmailIds(raw).distinct().map { gmailSubject(fetch(googleMessageUrl(it))) }
        GoogleReadKind.CALENDAR -> calendarLines(raw)
    }
    return GoogleReadResult(approval, rows)
}
