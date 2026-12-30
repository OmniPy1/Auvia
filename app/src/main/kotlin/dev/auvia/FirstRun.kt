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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal val setupTabs = listOf("Welcome", "Look", "Dock", "Voice", "Stay", "Begin")

/** Ambient loop length. Zero means the backdrop holds still. */
internal fun setupCycleMs(transitionMs: Int): Int =
    if (transitionMs <= 0) 0 else (transitionMs * 100).coerceIn(12_000, 24_000)

/** Finish beat before the assistant. Reduced motion stays short. */
internal fun arrivalMs(transitionMs: Int): Int = if (transitionMs <= 0) 640 else 2_760

// Measured in root pixels, including system insets and any side navigation rail.
internal val LocalArrivalTarget = compositionLocalOf<MutableState<BackdropAnchor?>?> { null }

// Position the illustration lower without overlapping the scrolling controls.
internal const val SETUP_BACKDROP_CENTER = .64f
internal const val SETUP_BACKDROP_RADIUS = .30f
internal fun arrivalTravel(progress: Float, reduced: Boolean): Float =
    if (reduced) 1f else easeInOut((progress - .20f) / .40f)

/** Exactly hit the measured destination before the cover begins revealing it. */
internal fun arrivalAnchor(start: BackdropAnchor, finish: BackdropAnchor,
                           progress: Float, reduced: Boolean): BackdropAnchor {
    // Reduced motion has a still source and destination, never intermediate motion.
    if (reduced) return if (progress < .20f) start else finish
    val hand = arrivalTravel(progress, false)
    if (hand <= 0f) return start
    if (hand >= 1f) return finish
    return BackdropAnchor(
        start.center + (finish.center - start.center) * hand,
        start.radius + (finish.radius - start.radius) * hand,
        start.width + (finish.width - start.width) * hand
    )
}

internal fun setupBandDp(height: Float): Float =
    (height * .175f).coerceIn(40f, 146f).coerceAtMost(height * .21f)

internal fun arrivalOpacity(p: Float, reduced: Boolean): Float {
    val reveal = if (reduced) .58f else .62f
    return easeOut(p / .16f) * (1f - easeInOut((p - reveal) / (1f - reveal)))
}

internal fun welcomeOpacity(p: Float): Float = easeOut((p - .09f) / .16f) *
    (1f - easeInOut((p - .40f) / .19f))

/** Cover setup first, mount the real destination once, then uncover it in place. */
@Composable
internal fun SetupHost(vm: AuviaModel, workspace: @Composable () -> Unit) {
    val view = LocalView.current
    var opening by rememberSaveable { mutableStateOf(false) }
    var skipRequested by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (opening && vm.introduced) .55f else 0f) }
    val target = remember { mutableStateOf<BackdropAnchor?>(null) }
    val source = remember { mutableStateOf<BackdropAnchor?>(null) }
    val ms = effectiveAppearance(vm.state.appearance, LocalSystemReducedMotion.current).transitionMs
    val cycle = setupCycleMs(ms)
    // One clock remains alive across setup, arrival and Home. Reduced motion is static.
    val turn: State<Float> = if (cycle > 0) rememberInfiniteTransition(label = "Auvia backdrop").animateFloat(
        0f, 1f, infiniteRepeatable(tween(cycle, easing = LinearEasing)), label = "Backdrop turn"
    ) else remember { mutableStateOf(0f) }
    fun skip() {
        if (vm.introduced) opening = false else skipRequested = true
    }
    LaunchedEffect(opening, vm.loaded) {
        if (!opening || !vm.loaded) return@LaunchedEffect
        if (!vm.introduced) {
            if (vm.state.dock.haptics) {
                view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30)
                    HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
            }
            progress.animateTo(.20f, tween(arrivalMs(ms) / 5, easing = LinearEasing))
            if (!vm.finishIntroAndPersist()) {
                progress.snapTo(0f)
                opening = false
                return@LaunchedEffect
            }
        }
        if (skipRequested) {
            opening = false
            return@LaunchedEffect
        }
        // Give Home a bounded chance to report its real anchor. Other start
        // pages (or a saved conversation) may not contain an empty-Chat mark.
        withFrameNanos { }
        if (vm.state.dock.start == Place.CHAT) repeat(3) {
            if (target.value == null) withFrameNanos { }
        }
        progress.animateTo(1f, tween((arrivalMs(ms) * (1f - progress.value)).roundToInt(), easing = LinearEasing))
        opening = false
    }
    CompositionLocalProvider(LocalBackdropTurn provides turn) {
        Box(Modifier.fillMaxSize()) {
        if (vm.loaded && vm.introduced) {
            CompositionLocalProvider(LocalArrivalTarget provides if (opening) target else null) {
                Box(if (opening) Modifier.clearAndSetSemantics { } else Modifier) { workspace() }
            }
        } else if (vm.loaded) {
            AuviaTheme(vm.state) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface) {
                    FirstRun(vm, source, showArtwork = !opening) { skipRequested = false; opening = true }
                }
            }
        }
        if (!vm.loaded) AuviaTheme(vm.state) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                val art = brandArtwork()
                val highContrast = LocalStyle.current.highContrast
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawBrandArtwork(art, center, 28.dp.toPx(), size.width, turn.value, highContrast)
                    }
                    if (vm.storage != "Opening workspace…") Text(vm.storage,
                        Modifier.align(Alignment.BottomCenter).padding(24.dp),
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
            }
        }
        if (opening && vm.loaded) {
            BackHandler { skip() }
            AuviaTheme(vm.state) {
                Arrival(progress.asState(), source, target, ms == 0, ::skip)
            }
        }
    }
    }
}

