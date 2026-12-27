package dev.auvia

import androidx.activity.compose.LocalActivity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import org.json.JSONObject

enum class Finish(
    val title: String, val base: Long, val card: Long, val tint: Int, val radius: Int, val inset: Int
) {
    LIGHT("Pure Light", 0xFFFBFAFC, 0xFFF0EEF4, 2, 20, 18),
    MIDNIGHT("Midnight Dark", 0xFF151519, 0xFF24242C, 0, 24, 18),
    BLACK("AMOLED Black", 0xFF000000, 0xFF151517, 0, 20, 18),
    DYNAMIC("Material You Dynamic", 0xFF19161E, 0xFF292531, 1, 22, 18),
    EXPRESSIVE("Expressive", 0xFF1C1821, 0xFF312636, 1, 36, 22),
    GLASS("Liquid Glass", 0xFF141B22, 0xFF22313E, 2, 26, 20),
    MINIMAL("Minimal", 0xFF171717, 0xFF222222, 3, 8, 12),
    AURORA("Aurora", 0xFF151621, 0xFF26293B, 0, 28, 20),
    WARM("Warm", 0xFFFFF8EE, 0xFFF5E9D8, 1, 18, 20),
    EMERALD("Emerald", 0xFF0C1A18, 0xFF182E29, 4, 22, 18)
}

/** Negative values mean the chosen preset owns this dimension. */
data class Appearance(
    val finish: Finish = Finish.MIDNIGHT,
    val typePercent: Int = 100,
    val radius: Int = -1,
    val inset: Int = -1,
    val opacity: Int = -1,
    val reduceMotion: Boolean = false,
    val speed: Int = 100
) {
    val corner get() = if (radius < 0) finish.radius else radius
    val padding get() = if (inset < 0) finish.inset else inset
    val alpha get() = if (opacity >= 0) opacity / 100f else if (finish == Finish.GLASS) .74f else 1f
    val transitionMs get() = if (reduceMotion) 0 else 18000 / speed

    fun encode(): JSONObject = JSONObject().put("version", 1).put("finish", finish.name)
        .put("typePercent", typePercent).put("radius", radius).put("inset", inset)
        .put("opacity", opacity).put("reduceMotion", reduceMotion).put("speed", speed)

    companion object {
        fun decode(json: JSONObject): Appearance {
            if (json.optInt("version", 1) != 1) return Appearance()
            fun read(key: String, range: IntRange, fallback: Int) =
                json.optInt(key, fallback).takeIf { it in range } ?: fallback
            return Appearance(
                Finish.entries.firstOrNull { it.name == json.optString("finish") } ?: Finish.MIDNIGHT,
                read("typePercent", 90..135, 100), read("radius", 0..40, -1),
                read("inset", 10..26, -1), read("opacity", 60..100, -1),
                json.optBoolean("reduceMotion", false), read("speed", 50..150, 100)
            )
        }
    }
}

internal val LocalStyle = compositionLocalOf { Appearance() }
private val accentNames = listOf("Dusty lavender", "Mauve", "Powder blue", "Sage", "Teal")
private val pastels = listOf(0xFFC2B3DC, 0xFFD4A8BA, 0xFFA8C8E1, 0xFFB1C8B1, 0xFF8FCAC0)
private val inks = listOf(0xFF594273, 0xFF713D54, 0xFF2F536F, 0xFF39513A, 0xFF215752)

internal fun staticColors(finish: Finish, black: Boolean, palette: Int): ColorScheme {
    val canvas = if (black) Color.Black else Color(finish.base)
    val light = canvas.luminance() > .5f
    val text = if (light) Color(0xFF25232B) else Color(0xFFF5EFE4)
    val primary = Color((if (light) inks else pastels)[palette.coerceIn(0, 4)])
    val panel = if (black) Color(Finish.BLACK.card) else Color(finish.card)
    val scheme = if (light) lightColorScheme() else darkColorScheme()
    return scheme.copy(
        background = canvas, surface = canvas, primary = primary, surfaceTint = primary,
        onPrimary = if (light) Color.White else Color(0xFF211F27),
        onSurface = text, onBackground = text, onSurfaceVariant = text,
        surfaceVariant = panel, surfaceContainer = panel, surfaceContainerHigh = panel,
        surfaceContainerHighest = panel, primaryContainer = panel, onPrimaryContainer = primary,
        secondary = if (light) Color(0xFF215752) else Color(0xFF8FCAC0),
        secondaryContainer = panel, onSecondaryContainer = primary
    )
}

