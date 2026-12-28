package dev.auvia

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal val setupTabs = listOf("Welcome", "Look", "Dock", "Voice", "Stay", "Begin")

/** Ambient loop length. Zero means the backdrop holds still. */
internal fun setupCycleMs(transitionMs: Int): Int =
    if (transitionMs <= 0) 0 else (transitionMs * 100).coerceIn(12_000, 24_000)

/** Finish beat before the assistant. Reduced motion stays short. */
internal fun arrivalMs(transitionMs: Int): Int = if (transitionMs <= 0) 640 else 2_760

@Composable
internal fun FirstRun(vm: AuviaModel) {
    val colors = MaterialTheme.colorScheme
    val style = LocalStyle.current
    val ms = style.transitionMs
    val pager = rememberPagerState { setupTabs.size }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var arriving by rememberSaveable { mutableStateOf(false) }
    val arrival = remember { Animatable(0f) }
    fun finish() {
        vm.finishIntro()
    }
    LaunchedEffect(arriving) {
        if (!arriving) return@LaunchedEffect
        if (vm.state.dock.haptics) {
            val code = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
                else HapticFeedbackConstants.CONTEXT_CLICK
            view.performHapticFeedback(code)
        }
        arrival.snapTo(0f)
        arrival.animateTo(1f, tween(arrivalMs(ms), easing = LinearEasing))
        finish()
    }
    fun go(index: Int) {
        if (arriving) return
        val next = index.coerceIn(0, setupTabs.lastIndex)
        scope.launch {
            if (ms == 0) pager.scrollToPage(next) else pager.animateScrollToPage(next)
        }
    }
    BackHandler {
        if (arriving) finish() else if (pager.currentPage > 0) go(pager.currentPage - 1)
    }
    val settled = pager.currentPage + pager.currentPageOffsetFraction
    val ink = setupInk(style, vm.state.palette, colors.primary)
    val played = if (arriving) arrival.value else 0f
    val leave = easeInOut(((played - if (ms == 0) .68f else .86f) / if (ms == 0) .32f else .14f).coerceIn(0f, 1f))
    val chrome by animateFloatAsState(
        if (arriving) 0f else 1f,
        if (ms == 0) snap() else tween(420),
        label = "Setup exit"
    )
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = if (arriving) 1f - leave else 1f }
            .background(colors.surface).testTag("first-run")
    ) {
        SetupField(settled, ink)
        Box(
            Modifier.fillMaxSize().safeDrawingPadding().graphicsLayer { alpha = chrome },
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxHeight().fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)
            ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                beyondViewportPageCount = 1,
                userScrollEnabled = !arriving,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pager,
                    snapAnimationSpec = if (ms == 0) snap() else spring(.86f, Spring.StiffnessMediumLow),
                    snapPositionalThreshold = .28f
                )
            ) { page ->
                Box(Modifier.fillMaxSize().clipToBounds()) {
                    when (page) {
                        0 -> WelcomeStep()
                        1 -> LookStep(vm)
                        2 -> DockStep(vm)
                        3 -> VoiceStep(vm)
                        4 -> StayStep(vm)
                        else -> BeginStep(vm)
                    }
                }
            }
            val last = pager.currentPage == pager.pageCount - 1
            val label = if (last) "Open Auvia" else "Continue"
            Button(
                onClick = { if (last) arriving = true else go(pager.currentPage + 1) },
                enabled = !arriving,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("setup-continue"),
                shape = RoundedCornerShape(style.corner.dp)
            ) {
                AnimatedContent(
                    label,
                    transitionSpec = {
                        if (ms == 0) fadeIn(snap()) togetherWith fadeOut(snap())
                        else fadeIn(tween(ms)) togetherWith fadeOut(tween((ms / 2).coerceAtLeast(1)))
                    },
                    label = "Setup action"
                ) { Text(it) }
            }
            Spacer(Modifier.height(10.dp))
            SetupTabs(pager) { go(it) }
            Spacer(Modifier.height(4.dp))
            }
        }
        if (arriving) {
            Arrival(
                played = played,
                ink = ink,
                greeting = openingLine(vm.state.persona?.greeting, vm.profile.name),
                dock = vm.state.dock,
                onDevice = vm.localOnly,
                reduced = ms == 0,
                corner = style.corner,
                onSkip = ::finish
            )
        }
    }
}

