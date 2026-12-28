package dev.auvia

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AppUpdateTest {
    private fun id(name: String, code: Long, cert: String = "aa") = InstallIdentity(name, code, cert)

    @Test fun updateRequiresTheSameAppANewerBuildAndTheSameSignature() {
        val installed = id("dev.auvia", 22)
        assertNull(updateDecision(installed, id("dev.auvia", 23)))
        assertNotNull(updateDecision(installed, id("dev.auvia", 22)))
        assertNotNull(updateDecision(installed, id("dev.auvia.debug", 23)))
        assertNotNull(updateDecision(installed, id("dev.auvia", 30, "bb")))
    }

    @Test fun releaseListAcceptsOnlyAnApkFromGitHub() {
        val row = JSONObject().put("assets", JSONArray()
            .put(JSONObject().put("name", "notes.txt").put("browser_download_url", "https://github.com/OmniPy1/Auvia/releases/download/x/notes.txt"))
            .put(JSONObject().put("name", "Auvia.apk").put("browser_download_url", "https://github.com/OmniPy1/Auvia/releases/download/x/Auvia.apk")))
        assertEquals("https://github.com/OmniPy1/Auvia/releases/download/x/Auvia.apk", releaseApkUrl(JSONArray().put(row).toString()))
        assertNull(releaseApkUrl(JSONArray().put(JSONObject().put("assets", JSONArray()
            .put(JSONObject().put("name", "Auvia.apk").put("browser_download_url", "https://evil.example/Auvia.apk")))).toString()))
        assertEquals("https://objects.githubusercontent.com/file", nextUpdateUrl("https://github.com/OmniPy1/Auvia/releases/download/x/Auvia.apk",
            "https://objects.githubusercontent.com/file"))
        assertNull(nextUpdateUrl("https://github.com/a", "https://evil.example/file"))
        assertFalse(updateHostAllowed("http://github.com/a"))
    }
}
