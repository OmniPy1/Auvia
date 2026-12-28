package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class SettingGuideTest {
    @Test fun everyScreenExceptStudioIsListed() {
        assertEquals(Place.entries.toSet() - Place.STUDIO, placesInSettings())
        assertTrue(settingCatalog.all { it.place in placesInSettings() })
        assertTrue(settingCatalog.all { guide -> guide.place in guide.section.places })
        assertEquals(Place.MODELS, settingGuides("free listings").single().place)
        assertEquals(Place.CONNECTORS, settingGuides("gmail").single().place)
        assertTrue(appearanceSearch("reduce motion"))
        assertTrue(placeSearchText(Place.LAYOUT).contains("Navigation & layout"))
        assertFalse(appearanceSearch(""))
    }

    @Test fun searchFindsChatToolsAndReminders() {
        assertTrue(settingGuides("weather").any { it.place == Place.CHAT && it.title == "Weather forecast" })
        assertEquals(Place.CHAT, settingGuides("score").single().place)
        assertTrue(settingGuides("reminder").any { it.place == Place.ACTIVITY && it.title == "Draft reminder" })
        assertTrue(settingGuides("widget").any { it.place == Place.ACTIVITY })
        assertTrue(settingGuides("").isEmpty())
        assertTrue(settingGuides("   ").isEmpty())
        assertTrue(settingGuides("no-such-control").isEmpty())
    }
}
