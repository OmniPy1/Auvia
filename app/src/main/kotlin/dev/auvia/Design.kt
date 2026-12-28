package dev.auvia

import androidx.activity.compose.LocalActivity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription

enum class Finish(
    val title: String, val base: Long, val card: Long, val tint: Int, val radius: Int, val inset: Int
) {
    LIGHT("Pure Light", 0xFFFAF9F5, 0xFFF0EEE6, 5, 18, 18),
    MIDNIGHT("Midnight Dark", 0xFF0B0B0B, 0xFF202020, 5, 17, 14),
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
    val speed: Int = 100,
    val highContrast: Boolean = false
) {
    val corner get() = if (radius < 0) finish.radius else radius
    val padding get() = if (inset < 0) finish.inset else inset
    val alpha get() = if (highContrast) 1f else if (opacity >= 0) opacity / 100f else if (finish == Finish.GLASS) .74f else 1f
    val transitionMs get() = if (reduceMotion) 0 else 18000 / speed

    fun encode(): JSONObject = JSONObject().put("version", 1).put("finish", finish.name)
        .put("typePercent", typePercent).put("radius", radius).put("inset", inset)
        .put("opacity", opacity).put("reduceMotion", reduceMotion).put("speed", speed).put("highContrast", highContrast)

    companion object {
        fun decode(json: JSONObject): Appearance {
            if (json.optInt("version", 1) != 1) return Appearance()
            fun read(key: String, range: IntRange, fallback: Int) =
                json.optInt(key, fallback).takeIf { it in range } ?: fallback
            return Appearance(
                Finish.entries.firstOrNull { it.name == json.optString("finish") } ?: Finish.MIDNIGHT,
                read("typePercent", 90..135, 100), read("radius", 0..40, -1),
                read("inset", 10..26, -1), read("opacity", 60..100, -1),
                json.optBoolean("reduceMotion", false), read("speed", 50..150, 100),
                json.optBoolean("highContrast", false)
            )
        }
    }
}

internal val LocalStyle = compositionLocalOf { Appearance() }
internal val accentNames = listOf("Dusty lavender", "Mauve", "Powder blue", "Sage", "Teal", "Terracotta")
internal val pastels = listOf(0xFFC2B3DC, 0xFFD4A8BA, 0xFFA8C8E1, 0xFFB1C8B1, 0xFF8FCAC0, 0xFFF0A17E)
internal val inks = listOf(0xFF594273, 0xFF713D54, 0xFF2F536F, 0xFF39513A, 0xFF215752, 0xFF963E21)

internal fun staticColors(finish: Finish, black: Boolean, palette: Int): ColorScheme {
    val canvas = if (black) Color.Black else Color(finish.base)
    val light = canvas.luminance() > .5f
    val text = if (light) Color(0xFF25232B) else Color(0xFFF3F2F0)
    val primary = Color((if (light) inks else pastels)[palette.coerceIn(0, 5)])
    val panel = if (black) Color(Finish.BLACK.card) else Color(finish.card)
    val scheme = if (light) lightColorScheme() else darkColorScheme()
    val secondary = Color((if (light) inks else pastels)[if (palette == 4) 2 else 4])
    val tertiary = Color((if (light) inks else pastels)[if (palette == 1) 3 else 1])
    val ink = if (light) Color.White else Color(0xFF211F27)
    fun Color.wash(over: Color, amount: Float) = copy(alpha = amount).compositeOver(over)
    return scheme.copy(
        background = canvas, surface = canvas, primary = primary, surfaceTint = primary,
        onPrimary = ink, onSecondary = ink, onTertiary = ink,
        onSurface = text, onBackground = text, onSurfaceVariant = text.wash(panel, .87f),
        surfaceVariant = panel, surfaceContainer = panel,
        surfaceContainerLowest = canvas, surfaceContainerLow = panel.wash(canvas, .60f),
        surfaceContainerHigh = primary.wash(panel, .035f),
        surfaceContainerHighest = if (finish == Finish.MIDNIGHT && !black) Color(0xFF2E2E2E) else primary.wash(panel, .065f),
        primaryContainer = primary.wash(panel, .08f), onPrimaryContainer = text,
        secondary = secondary, secondaryContainer = secondary.wash(panel, .10f), onSecondaryContainer = text,
        tertiary = tertiary, tertiaryContainer = tertiary.wash(panel, .10f), onTertiaryContainer = text,
        outline = text.wash(panel, .62f), outlineVariant = text.wash(panel, .19f),
        inverseSurface = text, inverseOnSurface = canvas,
        inversePrimary = Color((if (light) pastels else inks)[palette.coerceIn(0,5)]),
        scrim = Color.Black
    )
}

