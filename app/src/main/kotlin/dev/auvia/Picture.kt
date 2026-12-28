package dev.auvia

import org.json.JSONObject

internal fun imagePrompt(text: String): String? {
    if (text.length !in 1..500 || text.any { it == '\n' || it == '\r' }) return null
    val input = withoutLead(text)
    val match = Regex(
        """(?i)^(?:please\s+)?(?:generate|create|make|draw)\s+(?:me\s+)?(?:an?\s+)?(?:image|picture|photo|drawing)\s+(?:of\s+)?(.{3,400})$"""
    ).find(input) ?: return null
    val prompt = match.groupValues[1].trim()
    if (prompt.any { it.isISOControl() } || prompt.contains("://")) return null
    return prompt
}

internal fun parseImageBytes(raw: String): ByteArray {
    val message = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
    val images = message.optJSONArray("images")
    val url = if (images != null && images.length() > 0)
        images.getJSONObject(0).getJSONObject("image_url").getString("url")
    else message.optString("content")
    val match = Regex("""data:image/(?:png|jpeg);base64,([A-Za-z0-9+/=\r\n]+)""").find(url) ?: error("No image")
    val bytes = java.util.Base64.getDecoder().decode(match.groupValues[1].replace(Regex("\\s"), ""))
    require(bytes.size in 32..(6 * 1024 * 1024))
    val png = bytes[0] == 0x89.toByte()
    val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
    require(png || jpeg)
    return bytes
}

internal fun parseLook(raw: String): String {
    val text = (JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").get("content") as String).trim()
    require(text.length in 1..8000)
    return text
}

internal fun imageFileName(answer: String): String? {
    val name = answer.substringAfter("Saved on this phone: ", "").lineSequence().first().trim()
    return name.takeIf { it.matches(Regex("[0-9a-fA-F-]{36}\\.png")) }
}