@Composable
private fun SetupField(settled: Float, ink: Color) {
    val colors = MaterialTheme.colorScheme
    val style = LocalStyle.current
    val ms = style.transitionMs
    val still = ms == 0
    val cycle = setupCycleMs(ms).takeIf { it > 0 } ?: 20_000
    val loop = rememberInfiniteTransition(label = "Setup field")
    val spin by loop.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(cycle, easing = LinearEasing)),
        label = "Setup turn"
    )
    val turn = if (still) 0f else spin
    Canvas(Modifier.fillMaxSize()) {
        val welcome = (1f - settled.coerceIn(0f, 1f)).coerceIn(0f, 1f)
        val breathe = if (still) 1f else .5f + .5f * sin(turn * (2.0 * PI).toFloat())
        val cy = size.height * (.16f - .09f * welcome)
        val radius = size.minDimension * (.34f - .08f * welcome) * (.97f + .03f * breathe)
        val origin = Offset(size.width / 2f, cy)
        drawRect(
            Brush.radialGradient(
                listOf(ink.copy(alpha = .22f * (.45f + .55f * welcome)), Color.Transparent),
                center = Offset(size.width * (.58f + .03f * sin(turn * 6.2f)), cy),
                radius = radius * 1.85f
            )
        )
        drawRect(
            Brush.radialGradient(
                listOf(colors.secondary.copy(alpha = .12f * (.4f + .6f * welcome)), Color.Transparent),
                center = Offset(size.width * (.30f - .025f * sin(turn * 4.1f)), cy + radius * .2f),
                radius = radius * 1.25f
            )
        )
        drawCircle(
            Brush.radialGradient(
                listOf(ink.copy(alpha = .34f * (.5f + .5f * welcome)), ink.copy(alpha = .05f), Color.Transparent),
                center = origin,
                radius = radius * 1.05f
            ),
            radius = radius * 1.05f,
            center = origin
        )
        rays(origin, radius, if (still) -18f else turn * 26f, turn, breathe, ink, .55f + .25f * welcome)
        val cover = .34f - .26f * welcome
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                (cover - .08f).coerceAtLeast(0f) to colors.surface.copy(alpha = .18f),
                cover to colors.surface.copy(alpha = .94f),
                (cover + .08f).coerceAtMost(1f) to colors.surface,
                1f to colors.surface
            )
        )
    }
}

private fun setupInk(style: Appearance, palette: Int, primary: Color): Color {
    val brand = style.finish == Finish.MIDNIGHT && palette == Finish.MIDNIGHT.tint && !style.highContrast
    return if (brand) Color(0xFFD97D5D) else primary
}

private fun DrawScope.rays(
    origin: Offset, radius: Float, spin: Float, turn: Float, bloom: Float, ink: Color, alpha: Float
) {
    repeat(14) { i ->
        val sway = .82f + .18f * sin(turn * (2.0 * PI).toFloat() + i * .7f)
        rotate(i * 360f / 14f + spin, origin) {
            val reach = radius * (.74f + (i % 3) * .08f)
            var previous = 0f
            repeat(7) { step ->
                val t = (step + 1) / 7f
                val fade = (1f - t) * (1f - t)
                drawLine(
                    ink.copy(alpha = (alpha * fade * sway).coerceIn(0f, 1f)),
                    origin - Offset(0f, reach * previous),
                    origin - Offset(0f, reach * t),
                    strokeWidth = radius * .1f * (1.08f - t) * (.8f + .2f * bloom),
                    cap = StrokeCap.Round
                )
                previous = t
            }
        }
    }
    repeat(14) { i ->
        val angle = (i + .5f) * (PI.toFloat() * 2f / 14f) - turn * 1.6f
        val dist = radius * (.36f + .04f * bloom)
        drawCircle(
            ink.copy(alpha = alpha * .28f),
            radius * .016f,
            origin + Offset(sin(angle) * dist, -cos(angle) * dist)
        )
    }
    drawCircle(ink.copy(alpha = (alpha * .9f).coerceIn(0f, 1f)), radius * .09f * (.9f + .1f * bloom), origin)
    drawCircle(Color.White.copy(alpha = (alpha * .42f).coerceIn(0f, 1f)), radius * .028f, origin)
}

