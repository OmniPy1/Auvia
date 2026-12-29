package dev.auvia

/** Language coverage of the exact revision-pinned Supertonic model packs. */
internal val classicVoiceLanguages = listOf("en", "es", "fr", "ko", "pt")
internal val studioVoiceLanguages = listOf(
    "en", "ar", "bg", "cs", "da", "de", "el", "es", "et", "fi", "fr", "hi", "hr", "hu", "id",
    "it", "ja", "ko", "lt", "lv", "nl", "pl", "pt", "ro", "ru", "sk", "sl", "sv", "tr", "uk", "vi"
)

internal val SpeechPack.languages get() =
    if (this == SpeechPack.CLASSIC) classicVoiceLanguages else studioVoiceLanguages

internal fun SpeechPack.outputLanguage(requested: String): String =
    requested.takeIf { it in languages } ?: "en"

internal fun neuralTaggedText(text: String, language: String): String {
    require(language in studioVoiceLanguages)
    // Only a configured language can enter the model control tokens.
    require('<' !in text && '>' !in text)
    return "<$language>$text</$language>"
}

/** Short native-language preview phrases; no remote translation or synthesis needed. */
internal fun voicePreview(prefs: VoicePrefs): String {
    val pack = SpeechPack.fromId(prefs.voiceName)
    return when (pack?.outputLanguage(prefs.neuralLanguage)) {
        "ar" -> "مرحبًا، كيف يمكنني مساعدتك اليوم؟"
        "bg" -> "Здравейте! Как мога да ви помогна днес?"
        "cs" -> "Dobrý den, jak vám dnes mohu pomoci?"
        "da" -> "Hej, hvordan kan jeg hjælpe dig i dag?"
        "de" -> "Hallo, wie kann ich Ihnen heute helfen?"
        "el" -> "Γεια σας, πώς μπορώ να σας βοηθήσω σήμερα;"
        "es" -> "Hola, ¿en qué puedo ayudarte hoy?"
        "et" -> "Tere, kuidas saan teid täna aidata?"
        "fi" -> "Hei, miten voin auttaa tänään?"
        "fr" -> "Bonjour, comment puis-je vous aider aujourd'hui ?"
        "hi" -> "नमस्ते, मैं आज आपकी कैसे मदद कर सकता हूँ?"
        "hr" -> "Pozdrav, kako vam mogu pomoći danas?"
        "hu" -> "Üdvözlöm, miben segíthetek ma?"
        "id" -> "Halo, apa yang bisa saya bantu hari ini?"
        "it" -> "Ciao, come posso aiutarti oggi?"
        "ja" -> "こんにちは。今日は何をお手伝いしましょうか？"
        "ko" -> "안녕하세요. 오늘은 무엇을 도와드릴까요?"
        "lt" -> "Sveiki, kuo galiu jums šiandien padėti?"
        "lv" -> "Labdien! Kā varu jums šodien palīdzēt?"
        "nl" -> "Hallo, hoe kan ik je vandaag helpen?"
        "pl" -> "Dzień dobry, w czym mogę dziś pomóc?"
        "pt" -> "Olá, como posso ajudar hoje?"
        "ro" -> "Bună, cu ce te pot ajuta astăzi?"
        "ru" -> "Здравствуйте, чем могу вам сегодня помочь?"
        "sk" -> "Dobrý deň, ako vám dnes môžem pomôcť?"
        "sl" -> "Pozdravljeni, kako vam lahko danes pomagam?"
        "sv" -> "Hej, hur kan jag hjälpa dig i dag?"
        "tr" -> "Merhaba, bugün size nasıl yardımcı olabilirim?"
        "uk" -> "Вітаю, чим можу вам сьогодні допомогти?"
        "vi" -> "Xin chào, hôm nay tôi có thể giúp gì cho bạn?"
        else -> "Hello, this is Auvia. How can I help today?"
    }
}
