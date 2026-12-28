package dev.auvia

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal sealed interface ReplyBlock {
    data class Prose(val text: String, val level: Int = 0) : ReplyBlock
    data class Code(val language: String, val body: String) : ReplyBlock
    data class Table(val rows: List<List<String>>) : ReplyBlock
    data class Literal(val source: String) : ReplyBlock
}

private val headingPattern = Regex("""^(#{1,6})[ \t]+(.+)$""")
private val fencePattern = Regex("""^(```|~~~)([\w.+#-]{0,32})$""")
private val dividerCell = Regex(""":?-{3,}:?""")
private val bulletPattern = Regex("""^([ \t]{0,8})[-+*][ \t]+(.+)$""")

private fun cells(line: String): List<String>? {
    if ('|' !in line || "\\|" in line || line.length > 2048) return null
    val result = line.trim().removePrefix("|").removeSuffix("|").split('|', limit = 9)
    return result.takeIf { it.size in 2..8 }?.map { it.trim() }
}

/** Conservatively recognize blocks. Ambiguous or unusually complex replies remain selectable text. */
internal fun responseBlocks(text: String): List<ReplyBlock> {
    fun literal() = listOf(ReplyBlock.Literal(text))
    if (text.length > 32000) return literal()
    val lines = text.lines()
    if (lines.size > 512) return literal()
    val blocks = mutableListOf<ReplyBlock>()
    val paragraph = mutableListOf<String>()
    fun flush() {
        if (paragraph.isNotEmpty()) {
            blocks += ReplyBlock.Prose(paragraph.joinToString("\n"))
            paragraph.clear()
        }
    }
    var i = 0
    var budget = 120
    while (i < lines.size) {
        if (budget <= blocks.size) return literal()
        val line = lines[i]
        val trimmed = line.trim()
        val fence = fencePattern.matchEntire(trimmed)
        val heading = headingPattern.matchEntire(line)
        val header = cells(line)
        val separator = if (header == null) null else lines.getOrNull(i + 1)?.let(::cells)
        when {
            trimmed.isEmpty() -> flush()
            fence != null -> {
                flush()
                i++
                val start = i
                while (i < lines.size && lines[i].trim() != fence.groupValues[1]) i++
                if (i == lines.size) return literal()
                val body = lines.subList(start, i)
                if (body.any { it.length > 1024 }) return literal()
                blocks += ReplyBlock.Code(fence.groupValues[2], body.joinToString("\n"))
            }
            heading != null -> {
                flush()
                blocks += ReplyBlock.Prose(heading.groupValues[2], heading.groupValues[1].length)
            }
            header != null && separator != null && header.size == separator.size &&
                separator.all(dividerCell::matches) -> {
                flush()
                val rows = mutableListOf(header)
                i++
                while (i + 1 < lines.size) {
                    val row = cells(lines[i + 1]) ?: break
                    if (row.size != header.size) break
                    rows.add(row)
                    budget -= row.size
                    if (budget < 0) return literal()
                    i++
                }
                blocks += ReplyBlock.Table(rows)
            }
            else -> {
                val bullet = bulletPattern.matchEntire(line)
                paragraph += if (bullet == null) line else bullet.groupValues[1] + "• " + bullet.groupValues[2]
            }
        }
        i++
    }
    flush()
    return blocks.ifEmpty { literal() }
}

internal fun settledReply(text: String): String {
    var out = text.replace("\r\n", "\n")
    val fence = "```"
    var fences = 0
    var from = 0
    while (true) {
        val at = out.indexOf(fence, from)
        if (at < 0) break
        fences++
        from = at + fence.length
    }
    if (fences % 2 == 1) {
        val cut = out.lastIndexOf(fence)
        if (cut >= 0) out = out.substring(0, cut).trimEnd()
    }
    var open = false
    var i = 0
    while (i < out.length - 1) {
        if (out[i] == '*' && out[i + 1] == '*') {
            open = !open
            i += 2
        } else i++
    }
    if (open) {
        val cut = out.lastIndexOf("**")
        if (cut >= 0) out = out.removeRange(cut, cut + 2)
    }
    return out.trimEnd()
}
private val inlinePattern = Regex("""`([^`\r\n]{1,512})`|\*\*([^*\r\n]{1,512})\*\*""")

