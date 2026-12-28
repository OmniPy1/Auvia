package dev.auvia

internal fun taggedModel(value: String): Boolean =
    Regex("""(?i)\buncensored\b|abliterated|dolphin-(llama3|phi|mistral|mixtral)""").containsMatchIn(value.replace('_','-'))