@Composable
private fun WelcomeStep() {
    val ms = LocalStyle.current.transitionMs
    val bloom = remember { Animatable(if (ms > 0) 0f else 1f) }
    LaunchedEffect(ms) {
        if (ms == 0) bloom.snapTo(1f) else bloom.animateTo(1f, tween((ms * 3).coerceAtLeast(1)))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Spacer(Modifier.height((this@BoxWithConstraints.maxHeight * .04f).coerceIn(8.dp, 22.dp)))
            Text(
                "Auvia",
                Modifier.graphicsLayer {
                    alpha = bloom.value
                    translationY = (1f - bloom.value) * 18.dp.toPx()
                }.semantics { heading() },
                fontFamily = FontFamily.Serif,
                style = MaterialTheme.typography.displaySmall
            )
            Text(
                "Your chats, notes and keys stay on this phone. There is no Auvia server.",
                Modifier.graphicsLayer { alpha = bloom.value },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(Modifier.height(2.dp))
            Capability(Icons.Rounded.Bookmarks, "Notes and files", "Search, edit and keep documents on this device. Nothing is uploaded for you.")
            Capability(Icons.Rounded.Mic, "Voice on this phone", "Listen and speak with the visuals and voices you choose next. Playback stays here.")
            Capability(Icons.Rounded.AutoAwesome, "Tools when you ask", "Connectors, labs and workflows stay off until you open them. Each one can be changed later.")
        }
    }
}

