package dev.auvia

internal enum class TurnPath { CLOCK, WEATHER, WEB, MODEL }

internal data class PathPreview(val path: TurnPath, val title: String, val detail: String)

/** Matches the send path in AuviaModel.prepare. It does not score models or invent a price. */
internal fun previewPath(question: String, localOnly: Boolean, provider: Route): PathPreview {
    if (question.isNotBlank() && question.length <= 512 && clockAnswer(question) != null) {
        return PathPreview(TurnPath.CLOCK, "Device clock", "Stays on this phone. No model and no network.")
    }
    if (question.isNotBlank() && question.length <= 512 && weatherQuery(question) != null) {
        return PathPreview(TurnPath.WEATHER, "Open-Meteo",
            "Only a forecast request is sent, after you confirm the place. Chat and keys stay here.")
    }
    if (question.isNotBlank() && question.length <= 512 && isWebLookup(question)) {
        return PathPreview(TurnPath.WEB, "Web lookup",
            "Not sent yet. Approve a paid search or open a browser. No result is invented.")
    }
    if (localOnly) return PathPreview(TurnPath.MODEL, "On-device model",
        "Uses the model selected on this phone. No network.")
    return PathPreview(TurnPath.MODEL, provider.label,
        "Needs a separate approval before anything is sent. This screen does not estimate a price.")
}