internal fun strongerContrast(base: ColorScheme): ColorScheme {
    val light = base.background.luminance() > .5f
    val ink = if (light) Color.Black else Color.White
    val fill = if (light) Color.White else Color.Black
    fun accent(color: Color) = ink.copy(alpha = .41f).compositeOver(color)
    return base.copy(
        surface = fill, background = fill, surfaceContainerLowest = fill,
        onSurface = ink, onSurfaceVariant = ink, onBackground = ink,
        primary = accent(base.primary), secondary = accent(base.secondary), tertiary = accent(base.tertiary),
        onPrimary = fill, onSecondary = fill, onTertiary = fill,
        onPrimaryContainer = ink, onSecondaryContainer = ink, onTertiaryContainer = ink,
        outline = ink, outlineVariant = ink.copy(alpha = .54f).compositeOver(fill)
    )
}

@Composable
private fun paletteFor(style: Appearance, black: Boolean, accent: Int): ColorScheme {
    val base = if (!black && style.finish == Finish.DYNAMIC && Build.VERSION.SDK_INT >= 31) {
        val context = LocalContext.current
        if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else remember(style.finish, black, accent) { staticColors(style.finish, black, accent) }
    return if (style.highContrast) strongerContrast(base) else base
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
        displaySmall = base.displaySmall.adjust(true), headlineLarge = base.headlineLarge.adjust(true).copy(fontFamily = FontFamily.Serif),
        headlineMedium = base.headlineMedium.adjust(true).copy(fontFamily = FontFamily.Serif), headlineSmall = base.headlineSmall.adjust(true),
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
    val frosted = !a.highContrast && a.finish == Finish.GLASS
    val aurora = !a.highContrast && a.finish == Finish.AURORA
    val base = colors.surfaceVariant.copy(alpha = a.alpha)
    val tint = when {
        frosted -> colors.primary.copy(alpha = .08f)
        aurora -> colors.secondary.copy(alpha = .08f)
        else -> Color.Transparent
    }
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = base, border = when {
            a.highContrast -> BorderStroke(1.dp, colors.outlineVariant)
            frosted -> BorderStroke(1.dp, colors.primary.copy(alpha = .32f))
            else -> null
        }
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
            require(palette in 0..5 && values.getInt("version") == 1)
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
            Box {
                ThemeWash(Modifier.matchParentSize())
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
                            Text(if (section == 4) "Theme file preview" else if (section == 5) "My themes" else "Your personal AI",
                                style = MaterialTheme.typography.titleMedium)
                        }
                        DockPreview(dock)
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun ThemeWash(modifier: Modifier) {
    val style = LocalStyle.current
    val colors = MaterialTheme.colorScheme
    val loop = rememberInfiniteTransition(label = "Theme preview")
    val shift by loop.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(8400, easing = LinearEasing), RepeatMode.Reverse),
        label = "Theme wash"
    )
    if (style.reduceMotion || style.highContrast) return
    Canvas(modifier) {
        val radius = size.minDimension * .55f
        drawCircle(colors.primary.copy(alpha = .12f), radius,
            Offset(size.width * (.15f + .7f * shift), size.height * .32f))
        drawCircle(colors.secondary.copy(alpha = .10f), radius * .72f,
            Offset(size.width * (.82f - .5f * shift), size.height * .72f))
    }
}