@Composable
private fun paletteFor(style: Appearance, black: Boolean, accent: Int): ColorScheme {
    if (!black && style.finish == Finish.DYNAMIC && Build.VERSION.SDK_INT >= 31) {
        val context = LocalContext.current
        return if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    return remember(style.finish, black, accent) { staticColors(style.finish, black, accent) }
}

internal fun typeStyles(style: Appearance): Typography {
    val base = Typography()
    fun TextStyle.adjust(heading: Boolean = false): TextStyle {
        val size = style.typePercent / 100f
        return copy(
            fontSize = (fontSize.value * size).sp, lineHeight = (lineHeight.value * size).sp,
            fontFamily = if (heading && style.finish == Finish.WARM) FontFamily.Serif else FontFamily.SansSerif
        )
    }
    return Typography(
        displayLarge = base.displayLarge.adjust(true), displayMedium = base.displayMedium.adjust(true),
        displaySmall = base.displaySmall.adjust(true), headlineLarge = base.headlineLarge.adjust(true),
        headlineMedium = base.headlineMedium.adjust(true), headlineSmall = base.headlineSmall.adjust(true),
        titleLarge = base.titleLarge.adjust(true), titleMedium = base.titleMedium.adjust(true),
        titleSmall = base.titleSmall.adjust(true), bodyLarge = base.bodyLarge.adjust(),
        bodyMedium = base.bodyMedium.adjust(), bodySmall = base.bodySmall.adjust(),
        labelLarge = base.labelLarge.adjust(), labelMedium = base.labelMedium.adjust(),
        labelSmall = base.labelSmall.adjust()
    )
}

@Composable
private fun ApplyStyle(style: Appearance, scheme: ColorScheme, content: @Composable () -> Unit) {
    val typography = remember(style.typePercent, style.finish) { typeStyles(style) }
    val shapes = remember(style.corner) {
        fun shape(fraction: Float) = RoundedCornerShape((style.corner * fraction).dp)
        Shapes(shape(.25f), shape(.45f), shape(.75f), shape(1f), shape(1.15f))
    }
    CompositionLocalProvider(LocalStyle provides style) {
        MaterialTheme(colorScheme = scheme, shapes = shapes, typography = typography, content = content)
    }
}

@Composable
fun AuviaTheme(state: Workspace, content: @Composable () -> Unit) {
    val scheme = paletteFor(state.appearance, state.black, state.palette)
    val view = LocalView.current
    val window = LocalActivity.current?.window
    val light = scheme.background.luminance() > .5f
    if (window != null) SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
    CompositionLocalProvider(LocalDock provides state.dock) { ApplyStyle(state.appearance, scheme, content) }
}

@Composable
fun AuviaPanel(content: @Composable ColumnScope.() -> Unit) {
    val a = LocalStyle.current
    val colors = MaterialTheme.colorScheme
    val frosted = a.finish == Finish.GLASS
    val aurora = a.finish == Finish.AURORA
    val base = colors.surfaceVariant.copy(alpha = a.alpha)
    val tint = when {
        frosted -> colors.primary.copy(alpha = .08f)
        aurora -> colors.secondary.copy(alpha = .08f)
        else -> Color.Transparent
    }
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = base, border = if (frosted) BorderStroke(1.dp, colors.primary.copy(alpha = .32f)) else null
    ) {
        Column(
            Modifier.background(Brush.linearGradient(listOf(tint, Color.Transparent))).padding(a.padding.dp),
            verticalArrangement = Arrangement.spacedBy((LocalDock.current.gap * .7f).dp), content = content
        )
    }
}

