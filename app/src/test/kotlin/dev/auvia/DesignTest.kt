package dev.auvia

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DesignTest {
    @Test fun setupGivesArtworkRoomAndHandsOffUnderFullCover() {
        for (height in listOf(260f, 600f, 940f, 1600f)) {
            assertTrue(setupBandDp(height) in 40f..minOf(146f, height * .21f))
        }
        for (reduced in listOf(false, true)) {
            assertEquals(0f, arrivalOpacity(0f, reduced), .001f)
            assertEquals(1f, arrivalOpacity(.20f, reduced), .001f)
            var previous = 1f
            for (step in 200..1000) {
                val t = step / 1000f
                val alpha = arrivalOpacity(t, reduced)
                assertTrue(alpha in 0f..previous)
                if (alpha < .99f) assertTrue(welcomeOpacity(t) < .01f)
                previous = alpha
            }
            assertEquals(0f, previous, .001f)
        }
    }

    @Test fun presetRoundTripPreservesUnrelatedState() {
        val state = Workspace(notes = listOf("Private note"), events = listOf("Saved"), model = "Test")
        val old = ThemeDraft.current(state)
        assertEquals(10, Finish.entries.size)
        Finish.entries.forEach { finish ->
            val draft = old.select(finish)
            assertEquals(draft, ThemeDraft.decode(draft.encode()))
            assertFalse(draft.encode().contains("Private note"))
            val changed = draft.applyTo(state)
            assertEquals(state.notes, changed.notes)
            assertEquals(state.events, changed.events)
            assertEquals(state.model, changed.model)
            assertEquals(finish == Finish.BLACK, changed.black)
            assertEquals(changed, Workspace.decode(changed.encode()))
        }
    }

    @Test fun geometryAndTimingSurviveSettingsSerialization() {
        val style = Appearance(Finish.WARM, 115, 26, 16, 73, false, 120)
        val decoded = Appearance.decode(style.encode())
        assertEquals(26, decoded.corner)
        assertEquals(16, decoded.padding)
        assertEquals(.73f, decoded.alpha, 0.001f)
        assertEquals(115, decoded.typePercent)
        assertEquals(150, decoded.transitionMs)
        assertEquals(0, decoded.copy(reduceMotion = true).transitionMs)
        assertEquals(Appearance(), Appearance.decode(JSONObject().put("speed",0)
            .put("typePercent",999).put("radius",100).put("opacity",1).put("inset",0)))
        assertEquals(Appearance(), Appearance.decode(style.encode().put("version", 99)))
    }

    @Test fun approvedBackdropMotionReachesHomeBeforeReveal() {
        assertTrue(SETUP_BACKDROP_CENTER > .5f)
        assertTrue(SETUP_BACKDROP_CENTER + SETUP_BACKDROP_RADIUS <= 1f)
        assertEquals(0f, arrivalTravel(.20f, false), .001f)
        assertEquals(1f, arrivalTravel(.60f, false), .001f)
        assertEquals(1f, arrivalTravel(0f, true), .001f)
        var previous = 0f
        for (step in 0..100) {
            val position = arrivalTravel(step / 100f, false)
            assertTrue(position in previous..1f)
            previous = position
        }
        for (lane in 0..2) for (step in 0..64) {
            val x = step / 64f
            assertEquals(backdropWaveY(x, 0f, lane), backdropWaveY(x, 1f, lane), .001f)
            assertTrue(backdropWaveY(x, .3f, lane) in -1f..1f)
        }
        assertTrue(kotlin.math.abs(backdropWaveY(.25f, 0f, 0) -
            backdropWaveY(.25f, .25f, 0)) > .1f)
    }

    @Test fun handoffUsesExactMeasuredAnchorsAndReducedMotionNeverInterpolates() {
        val start = BackdropAnchor(Offset(200f, 90f), 42f, 400f)
        val home = BackdropAnchor(Offset(174f, 320f), 24f, 348f)
        assertEquals(start, arrivalAnchor(start, home, 0f, false))
        assertEquals(start, arrivalAnchor(start, home, .20f, false))
        val middle = arrivalAnchor(start, home, .40f, false)
        assertEquals(187f, middle.center.x, .001f)
        assertEquals(205f, middle.center.y, .001f)
        assertEquals(33f, middle.radius, .001f)
        assertEquals(374f, middle.width, .001f)
        for (step in 60..100) assertEquals(home, arrivalAnchor(start, home, step / 100f, false))
        assertEquals(start, arrivalAnchor(start, home, .19f, true))
        assertEquals(home, arrivalAnchor(start, home, .20f, true))
        assertEquals(home, arrivalAnchor(start, home, .80f, true))
    }

    @Test fun setupBackdropFollowsMotionSetting() {
        assertEquals(0, setupCycleMs(0))
        assertEquals(0, setupCycleMs(-1))
        assertEquals(18000, setupCycleMs(180))
        assertEquals(12000, setupCycleMs(1))
        assertEquals(24000, setupCycleMs(10_000))
        assertEquals(listOf("Welcome", "Look", "Dock", "Voice", "Stay", "Begin"), setupTabs)
        assertEquals(640, arrivalMs(0))
        assertEquals(640, arrivalMs(-4))
        assertEquals(2760, arrivalMs(180))
        assertEquals("Good evening", openingLine("Good evening", "Ada"))
        assertEquals("Warm wishes, Ada", openingLine(null, " Ada "))
        assertEquals("Warm wishes, Ada", openingLine("  ", "Ada"))
        assertEquals(openingLine(null, ""), openingLine(" ", "  "))
    }

    @Test fun malformedImportsAreRejected() {
        assertTrue(runCatching { ThemeDraft.decode("{}") }.isFailure)
        val template = JSONObject(ThemeDraft(Appearance(), 1).encode())
        assertTrue(runCatching { ThemeDraft.decode(template.put("palette", 22).toString()) }.isFailure)
        assertTrue(runCatching { ThemeDraft.decode(template.toString() + " ".repeat(4096)) }.isFailure)
    }

    @Test fun staticTextAndControlsMeetMinimumContrast() {
        fun contrast(a: Color, b: Color): Float {
            val l1 = a.luminance()
            val l2 = b.luminance()
            return (maxOf(l1, l2) + .05f) / (minOf(l1, l2) + .05f)
        }
        Finish.entries.forEach { finish ->
            for (i in 0..5) {
                val scheme = staticColors(finish, finish == Finish.BLACK, i)
                listOf(scheme.surface, scheme.surfaceVariant).forEach { bg ->
                    listOf(scheme.onSurface, scheme.primary, scheme.secondary).forEach { fg ->
                        assertTrue("$finish $i $fg on $bg", contrast(fg,bg) >= 4.5f)
                    }
                }
                assertTrue(contrast(scheme.onPrimary, scheme.primary) >= 4.5f)
                if (finish == Finish.BLACK) assertEquals(Color.Black, scheme.background)
            }
        }
    }

    @Test fun savedThemesAreBoundedAndDoNotTransferIdentity() {
        val state = Workspace(notes = listOf("private"), model = "private", summary = "private")
        val item = SavedLook("Dusk", ThemeDraft.current(state))
        val shelf = ThemeShelf().add(item)
        assertFalse(shelf.encode().contains("private"))
        assertEquals(shelf, ThemeShelf.decode(shelf.encode()))
        assertEquals(ThemeShelf(), shelf.drop(item))
        assertTrue(runCatching { shelf.add(item.copy(name = "dUsk")) }.isFailure)
        assertTrue(runCatching { SavedLook(" ",item.theme) }.isFailure)
        val full = ThemeShelf(List(24) { item.copy(name = "Look " + it) })
        assertTrue(runCatching { full.add(item) }.isFailure)
        assertTrue(runCatching { ThemeShelf.decode("""{"version":2,"items":[]}""") }.isFailure)
    }

    @Test fun higherContrastKeepsStoredOpacityAndReducesGlareAcrossStaticPresets() {
        val glass = Appearance(Finish.GLASS, opacity = 65, highContrast = true)
        val restored = Appearance.decode(glass.encode())
        assertEquals(1f, restored.alpha, .001f)
        assertEquals(.65f, restored.copy(highContrast = false).alpha, .001f)
        assertFalse(Appearance.decode(JSONObject()).highContrast)
        Finish.entries.forEach { finish ->
            for (i in 0..5) {
                val scheme = strongerContrast(staticColors(finish, finish == Finish.BLACK, i))
                for (text in listOf(scheme.primary, scheme.secondary, scheme.onSurface, scheme.onSurfaceVariant)) {
                    for (bg in listOf(scheme.surface, scheme.surfaceContainerHighest, scheme.surfaceVariant)) {
                        val a = text.luminance()
                        val b = bg.luminance()
                        assertTrue("$finish $i", (maxOf(a,b) + .05f) / (minOf(a,b) + .05f) >= 7f)
                    }
                }
            }
        }
    }
}