@Composable
private fun MotionSample(reduced: Boolean) {
    var play by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(play, reduced) {
        if (reduced) progress.snapTo(1f)
        else {
            progress.snapTo(0f)
            progress.animateTo(1f, spring(dampingRatio = .75f, stiffness = Spring.StiffnessMedium))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            Modifier.fillMaxWidth().graphicsLayer {
                val left = 1f - progress.value
                translationY = 18.dp.toPx() * left
                alpha = 1f - left * .45f
                scaleX = 1f - .04f * left
                scaleY = scaleX
            },
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = .12f)
        ) {
            Text("Page motion", Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                style = MaterialTheme.typography.titleMedium)
        }
        if (reduced) Text("Held still while reduce motion is on.")
        else TextButton(onClick = { play++ }) { Text("Replay motion") }
    }
}

@Composable
private fun StyleEditor(active: ThemeDraft, cancel: () -> Unit, apply: (ThemeDraft) -> Unit) {
    var encoded by rememberSaveable { mutableStateOf(active.encode()) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    val draft = remember(encoded) { ThemeDraft.decode(encoded) }
    val options = draft.style
    fun setStyle(style: Appearance) { encoded = draft.copy(style = style).encode() }
    Surface(Modifier.fillMaxSize().enterPage("appearance")) {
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
                SectionTabs(listOf("Themes", "Colors", "Type & shape", "Motion", "Files", "My themes"), section) { section = it }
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
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Higher contrast", Modifier.weight(1f))
                                    Switch(options.highContrast, { setStyle(options.copy(highContrast = it)) },
                                        Modifier.semantics { contentDescription = "Higher contrast" })
                                }
                                if (options.highContrast) {
                                    Text("Solid surfaces, stronger controls and clearer outlines. Your transparency setting is preserved.")
                                } else {
                                    Adjust("Panel opacity", (options.alpha * 100).roundToInt(), 60..100, "%") {
                                        setStyle(options.copy(opacity = it))
                                    }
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
                                MotionSample(options.reduceMotion)
                            }
                            4 -> ThemeFiles(encoded) { encoded = it }
                            5 -> ThemeLibrary(draft) { encoded = it.encode() }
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
        Modifier.fillMaxWidth().softChoice(selected, role = Role.RadioButton, onClick = action)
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
        modifier = Modifier.semantics { contentDescription = label; stateDescription = value.toString() + unit }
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
                    require(uri.scheme == "content")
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
                    require(uri.scheme == "content")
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
    OutlinedButton(onClick = {
        runCatching { writer.launch("Auvia-theme.json") }.onFailure { status = "No document picker is available." }
    }) { Text("Export preview") }
    OutlinedButton(onClick = {
        runCatching { reader.launch(arrayOf("application/json","text/plain")) }
            .onFailure { status = "No document picker is available." }
    }) { Text("Import to preview") }
    if (status.isNotBlank()) Text(status)
}

internal data class SavedLook(val name: String, val theme: ThemeDraft) {
    init {
        require(name == name.trim() && name.isNotEmpty() && name.length <= 40 &&
            name.none { it.isISOControl() })
    }
}

internal data class ThemeShelf(val entries: List<SavedLook> = emptyList()) {
    init {
        require(entries.size <= 24)
        require(entries.map { it.name.lowercase() }.distinct().size == entries.size)
    }
    fun add(item: SavedLook) = ThemeShelf(listOf(item) + entries)
    fun drop(item: SavedLook) = ThemeShelf(entries - item)
    fun encode() = JSONObject().put("version", 1).put("items", JSONArray().apply {
        entries.forEach { put(JSONObject().put("name", it.name).put("theme", it.theme.encode())) }
    }).toString()

    companion object {
        fun decode(raw: String?): ThemeShelf {
            if (raw == null) return ThemeShelf()
            require(raw.length <= 65536)
            val body = JSONObject(raw)
            require(body.getInt("version") == 1)
            val values = body.getJSONArray("items")
            require(values.length() <= 24)
            return ThemeShelf(List(values.length()) { i ->
                val item = values.getJSONObject(i)
                SavedLook(item.getString("name"), ThemeDraft.decode(item.getString("theme")))
            })
        }
    }
}

// Include an expected-value check so concurrent editor instances cannot silently replace a newer list.
private val shelfLock = Mutex()

@Composable
private fun ThemeLibrary(draft: ThemeDraft, preview: (ThemeDraft) -> Unit) {
    val context = LocalContext.current.applicationContext
    val vault = remember(context) { SealedRecord(context, "themes_v1", "auvia.themes.v1") }
    val scope = rememberCoroutineScope()
    var shelf by remember { mutableStateOf<ThemeShelf?>(null) }
    var name by remember { mutableStateOf("") }
    var removal by remember { mutableStateOf<SavedLook?>(null) }
    var saving by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }

    LaunchedEffect(revision) {
        status = "Loading themes…"
        try {
            shelf = shelfLock.withLock { ThemeShelf.decode(vault.read()) }
            status = ""
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = "Your saved themes could not be opened. Unlock this device and retry."
        }
    }

    fun write(next: ThemeShelf, saved: Boolean) {
        if (saving) return
        val expected = shelf ?: return
        saving = true
        scope.launch {
            try {
                shelfLock.withLock {
                    check(ThemeShelf.decode(vault.read()) == expected)
                    vault.write(next.encode())
                }
                shelf = next
                if (saved) name = ""
                status = if (saved) "Saved on this device." else "Removed from My themes."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                shelf = null
                status = "Change could not be confirmed. Reload the list before retrying."
            } finally {
                saving = false
            }
        }
    }

    Text("Save the preview on this device. Tap a saved theme to preview it, then choose Apply to use it. Cancel keeps saved copies.")
    if (status.isNotEmpty()) Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    val current = shelf
    if (current == null) {
        TextButton(onClick = { revision++ }) { Text("Reload themes") }
        return
    }
    val clean = name.trim()
    val duplicate = current.entries.any { it.name.lowercase() == clean.lowercase() }
    OutlinedTextField(name, { if (it.length <= 40 && it.none { c -> c.isISOControl() }) name = it },
        modifier = Modifier.fillMaxWidth(), label = { Text("Name this theme") }, shape = fieldShape(),
        enabled = !saving, singleLine = true, isError = duplicate)
    if (duplicate) Text("Choose a different name to keep both versions.")
    if (current.entries.size == 24) Text("Remove a saved theme to make space.")
    OutlinedButton(enabled = !saving && current.entries.size < 24 && clean.isNotEmpty() && !duplicate,
        onClick = { write(current.add(SavedLook(clean, draft)), true) }) {
        Text("Save preview  ·  " + current.entries.size + "/24")
    }
    current.entries.forEach { item ->
        val sample = item.theme
        val colors = paletteFor(sample.style, sample.style.finish == Finish.BLACK, sample.palette)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).softTap(enabled = !saving, role = Role.Button,
                onClickLabel = "Preview " + item.name,
                onClick = { preview(sample); status = "Previewing " + item.name + ". Apply to use it." })
                .heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = colors.surfaceContainer,
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = .45f))) {
                    Icon(Icons.Rounded.Palette, null, Modifier.padding(8.dp), tint = colors.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                    Text(sample.style.finish.title + " · " + sample.style.typePercent + "% text",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            IconButton(onClick = { removal = item }, enabled = !saving) {
                Icon(Icons.Rounded.Delete, "Remove " + item.name)
            }
        }
    }
    removal?.let { item ->
        ActionSheet(scrollBody = true, onDismissRequest = { removal = null }, title = { Text("Remove " + item.name + "?") },
            text = { Text("Your current appearance and preview will stay unchanged.") },
            confirmButton = { TextButton(onClick = { removal = null; write(current.drop(item), false) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removal = null }) { Text("Keep") } })
    }
}