/** A portable preset has no authority, account IDs, prompts, links or executable hooks. */
internal data class ThemeDraft(val style: Appearance, val palette: Int) {
    fun select(finish: Finish) = ThemeDraft(
        style.copy(finish = finish, radius = -1, inset = -1, opacity = -1), finish.tint
    )

    fun applyTo(state: Workspace) = state.copy(
        appearance = style, palette = palette, black = style.finish == Finish.BLACK
    )

    fun encode(): String = JSONObject().put("format", "auvia-theme-1")
        .put("palette", palette).put("style", style.encode()).toString()

    companion object {
        fun current(state: Workspace): ThemeDraft {
            val style = if (state.black) state.appearance.copy(finish = Finish.BLACK) else state.appearance
            return ThemeDraft(style, state.palette)
        }
        fun decode(text: String): ThemeDraft {
            require(text.length in 1..4096)
            val root = JSONObject(text)
            require(root.getString("format") == "auvia-theme-1")
            val palette = root.getInt("palette")
            val values = root.getJSONObject("style")
            require(palette in 0..4 && values.getInt("version") == 1)
            require(Finish.entries.any { it.name == values.getString("finish") })
            return ThemeDraft(Appearance.decode(values), palette)
        }
    }
}

@Composable
fun AppearanceControls(vm: AuviaModel) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val active = ThemeDraft.current(vm.state)
    PreferenceRow("Appearance Studio", active.style.finish.title + " · " + active.style.typePercent + "% text",
        Mark.MOON) { editing = true }
    if (editing) {
        Dialog(
            onDismissRequest = { editing = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            StyleEditor(active, { editing = false }) { chosen ->
                vm.update(chosen.applyTo(vm.state))
                editing = false
            }
        }
    }
}