@Composable
private fun LookStep(vm: AuviaModel) {
    val colors = MaterialTheme.colorScheme
    val look = ThemeDraft.current(vm.state)
    val light = colors.background.luminance() > .5f
    val ms = LocalStyle.current.transitionMs
    fun apply(style: Appearance) {
        vm.update(ThemeDraft(style, vm.state.palette).applyTo(vm.state))
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StepTitle("Make it yours", "Every finish in Auvia is here. This is saved on the phone and can be changed later.", compact = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Finish.entries.forEach { finish ->
                val selected = look.style.finish == finish
                Surface(
                    Modifier.softChoice(selected, Role.RadioButton) {
                        vm.update(look.select(finish).applyTo(vm.state))
                    },
                    shape = RoundedCornerShape(50),
                    color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
                    border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant.copy(alpha = .45f))
                ) {
                    Text(
                        finish.title,
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = if (selected) colors.primary else colors.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }
        Text("Accent", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            accentNames.forEachIndexed { index, name ->
                val selected = vm.state.palette == index
                val swatch = Color((if (light) inks else pastels)[index])
                val size by animateFloatAsState(
                    if (selected) 26f else 18f,
                    if (ms == 0) snap() else spring(.82f, Spring.StiffnessMediumLow),
                    label = "Accent size"
                )
                Box(
                    Modifier.size(36.dp).testTag("setup-accent-" + index)
                        .semantics { contentDescription = name }
                        .softChoice(selected, Role.RadioButton) { vm.update(vm.state.copy(palette = index)) },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.size(size.dp).clip(CircleShape).background(swatch).then(
                            if (selected) Modifier.border(2.dp, colors.onSurface, CircleShape) else Modifier
                        )
                    )
                }
            }
        }
        Text(
            accentNames[vm.state.palette.coerceIn(0, accentNames.lastIndex)],
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Text("Text", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(100 to "Standard", 115 to "Large", 130 to "Larger").forEach { (percent, title) ->
                val selected = look.style.typePercent == percent
                Surface(
                    Modifier.softChoice(selected, Role.RadioButton) { apply(look.style.copy(typePercent = percent)) },
                    shape = RoundedCornerShape(50),
                    color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
                    border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant.copy(alpha = .45f))
                ) {
                    Text(
                        title,
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = if (selected) colors.primary else colors.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
        ToggleCard("High contrast", "Stronger text and controls. The rest of the finish stays the same.", look.style.highContrast) {
            apply(look.style.copy(highContrast = it))
        }
        ToggleCard("Reduce motion", "Holds the backdrop, pages and previews still.", look.style.reduceMotion) {
            apply(look.style.copy(reduceMotion = it))
        }
    }
}

@Composable
private fun DockStep(vm: AuviaModel) {
    val dock = vm.state.dock
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
        ) {
        StepTitle("Where you land", "Choose the first screen and how the bar looks. Dragging this preview will not move the setup.")
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                dock.tabs.forEach { tab ->
                    val selected = dock.start == tab.place
                    Column(
                        Modifier.weight(1f).heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .then(if (selected && dock.capsule) Modifier.background(colors.primary.copy(alpha = .14f)) else Modifier)
                            .softChoice(selected, Role.RadioButton) {
                                vm.update(vm.state.copy(dock = dock.copy(start = tab.place)))
                            }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            tab.mark.vector,
                            contentDescription = null,
                            tint = if (selected) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(dock.iconSize.dp)
                        )
                        if (dock.labels) {
                            Text(
                                tab.place.title,
                                color = if (selected) colors.primary else colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
        Text(
            "Opens on " + dock.start.title,
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        ToggleCard("Show names", "Labels sit under the icons when they fit.", dock.labels) {
            vm.update(vm.state.copy(dock = dock.copy(labels = it)))
        }
        ToggleCard("Haptics", "A short tap when you change screens.", dock.haptics) {
            vm.update(vm.state.copy(dock = dock.copy(haptics = it)))
        }
        }
    }
}

@Composable
private fun VoiceStep(vm: AuviaModel) {
    val voice = vm.state.voice
    val colors = MaterialTheme.colorScheme
    fun edit(next: VoicePrefs) = vm.update(vm.state.copy(voice = next))
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        StepTitle("How Auvia sounds", "The glow, captions and spoken replies are saved with your other voice settings.")
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            if (voice.showVisual) VoiceGraphic(voice, VoicePhase.PREVIEW, height = 108.dp)
            else Text("Visual is off", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Text("Look", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VoiceLook.entries.forEach { look ->
                val selected = voice.look == look
                Surface(
                    Modifier.softChoice(selected, Role.RadioButton) { edit(voice.copy(look = look)) },
                    shape = RoundedCornerShape(50),
                    color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
                    border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant.copy(alpha = .45f))
                ) {
                    Text(
                        look.title,
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        color = if (selected) colors.primary else colors.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
        ToggleCard("Animated visual", "The visual moves while Auvia speaks. Turn this off for a quiet screen.", voice.showVisual) {
            edit(voice.copy(showVisual = it))
        }
        ToggleCard("Read replies aloud", "Regular answers can play through the selected voice.", voice.readReplies) {
            edit(voice.copy(readReplies = it))
        }
        ToggleCard("Live captions", "Show the words while you speak and while Auvia answers.", voice.liveTranscript) {
            edit(voice.copy(liveTranscript = it))
        }
    }
}

@Composable
private fun StayStep(vm: AuviaModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StepTitle(
            "Nothing leaves\nuntil you ask",
            "Notes and on-device models need no account. Each online provider uses its own key, encrypted on this phone."
        )
        ChoiceCard(
            "On this phone",
            "Chat, notes and local models stay here. Online models stay off until you turn them on.",
            vm.localOnly
        ) { if (!vm.localOnly) vm.setLocal(true) }
        ChoiceCard(
            "Online when I choose",
            "You can add a key later. Auvia still asks before any message is sent.",
            !vm.localOnly
        ) { if (vm.localOnly) vm.setLocal(false) }
        ToggleCard(
            "Block unverified charges",
            "Direct provider pricing is unverified. Keep this on to block those requests.",
            vm.state.freeOnly
        ) { vm.update(vm.state.copy(freeOnly = it)) }
    }
}

@Composable
private fun BeginStep(vm: AuviaModel) {
    val look = ThemeDraft.current(vm.state)
    val dock = vm.state.dock
    val voice = vm.state.voice
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StepTitle("Ready on this phone", "These choices are already saved. Voice, connectors and the dock can all be changed later. Nothing was sent.")
        val rows = listOf(
            "Look" to look.style.finish.title + " · " + accentNames[vm.state.palette.coerceIn(0, accentNames.lastIndex)],
            "Text" to if (look.style.typePercent <= 100) "Standard" else if (look.style.typePercent < 125) "Large" else "Larger",
            "Motion" to if (look.style.reduceMotion) "Held still" else "Full motion",
            "Opens on" to dock.start.title + if (dock.labels) " · names on" else " · icons only",
            "Voice" to voice.look.title + if (voice.showVisual) " · visual on" else " · visual off",
            "Models" to if (vm.localOnly) "On this phone" else "Online when you choose",
            "Paid models" to if (vm.state.freeOnly) "Blocked" else "Reviewed before each send"
        )
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(vertical = 2.dp)) {
                rows.forEachIndexed { index, (label, value) ->
                    if (index > 0) HorizontalDivider(
                        Modifier.padding(horizontal = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .35f)
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            label,
                            Modifier.width(108.dp),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
private fun Capability(icon: ImageVector, title: String, detail: String) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .94f)
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun StepTitle(title: String, detail: String, compact: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)) {
        Text(
            title,
            Modifier.semantics { heading() },
            fontFamily = FontFamily.Serif,
            style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium
        )
        Text(
            detail,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
private fun ChoiceCard(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ms = LocalStyle.current.transitionMs
    val lift by animateFloatAsState(
        if (selected) 1f else 0f,
        if (ms == 0) snap() else spring(.8f, Spring.StiffnessMediumLow),
        label = "Choice"
    )
    Surface(
        Modifier.fillMaxWidth().softChoice(selected, Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke((1 + lift).dp, if (selected) colors.primary else colors.outlineVariant.copy(alpha = .5f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = if (selected) colors.primary else colors.onSurface, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ToggleCard(title: String, detail: String, value: Boolean, onValue: (Boolean) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().softSwitch(value, onValue).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(value, onCheckedChange = null)
        }
    }
}

@Composable
private fun SetupTabs(pager: PagerState, select: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ms = LocalStyle.current.transitionMs
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val count = setupTabs.size
    val position = pager.currentPage + pager.currentPageOffsetFraction
    val dragging = pager.isScrollInProgress
    val target = position.coerceIn(0f, (count - 1).toFloat())
    val marker by animateFloatAsState(
        target,
        if (ms == 0 || dragging) snap() else spring(.82f, Spring.StiffnessMediumLow),
        label = "Setup tab"
    )
    val scope = rememberCoroutineScope()
    Surface(
        Modifier.fillMaxWidth().pointerInput(pager, rtl, ms) {
            detectHorizontalDragGestures(
                onHorizontalDrag = { change, amount ->
                    change.consume()
                    pager.dispatchRawDelta(if (rtl) amount else -amount)
                },
                onDragEnd = {
                    val fraction = pager.currentPageOffsetFraction
                    val page = when {
                        fraction > .18f -> pager.currentPage + 1
                        fraction < -.18f -> pager.currentPage - 1
                        else -> pager.currentPage
                    }.coerceIn(0, pager.pageCount - 1)
                    scope.launch {
                        if (ms == 0) pager.scrollToPage(page) else pager.animateScrollToPage(page)
                    }
                }
            )
        },
        shape = RoundedCornerShape(50),
        color = colors.surfaceContainerLow
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            val visual = if (rtl) (count - 1) - marker else marker
            Canvas(Modifier.matchParentSize()) {
                val slot = size.width / count
                val width = slot - 6.dp.toPx()
                val left = slot * visual + 3.dp.toPx()
                drawRoundRect(
                    colors.primary.copy(alpha = .16f),
                    Offset(left, 4.dp.toPx()),
                    Size(width, size.height - 8.dp.toPx()),
                    CornerRadius(size.height / 2f)
                )
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                setupTabs.forEachIndexed { index, label ->
                    val active = index == target.roundToInt().coerceIn(0, count - 1)
                    BoxWithConstraints(
                        Modifier.weight(1f).heightIn(min = 52.dp).softChoice(active, Role.Tab) { select(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        val density = LocalDensity.current
                        val font = with(density) {
                            (maxWidth.toPx().coerceAtLeast(1f) / 5.15f).coerceIn(8.dp.toPx(), 12.5.dp.toPx()).toSp()
                        }
                        Text(
                            label,
                            color = if (active) colors.primary else colors.onSurfaceVariant,
                            fontSize = font,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            lineHeight = font
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Arrival(
    played: Float,
    ink: Color,
    greeting: String,
    dock: DockPrefs,
    onDevice: Boolean,
    reduced: Boolean,
    corner: Int,
    onSkip: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val p = played
    val burst = if (reduced) 1f else easeOut((p / .30f).coerceIn(0f, 1f))
    val titleIn = easeOut((if (reduced) p / .22f else (p - .10f) / .24f).coerceIn(0f, 1f))
    val lineIn = easeOut((if (reduced) p / .28f else (p - .24f) / .22f).coerceIn(0f, 1f))
    val hand = easeInOut((if (reduced) (p - .24f) / .34f else (p - .40f) / .32f).coerceIn(0f, 1f))
    val chrome = easeInOut((if (reduced) (p - .28f) / .30f else (p - .52f) / .26f).coerceIn(0f, 1f))
    val dockIn = easeInOut((if (reduced) (p - .34f) / .26f else (p - .62f) / .22f).coerceIn(0f, 1f))
    val veil = easeOut((p / if (reduced) .16f else .10f).coerceIn(0f, 1f))
    val markScale = if (reduced) 1f else easePop(burst).coerceIn(0f, 1.12f) * blend(1.72f, 1f, hand)
    val tray = (corner * 1.55f).dp
    Box(
        Modifier.fillMaxSize().testTag("setup-arrival")
            .pointerInput(onSkip) { detectTapGestures { onSkip() } }
            .semantics { contentDescription = "Welcome. You're ready." }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil }.background(colors.surface))
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = veil * (1f - hand * .85f) }) {
            val focus = Offset(size.width / 2f, size.height * blend(.38f, .46f, hand))
            val glow = size.minDimension * blend(.62f, .2f, hand) * blend(.3f, 1f, burst)
            drawCircle(
                Brush.radialGradient(
                    listOf(ink.copy(alpha = .38f * burst), Color.Transparent),
                    center = focus,
                    radius = glow
                ),
                radius = glow,
                center = focus
            )
            if (!reduced) {
                repeat(3) { ring ->
                    val local = ((burst - ring * .1f) / .75f).coerceIn(0f, 1f)
                    if (local <= 0f) return@repeat
                    drawCircle(
                        ink.copy(alpha = (1f - local) * .2f),
                        radius = size.minDimension * (.1f + local * (.46f + ring * .06f)),
                        center = focus,
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
            }
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            GhostHeader(Modifier.graphicsLayer { alpha = chrome })
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    Modifier.matchParentSize().graphicsLayer { alpha = chrome }.clip(
                        RoundedCornerShape(topStart = tray, topEnd = tray)
                    ).background(colors.surfaceContainerLow)
                )
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = dock.margin.dp), contentAlignment = Alignment.Center) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                Canvas(
                                    Modifier.matchParentSize().graphicsLayer {
                                        val scale = markScale.coerceAtLeast(.01f)
                                        scaleX = scale
                                        scaleY = scale
                                        alpha = burst.coerceIn(0f, 1f)
                                    }
                                ) {
                                    val grow = if (reduced) 1f else burst
                                    val spin = if (reduced) 0f else (1f - burst) * -32f * (1f - hand)
                                    val r = size.minDimension / 2f
                                    repeat(14) { i ->
                                        val reach = (.94f - ((i * 11) % 7) * .033f) * blend(.58f, 1f, grow)
                                        rotate(i * 360f / 14f + spin, center) {
                                            drawLine(
                                                ink,
                                                center,
                                                center - Offset(0f, reach * r),
                                                strokeWidth = r * .145f,
                                                cap = StrokeCap.Round
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 18.dp).graphicsLayer {
                                        alpha = hand
                                        val settle = blend(.96f, 1f, hand)
                                        scaleX = settle
                                        scaleY = settle
                                    },
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        greeting,
                                        fontFamily = FontFamily.Serif,
                                        style = MaterialTheme.typography.headlineSmall,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(28.dp))
                                    Row(
                                        Modifier.background(colors.onSurface.copy(alpha = .075f), CircleShape)
                                            .padding(horizontal = 16.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Give me ideas", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                                Column(
                                    Modifier.widthIn(max = 360.dp).drawWithoutResize().graphicsLayer {
                                        alpha = titleIn * (1f - hand)
                                        translationY = (1f - titleIn) * 14.dp.toPx()
                                    },
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        "Welcome",
                                        fontFamily = FontFamily.Serif,
                                        style = MaterialTheme.typography.displaySmall,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "You're ready.",
                                        Modifier.graphicsLayer { alpha = lineIn },
                                        style = MaterialTheme.typography.titleMedium,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        "Auvia is yours.",
                                        Modifier.graphicsLayer { alpha = lineIn },
                                        color = colors.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyLarge,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                    GhostComposer(onDevice, Modifier.padding(horizontal = dock.margin.dp).graphicsLayer { alpha = chrome })
                }
            }
            if (!dock.fullChat) GhostDock(dock, Modifier.graphicsLayer { alpha = dockIn })
        }
    }
}

@Composable
private fun GhostHeader(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val fill = colors.surfaceContainerHighest
    Row(
        modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Menu, contentDescription = null)
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Search, contentDescription = null)
            }
            Box(Modifier.size(48.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Settings, contentDescription = null)
            }
            Box(Modifier.size(48.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(colors.primary.copy(alpha = .16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null, Modifier.size(20.dp), tint = colors.primary)
                }
            }
        }
    }
}

@Composable
private fun GhostComposer(onDevice: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(),
        color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(30.dp),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .56f))
    ) {
        Row(Modifier.padding(horizontal = 5.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(40.dp).background(colors.onSurface.copy(alpha = .075f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.onSurface.copy(alpha = .9f))
                }
            }
            Text(
                "Ask Auvia",
                Modifier.weight(1f).padding(horizontal = 6.dp),
                color = colors.onSurface.copy(alpha = .66f),
                maxLines = 1,
                style = MaterialTheme.typography.bodyLarge
            )
            Box(
                Modifier.size(40.dp).background(colors.onSurface.copy(alpha = .075f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (onDevice) Icons.Rounded.Layers else Icons.Rounded.CloudQueue,
                    contentDescription = null,
                    tint = colors.onSurface.copy(alpha = .84f)
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier.size(40.dp).background(colors.onSurface, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                val ink = colors.surface
                Canvas(Modifier.size(22.dp)) {
                    val unit = size.width / 6f
                    listOf(.09f, .87f, 2.15f, 1.12f, .10f).forEachIndexed { i, h ->
                        val x = center.x + (i - 2) * unit
                        drawLine(
                            ink,
                            Offset(x, center.y - unit * h),
                            Offset(x, center.y + unit * h),
                            strokeWidth = unit * .4f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
        }
    }
}

@Composable
private fun GhostDock(dock: DockPrefs, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val style = LocalStyle.current
    val selectedInk = if (dock.capsule && !style.highContrast) colors.onSurface else colors.primary
    Box(modifier.fillMaxWidth().background(colors.surfaceContainerLow), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                .widthIn(max = (dock.tabs.size * 80).dp)
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                dock.tabs.forEach { tab ->
                    val selected = dock.start == tab.place
                    Column(
                        Modifier.weight(1f).heightIn(min = 48.dp).then(
                            if (selected && dock.capsule) Modifier.background(
                                colors.onSurface.copy(alpha = (if (style.highContrast) .18f else .08f) * style.alpha),
                                RoundedCornerShape(50)
                            ) else Modifier
                        ).padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            if (selected) tab.mark.vector else tab.mark.outline,
                            contentDescription = null,
                            modifier = Modifier.size(dock.iconSize.dp),
                            tint = if (selected) selectedInk else colors.onSurface.copy(alpha = .59f)
                        )
                        if (dock.labels) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                tab.place.title,
                                color = if (selected) selectedInk else colors.onSurface.copy(alpha = .59f),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.drawWithoutResize(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(0, 0) {
        placeable.placeRelative(-placeable.width / 2, -placeable.height / 2)
    }
}

private fun easeOut(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    val inv = 1f - x
    return 1f - inv * inv * inv
}

private fun easeInOut(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return if (x < .5f) 4f * x * x * x else {
        val y = -2f * x + 2f
        1f - (y * y * y) / 2f
    }
}

private fun easePop(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    val c1 = 1.55f
    val c3 = c1 + 1f
    return 1f + c3 * (x - 1f) * (x - 1f) * (x - 1f) + c1 * (x - 1f) * (x - 1f)
}

private fun blend(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction.coerceIn(0f, 1f)