internal fun inlineText(source: String, accent: Color): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    var count = 0
    for (token in inlinePattern.findAll(source)) {
        if (++count > 128) break
        append(source.substring(cursor, token.range.first))
        val code = token.groups[1]?.value
        if (code != null) {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = accent)) { append(code) }
        } else {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(token.groupValues[2]) }
        }
        cursor = token.range.last + 1
    }
    append(source.substring(cursor))
}

// Lexical highlighting only. Source bytes are never interpreted as instructions.
private val syntaxToken = Regex("""//[^\n]*|#[^\n]*|"[^"\n]*"|'[^'\n]*'|\b\d+(?:\.\d+)?\b|\b(?:fun|val|var|let|const|class|import|return|for|if|else|while|in|def|async|await|true|false|null|public|private|new|function|try|catch|throw|when|void)\b""")

internal fun coloredCode(source: String, primary: Color, secondary: Color): AnnotatedString =
    buildAnnotatedString {
        append(source)
        for (match in syntaxToken.findAll(source).take(512)) {
            val first = match.value.first()
            val color = if (first.isLetter()) primary else secondary
            addStyle(SpanStyle(color = color), match.range.first, match.range.last + 1)
        }
    }

@Composable
internal fun StreamingReply(text: String) {
    val quiet = remember(text) { settledReply(text) }
    val reduce = LocalStyle.current.reduceMotion
    var shown by remember { mutableStateOf("") }
    LaunchedEffect(quiet, reduce) {
        if (reduce) {
            shown = quiet
            return@LaunchedEffect
        }
        if (!quiet.startsWith(shown)) shown = ""
        while (shown.length < quiet.length) {
            val rest = quiet.substring(shown.length)
            val sentence = rest.indexOfAny(charArrayOf('.', '!', '?', '\n'))
            val step = when {
                sentence in 24..180 -> sentence + 1
                rest.length > 96 -> rest.indexOf(' ', 72).let { if (it <= 0) 96 else it + 1 }
                else -> rest.length
            }
            shown = quiet.substring(0, (shown.length + step).coerceAtMost(quiet.length))
            if (shown.length < quiet.length) delay(90)
        }
    }
    if (shown.isNotEmpty()) ResponseText(shown)
}

@Composable
fun ResponseText(text: String) {
    val blocks = remember(text) { responseBlocks(text) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    SelectionContainer {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (block in blocks) {
                when (block) {
                    is ReplyBlock.Literal -> Text(block.source, style = readingStyle())
                    is ReplyBlock.Prose -> Text(
                        remember(block, colors.primary) { inlineText(block.text, colors.primary) },
                        modifier = if (block.level > 0) Modifier.semantics { heading() } else Modifier,
                        style = when (block.level) {
                            0 -> readingStyle()
                            1 -> type.headlineSmall
                            2 -> type.titleLarge
                            else -> type.titleMedium
                        }
                    )
                    is ReplyBlock.Code -> CodePanel(block)
                    is ReplyBlock.Table -> {
                        Column(Modifier.horizontalScroll(rememberScrollState())) {
                            block.rows.forEachIndexed { i, cells ->
                                Row {
                                    cells.forEach { value ->
                                        Text(remember(value, colors.primary) { inlineText(value, colors.primary) },
                                            modifier = Modifier.width(144.dp).padding(8.dp),
                                            style = if (i == 0) type.titleSmall else type.bodyMedium)
                                    }
                                }
                                HorizontalDivider(Modifier.width((144 * block.rows.first().size).dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodePanel(code: ReplyBlock.Code) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var copied by remember(code) { mutableStateOf(false) }
    var denied by remember(code) { mutableStateOf(false) }
    if (copied) LaunchedEffect(code) {
        delay(1800)
        copied = false
    }
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surface) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            DisableSelection {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(code.language.ifEmpty { "Code" }, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    TextButton(enabled = code.body.isNotEmpty(), onClick = {
                        val clip = ClipData.newPlainText("Auvia code", code.body)
                        if (Build.VERSION.SDK_INT >= 33) {
                            clip.description.extras = PersistableBundle().apply {
                                putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                            }
                        }
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        copied = try {
                            clipboard?.setPrimaryClip(clip)
                            clipboard != null
                        } catch (_: SecurityException) {
                            false
                        }
                        denied = !copied
                    }) { Text(if (copied) "Copied" else "Copy code") }
                }
            }
            if (denied) Text("Clipboard unavailable. Select the code to copy it manually.")
            val formatted = remember(code, colors.primary, colors.secondary) {
                coloredCode(code.body, colors.primary, colors.secondary)
            }
            Text(formatted, Modifier.horizontalScroll(rememberScrollState()),
                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
