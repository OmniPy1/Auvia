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

    @Test fun privateUpdatesUseOnlyPublishedPersonalAssetsAndNeverForwardTokens() {
        fun release(tag: String, name: String, id: Long, draft: Boolean = false, pre: Boolean = false) =
            JSONObject().put("tag_name", tag).put("draft", draft).put("prerelease", pre)
                .put("assets", JSONArray().put(JSONObject().put("name", name)
                    .put("id", id).put("state", "uploaded").put("url", "https://evil.example/steal")))
        val list = JSONArray().put(release("personal-v0.15.0", "Auvia.apk", 99, draft = true))
            .put(release("personal-v0.15.0", "Auvia.apk", 98, pre = true))
            .put(release("candidate-v0.14.7", "Auvia.apk", 97))
            .put(release("personal-v0.14.7", "candidate.apk", 96))
            .put(release("personal-v0.14.7", "Auvia.apk", 95))
        val expected = "https://api.github.com/repos/OmniPy1/Auvia/releases/assets/95"
        assertEquals(expected, privateUpdateAssetUrl(list.toString()))
        assertTrue(privateUpdateAuthAllowed(expected))
        assertFalse(privateUpdateAuthAllowed("https://objects.githubusercontent.com/file"))
        assertFalse(privateUpdateAuthAllowed("https://api.github.com/repos/Other/Auvia/releases/assets/95"))
        assertFalse(privateUpdateAuthAllowed(expected + "?redirect=1"))
        assertFalse(updateHostAllowed("https://github.com:8443/file"))
        assertFalse(updateHostAllowed("https://someone@github.com/file"))
        assertNull(privateUpdateAssetUrl(JSONArray().put(release("personal-v0.14.7", "Auvia.apk", 0)).toString()))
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