@Composable
private fun FirstRun(vm: AuviaModel, source: MutableState<BackdropAnchor?>,
                     showArtwork: Boolean, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val style = LocalStyle.current
    val ms = style.transitionMs
    val pager = rememberPagerState { setupTabs.size }
    val scope = rememberCoroutineScope()
    fun go(index: Int) {
        val next = index.coerceIn(0, setupTabs.lastIndex)
        scope.launch {
            if (ms == 0) pager.scrollToPage(next) else pager.animateScrollToPage(next, animationSpec = spring(.75f, Spring.StiffnessMedium))
        }
    }
    BackHandler {
        if (pager.currentPage > 0) go(pager.currentPage - 1)
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.surface).testTag("first-run").safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        val band = setupBandDp(maxHeight.value).dp
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize()) {
            SetupField(Modifier.fillMaxWidth().height(band).testTag("setup-field")
                .onGloballyPositioned { coordinates ->
                    val bounds = coordinates.boundsInRoot()
                    source.value = BackdropAnchor(Offset(bounds.center.x, bounds.top + bounds.height * SETUP_BACKDROP_CENTER),
                        minOf(bounds.width, bounds.height) * SETUP_BACKDROP_RADIUS, bounds.width)
                }, showArtwork = showArtwork)
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 22.dp).clipToBounds(),
                beyondViewportPageCount = 1,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pager,
                    snapAnimationSpec = if (ms == 0) snap() else spring(.75f, Spring.StiffnessMedium),
                    snapPositionalThreshold = .28f
                )
            ) { page ->
                Box(Modifier.fillMaxSize().clipToBounds().graphicsLayer {
                    if (ms > 0) {
                        val distance = kotlin.math.abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                        alpha = 1f - distance * .42f
                        scaleX = 1f - .02f * distance
                        scaleY = scaleX
                    }
                }) {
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
            Spacer(Modifier.height(10.dp))
            if (vm.notice.isNotBlank()) Text(vm.notice, Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = colors.error)
            val last = pager.currentPage == pager.pageCount - 1
            val label = if (last) "Open Auvia" else "Continue"
            Button(
                onClick = { if (last) onOpen() else go(pager.currentPage + 1) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).heightIn(min = 52.dp).testTag("setup-continue"),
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
            SetupTabs(pager, vm.state.dock) { go(it) }
        }
    }
}

@Composable
private fun SetupField(modifier: Modifier, showArtwork: Boolean) {
    val art = brandArtwork()
    val turn = LocalBackdropTurn.current
    val highContrast = LocalStyle.current.highContrast
    Canvas(modifier) {
        if (!showArtwork) return@Canvas
        drawBrandArtwork(art, Offset(center.x, size.height * SETUP_BACKDROP_CENTER),
            size.minDimension * SETUP_BACKDROP_RADIUS, size.width, turn?.value ?: 0f, highContrast)
    }
}

