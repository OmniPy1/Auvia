package dev.auvia

internal data class SettingGuide(
    val title: String,
    val detail: String,
    val place: Place,
    val section: Section,
    val words: String
)

/** Extra paths for tools that live inside chat or activity, not as their own screen. */
internal val settingCatalog = listOf(
    SettingGuide(
        "Weather forecast",
        "Include the city and state. Voice can search immediately when Ask by voice is on.",
        Place.CHAT, Section.WORK, "weather temperature rain widget open-meteo"
    ),
    SettingGuide(
        "Sports score",
        "Ask for a team’s latest score. Typed searches show a review first.",
        Place.CHAT, Section.WORK, "score game team sports"
    ),
    SettingGuide(
        "News headlines",
        "Ask for today’s headlines. Spoken requests follow Ask by voice.",
        Place.CHAT, Section.WORK, "news headlines wikipedia"
    ),
    SettingGuide(
        "Opening hours",
        "Name a place and city. Spoken requests follow Ask by voice.",
        Place.CHAT, Section.WORK, "hours open closed restaurant store"
    ),
    SettingGuide(
        "Web search",
        "Voice can search through supported models or your browser. Typed searches show a review first.",
        Place.CHAT, Section.WORK, "web search google lookup"
    ),
    SettingGuide(
        "Alarm and text drafts",
        "A time or a text opens a review. Nothing is sent until you confirm.",
        Place.CHAT, Section.WORK, "alarm timer clock text message sms phone"
    ),
    SettingGuide(
        "Home screen forecast",
        "The last confirmed forecast can appear on the home screen widget.",
        Place.ACTIVITY, Section.WORK, "widget forecast weather home screen"
    ),
    SettingGuide(
        "Saved memory",
        "Confirm a fact before it is saved. Pinned facts and the current persona stay on this phone.",
        Place.MEMORY, Section.PERSONAL, "memory facts pin persona remember"
    ),
    SettingGuide(
        "Morning brief",
        "An optional local notification and a written brief from pinned facts, the last forecast, and the next reminder.",
        Place.MEMORY, Section.PERSONAL, "morning brief notification"
    ),
    SettingGuide(
        "Memory file",
        "Export or import the summary and facts without deleting what is already saved.",
        Place.MEMORY, Section.PERSONAL, "export import memory json"
    ),
    SettingGuide(
        "Chat bubble",
        "Turn on a bubble that can ask, open Auvia, or start voice over another app.",
        Place.MEMORY, Section.PERSONAL, "bubble overlay floating"
    ),
    SettingGuide(
        "Remind me at a time",
        "Say remind me at a time or in a number of minutes. Confirm before it is queued. Cancel it from About you.",
        Place.CHAT, Section.WORK, "remind me later clock"
    ),
    SettingGuide(
        "Calendar event",
        "Ask to add a calendar event. Save it on a calendar already on this phone, or open the calendar app.",
        Place.CHAT, Section.WORK, "calendar event schedule"
    ),
    SettingGuide(
        "Draft reminder",
        "A 15-minute local reminder. The draft is not edited or sent.",
        Place.ACTIVITY, Section.WORK, "reminder notification 15 minutes"
    ),
    SettingGuide(
        "Saved skill check",
        "Queue a tested Labs skill against this draft. Review before applying.",
        Place.ACTIVITY, Section.WORK, "background skill check workflow"
    ),
    SettingGuide(
        "Photos, camera and files",
        "Attach a picture, scan a PDF page, or insert a text file from the chat tools.",
        Place.CHAT, Section.WORK, "photos camera pdf scan files"
    ),
    SettingGuide(
        "Create an image",
        "Review a prompt before sending it to OpenAI for a paid image.",
        Place.CHAT, Section.WORK, "image picture png generate"
    ),
    SettingGuide(
        "Block unverified charges",
        "Block direct model requests when prices are unknown.",
        Place.MODELS, Section.AI, "free listings paid direct providers"
    ),
    SettingGuide(
        "Google, Drive, Gmail and Calendar",
        "The account popup needs a registered Android client. Nothing connects until that exists.",
        Place.CONNECTORS, Section.SYSTEM, "google drive gmail calendar oauth"
    )
)

internal fun placeSearchText(place: Place): String {
    val extra = when (place) {
        Place.LAYOUT -> "navigation Navigation & layout haptics labels full screen dock"
        Place.MODELS -> "free listings only direct providers key on device gemini"
        Place.VOICE -> "read replies aloud live captions pitch silk orbit pulse chimes"
        Place.CONNECTORS -> "google drive gmail calendar github"
        Place.PRIVACY -> "biometric fingerprint pin password screen lock screenshots security"
        Place.BACKUPS -> "passphrase export encrypted restore"
        Place.TOOLS -> "document code research translation creative data pdf"
        Place.MEMORY -> "memory facts pin persona morning brief export bubble"
        else -> ""
    }
    return place.title + " " + place.summary + " " + extra
}

internal fun appearanceSearch(query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return false
    return ("Appearance Studio themes typography colors motion reduce motion higher contrast text size " +
        "corner radius panel opacity navigation speed wallpaper accent midnight dark").contains(needle, true)
}

internal fun settingGuides(query: String): List<SettingGuide> {
    val needle = query.trim()
    if (needle.isEmpty()) return emptyList()
    return settingCatalog.filter { guide ->
        (guide.title + " " + guide.detail + " " + guide.words).contains(needle, ignoreCase = true)
    }
}

internal fun placesInSettings(): Set<Place> =
    Section.entries.flatMap { it.places.asList() }.toSet()
