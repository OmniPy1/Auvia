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
                    .put("id", id).put("state", "uploaded").put("size", 1024).put("digest", "sha256:" + "a".repeat(64))
                    .put("url", "https://evil.example/steal")))
        val list = JSONArray().put(release("personal-v0.15.0", "Auvia.apk", 99, draft = true))
            .put(release("personal-v0.15.0", "Auvia.apk", 98, pre = true))
            .put(release("candidate-v0.14.7", "Auvia.apk", 97))
            .put(release("personal-v0.14.6", "candidate.apk", 96))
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

    @Test fun personalAssetSelectionUsesNewestVersionAndRejectsUnverifiedMetadata() {
        fun row(tag: String, id: Long, bytes: Long = 100, digest: String = "sha256:" + "a".repeat(64)) =
            JSONObject().put("tag_name", tag).put("draft", false).put("prerelease", false)
                .put("assets", JSONArray().put(JSONObject().put("name", "Auvia.apk").put("state", "uploaded")
                    .put("id", id).put("size", bytes).put("digest", digest)))
        val unordered = JSONArray().put(row("personal-v0.19.9", 1)).put(row("personal-v0.20.0", 2))
        assertEquals(PersonalVersion(0, 20, 0), privateUpdateAsset(unordered.toString())?.version)
        assertTrue(privateUpdateAsset(unordered.toString())?.url?.endsWith("/2") == true)
        assertNull(privateUpdateAsset(unordered.toString(), PersonalVersion(0, 20, 0)))
        assertNull(privateUpdateAsset(JSONArray().put(row("personal-v0.20.0", 3, digest = "")).toString()))
        assertNull(privateUpdateAsset(JSONArray().put(row("personal-v0.20.0", 3, bytes = Long.MAX_VALUE)).toString()))
        assertNull(privateUpdateAsset(JSONArray().put(row("personal-v0.20.0", 3)).put(row("personal-v0.20.0", 4)).toString()))
        assertNull(personalVersion("0.999999999999.1"))
    }

    @Test fun verifiedTransferRejectsTruncatedAlteredAndOversizedFiles() = kotlinx.coroutines.runBlocking {
        val data = "synthetic update".toByteArray()
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        val asset = PrivateUpdateAsset("https://api.github.com/repos/OmniPy1/Auvia/releases/assets/1", PersonalVersion(0, 20, 0), data.size.toLong(), hash)
        val out = java.io.ByteArrayOutputStream()
        copyUpdateBytes(data.inputStream(), out, asset)
        assertArrayEquals(data, out.toByteArray())
        for (bad in listOf(data.copyOf(data.size - 1), data.copyOf(data.size + 1), data.copyOf().also { it[0] = 0 })) {
            assertTrue(runCatching { copyUpdateBytes(bad.inputStream(), java.io.ByteArrayOutputStream(), asset) }.isFailure)
        }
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