@Composable
private fun WelcomeStep() {
    val ms = LocalStyle.current.transitionMs
    val bloom = remember { Animatable(if (ms > 0) 0f else 1f) }
    LaunchedEffect(ms) {
        if (ms == 0) bloom.snapTo(1f) else bloom.animateTo(1f, tween((ms * 3).coerceAtLeast(1)))
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Auvia",
                Modifier.graphicsLayer {
                    alpha = bloom.value
                    translationY = (1f - bloom.value) * 18.dp.toPx()
                }.semantics { heading() },
                fontFamily = FontFamily.SansSerif,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.displaySmall
            )
            Text(
                "Your chats, notes and keys stay on this phone. There is no Auvia server.",
                Modifier.graphicsLayer { alpha = bloom.value },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(Modifier.height(2.dp))
            Capability(Icons.Rounded.Bookmarks, "Notes and files", "Search and edit files on your device.")
            Capability(Icons.Rounded.Mic, "Voice on this phone", "Choose a voice and see live captions.")
            Capability(Icons.Rounded.AutoAwesome, "Tools when you ask", "Choose which connectors and tools to use.")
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
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 520.dp || maxWidth < 300.dp
        val waveform = if (compact) 62.dp else 108.dp
        val scroll = rememberScrollState()
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
        ) {
            StepTitle("How Auvia sounds", "Choose the animation, captions and spoken replies.", compact)
            Box(Modifier.fillMaxWidth().height(waveform), contentAlignment = Alignment.Center) {
                if (voice.showVisual) VoiceGraphic(voice, VoicePhase.PREVIEW, height = waveform)
                else Text("Visual is off", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Text("Look", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            Modifier.heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 10.dp),
                            color = if (selected) colors.primary else colors.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            ToggleCard("Ask by voice", "Send questions right away. Searches may open Google. Charges may apply.", voice.voiceAutoSend) {
                edit(voice.copy(voiceAutoSend = it))
            }
            ToggleCard("Animated visual", "Show motion while Auvia speaks.", voice.showVisual) {
                edit(voice.copy(showVisual = it))
            }
            ToggleCard("Read replies aloud", "Regular answers can play through the selected voice.", voice.readReplies) {
                edit(voice.copy(readReplies = it))
            }
            ToggleCard("Live captions", "Show the words while you speak and while Auvia answers.", voice.liveTranscript) {
                edit(voice.copy(liveTranscript = it))
            }
        }
        if (scroll.canScrollForward) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(18.dp).background(
                Brush.verticalGradient(listOf(Color.Transparent, colors.surface))))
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
            "Choose how\nyou connect",
            "Notes and on-device models need no account. Each online provider uses its own key, encrypted on this phone."
        )
        ChoiceCard(
            "On this phone",
            "Local chat stays here. Online models stay off. Explicit live lookups can still use the internet.",
            vm.localOnly
        ) { if (!vm.localOnly) vm.setLocal(true) }
        ChoiceCard(
            "Online when I choose",
            "You can add a key later. Typed messages get a review. You can change automatic voice sending in Voice.",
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
            "Voice send" to if (voice.voiceAutoSend) "Send automatically" else "Review online",
            "Paid models" to if (vm.state.freeOnly) "Blocked" else "Charges may apply"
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
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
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
            fontFamily = FontFamily.SansSerif,
            color = MaterialTheme.colorScheme.onSurface,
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

// The six setup destinations share Home’s icon family, hit areas, haptics and moving indicator.
internal val setupItems = listOf(
    Shortcut(Place.CHAT, Mark.CHAT), Shortcut(Place.STUDIO, Mark.SPARK),
    Shortcut(Place.LAYOUT, Mark.GRID), Shortcut(Place.VOICE, Mark.MIC),
    Shortcut(Place.IDENTITY, Mark.LOCK), Shortcut(Place.CENTER, Mark.HOME)
)

@Composable
private fun SetupTabs(pager: PagerState, dock: DockPrefs, select: (Int) -> Unit) {
    val prefs = remember(dock) { dock.copy(tabs = setupItems, labels = false, start = Place.CHAT) }
    val titles = remember { setupItems.map { it.place }.zip(setupTabs).toMap() }
    CompositionLocalProvider(LocalDockTitles provides titles) {
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center) {
            FloatingDock(false, setupItems[pager.currentPage].place, prefs) { place ->
                select(setupItems.indexOfFirst { it.place == place })
            }
        }
    }
}

@Composable
private fun Arrival(
    progress: State<Float>, source: State<BackdropAnchor?>, target: State<BackdropAnchor?>,
    reduced: Boolean, onSkip: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val art = brandArtwork()
    val turn = LocalBackdropTurn.current
    val highContrast = LocalStyle.current.highContrast
    val skip by rememberUpdatedState(onSkip)
    Box(Modifier.fillMaxSize().testTag("setup-arrival")
        .pointerInput(Unit) { detectTapGestures { skip() } }
        .semantics {
            contentDescription = "Welcome. You're ready."
            onClick("Skip welcome") { skip(); true }
        }) {
        // Fade the surface directly instead of allocating a full-screen offscreen
        // alpha texture. This is the sole visible mark until the Home anchor takes over.
        Canvas(Modifier.fillMaxSize()) {
            val p = progress.value
            val cover = arrivalOpacity(p, reduced)
            if (cover > 0f) drawRect(colors.surface, alpha = cover)
            val start = source.value ?: BackdropAnchor(Offset(center.x, size.height * .19f), 34.dp.toPx(), size.width)
            val destination = target.value
            val finish = destination ?: BackdropAnchor(Offset(center.x, size.height * .40f), 24.dp.toPx(), size.width)
            val anchor = arrivalAnchor(start, finish, p, reduced)
            // Non-Chat start destinations do not have a counterpart to take over;
            // fade the mark with the cover there instead of dropping it abruptly.
            val markAlpha = if (destination == null && p > .20f) cover else 1f
            drawBrandArtwork(art, anchor.center, anchor.radius, anchor.width,
                turn?.value ?: 0f, highContrast, alpha = markAlpha)
        }
        Column(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 20.dp)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = welcomeOpacity(progress.value)
                translationY = 48.dp.toPx()
            }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Welcome", color = colors.onSurface, fontFamily = FontFamily.SansSerif,
                style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            Text("You're ready.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
        }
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