@Composable
private fun ThemePreview(draft: ThemeDraft, section: Int) {
    val options = draft.style
    ApplyStyle(options, paletteFor(options, options.finish == Finish.BLACK, draft.palette)) {
        val colors = MaterialTheme.colorScheme
        val dock = LocalDock.current
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.background) {
            Column(Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Preview • " + options.finish.title, color = colors.primary,
                    style = MaterialTheme.typography.titleMedium)
                when (section) {
                    1 -> AuviaPanel {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.Palette, null, tint = colors.primary)
                            Text("Accent color", color = colors.primary, style = MaterialTheme.typography.titleMedium)
                        }
                        Surface(shape = MaterialTheme.shapes.medium, color = colors.primary) {
                            Text("Your personal AI", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                color = colors.onPrimary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    2 -> AuviaPanel {
                        Text("Good morning", style = MaterialTheme.typography.titleLarge)
                        Text("What would you like to do today?", style = MaterialTheme.typography.bodyLarge)
                    }
                    3 -> {
                        var current by remember { mutableStateOf(dock.tabs.first().place) }
                        Text("Tap a shortcut to try the transition here.", style = MaterialTheme.typography.bodySmall)
                        FloatingDock(false, current, dock) { current = it }
                    }
                    else -> {
                        AuviaPanel {
                            Text(if (section == 4) "Theme file preview" else "Your personal AI",
                                style = MaterialTheme.typography.titleMedium)
                        }
                        DockPreview(dock)
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleEditor(active: ThemeDraft, cancel: () -> Unit, apply: (ThemeDraft) -> Unit) {
    var encoded by rememberSaveable { mutableStateOf(active.encode()) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    val draft = remember(encoded) { ThemeDraft.decode(encoded) }
    val options = draft.style
    fun setStyle(style: Appearance) { encoded = draft.copy(style = style).encode() }
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            val previewHeight = maxHeight * .38f
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = cancel) { Text("Cancel") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { apply(draft) }) { Text("Apply") }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()) {
                    listOf("Themes", "Colors", "Type & shape", "Motion", "Files").forEachIndexed { index, name ->
                        TextButton(onClick = { section = index }) {
                            Text(name, color = if (section == index) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (section == index) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                key(section) {
                    Column(Modifier.fillMaxWidth().heightIn(max = previewHeight)
                        .verticalScroll(rememberScrollState())) {
                        ThemePreview(draft, section)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f))
                    Column(
                        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Applied • " + active.style.finish.title, style = MaterialTheme.typography.labelLarge)
                        when (section) {
                            0 -> {
                                Text("Choose a theme to preview its default shape and surface.")
                                Finish.entries.forEach { finish ->
                                    Choice(finish.title, options.finish == finish) {
                                        encoded = draft.select(finish).encode()
                                    }
                                }
                                OutlinedButton(onClick = { encoded = ThemeDraft(Appearance(), 0).encode() }) {
                                    Text("Restore defaults")
                                }
                            }
                            1 -> {
                                if (options.finish == Finish.DYNAMIC && Build.VERSION.SDK_INT >= 31) {
                                    Text("Android supplies these colors from your wallpaper and device theme.")
                                } else {
                                    if (options.finish == Finish.DYNAMIC) {
                                        Text("Android 12 or later is required for wallpaper colors. Select a fallback accent.")
                                    }
                                    accentNames.forEachIndexed { i, name ->
                                        Choice(name, i == draft.palette) { encoded = draft.copy(palette = i).encode() }
                                    }
                                }
                            }
                            2 -> {
                                Adjust("Text size", options.typePercent, 90..135, "%") {
                                    setStyle(options.copy(typePercent = it))
                                }
                                Adjust("Corner radius", options.corner, 0..40, " dp") {
                                    setStyle(options.copy(radius = it))
                                }
                                Adjust("Panel padding", options.padding, 10..26, " dp") {
                                    setStyle(options.copy(inset = it))
                                }
                                Adjust("Panel opacity", (options.alpha * 100).roundToInt(), 60..100, "%") {
                                    setStyle(options.copy(opacity = it))
                                }
                            }
                            3 -> {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Reduce motion", Modifier.weight(1f))
                                    Switch(options.reduceMotion, { setStyle(options.copy(reduceMotion = it)) },
                                        Modifier.semantics { contentDescription = "Reduce motion" })
                                }
                                if (!options.reduceMotion) {
                                    Adjust("Navigation speed", options.speed, 50..150, "%") {
                                        setStyle(options.copy(speed = it))
                                    }
                                }
                                Text("Navigation speed affects the icon and label transitions. Android also controls animation scaling.")
                            }
                            else -> ThemeFiles(encoded) { encoded = it }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, action: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = action)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(label)
    }
}

@Composable
internal fun Adjust(label: String, value: Int, limits: IntRange, unit: String, update: (Int) -> Unit) {
    Text("$label  ·  $value$unit")
    Slider(
        value = value.toFloat(), onValueChange = { update(it.roundToInt()) },
        valueRange = limits.first.toFloat()..limits.last.toFloat(),
        modifier = Modifier.semantics { contentDescription = label }
    )
}

@Composable
private fun ThemeFiles(encoded: String, preview: (String) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var status by rememberSaveable { mutableStateOf("") }
    val writer = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            status = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(encoded.toByteArray()) }
                    "Theme file saved."
                }.getOrDefault("Could not save the theme file. Choose a writable location.")
            }
        }
    }
    val reader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(resolver.openInputStream(uri)).bufferedReader().use { input ->
                        val text = StringBuilder()
                        while (text.length <= 4096) {
                            val next = input.read()
                            if (next == -1) break
                            text.append(next.toChar())
                        }
                        ThemeDraft.decode(text.toString()).encode()
                    }
                }.getOrNull()
            }
            status = if (parsed == null) "Could not read this theme. Your current preview is unchanged."
                else {
                    preview(parsed)
                    "Loaded into preview. Apply to use this theme."
                }
        }
    }
    Text("Transfer the preview as an Auvia theme. Only appearance settings are included.")
    OutlinedButton(onClick = { writer.launch("Auvia-theme.json") }) { Text("Export preview") }
    OutlinedButton(onClick = { reader.launch(arrayOf("application/json","text/plain")) }) { Text("Import to preview") }
    if (status.isNotBlank()) Text(status)
}
