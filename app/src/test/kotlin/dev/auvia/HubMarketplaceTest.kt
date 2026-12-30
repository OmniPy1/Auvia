package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HubMarketplaceTest {
    private val repo = "Publisher/Model-GGUF"
    private val sha = "a".repeat(40)
    private val digest = "b".repeat(64)
    private fun details(filename: String = "Model-Q4_K_M.gguf", license: String = "apache-2.0",
                        gated: Any = false, size: Long = 500_000_000L, hash: String = digest) =
        JSONObject().put("id", repo).put("sha", sha).put("gated", gated)
            .put("pipeline_tag", "text-generation").put("cardData", JSONObject().put("license", license))
            .put("siblings", org.json.JSONArray().put(JSONObject().put("rfilename", filename).put("size", size)
                .put("lfs", JSONObject().put("sha256", hash).put("size", size)))).toString()

    @Test fun searchSendsOnlyReviewedTermsToOfficialCatalog() {
        val url = hubSearchUrl("Qwen 3 + tiny")
        assertEquals("huggingface.co", url.host)
        assertEquals("/api/models", url.encodedPath)
        assertEquals("Qwen 3 + tiny", url.queryParameter("search"))
        assertEquals("gguf", url.queryParameter("filter"))
        assertEquals(HUB_RESULTS.toString(), url.queryParameter("limit"))
        assertTrue(runCatching { hubSearchUrl("bad\nquery") }.isFailure)
    }

    @Test fun searchFiltersPrivateGatedAndMalformedRepositories() {
        val raw = """[
            {"id":"Publisher/Model-GGUF","tags":["license:mit"],"downloads":42},
            {"id":"Publisher/Private","private":true},
            {"id":"Publisher/Gated","gated":"auto"},
            {"id":"../evil"},
            {"id":"Publisher/Model-GGUF"}
        ]"""
        val rows = parseHubListings(raw)
        assertEquals(1, rows.size)
        assertEquals("mit", rows.single().license)
        assertEquals(42L, rows.single().downloads)
        assertEquals("/api/models/Publisher/Model-GGUF", hubInfoUrl(repo).encodedPath)
    }

    @Test fun verifiedFileMetadataPinsRevisionHashSizeAndLicense() {
        val detail = parseHubDetails(repo, details())
        assertTrue(detail.eligible)
        val file = detail.files.single()
        assertEquals("Q4_K_M", file.quant)
        val item = requireNotNull(detail.download(file))
        assertEquals(digest, item.digest)
        assertEquals(500_000_000L, item.requiredBytes)
        assertEquals("apache-2.0", item.terms)
        assertEquals("https://huggingface.co/$repo/resolve/$sha/Model-Q4_K_M.gguf", item.url)
        assertEquals(item.provenance(), ModelProvenance.decode(item.provenance().encode().toString()))
    }

    @Test fun missingLicenseGatedAndOversizedModelsCannotInstallDirectly() {
        for (raw in listOf(details(license = "other"), details(gated = "manual"), details(size = HUB_MAX_BYTES + 1))) {
            val detail = parseHubDetails(repo, raw)
            assertNull(detail.download(detail.files.single()))
        }
        assertTrue(runCatching { parseHubDetails("Other/Model", details()) }.isFailure)
    }

    @Test fun excludesSplitVisionUnsafeOrUnverifiedWeights() {
        for (name in listOf("mmproj-model.gguf", "model-00001-of-00002.gguf", "folder/model.gguf", "model.safetensors")) {
            assertTrue(parseHubDetails(repo, details(filename = name)).files.isEmpty())
        }
        assertTrue(parseHubDetails(repo, details(hash = "not-a-hash")).files.isEmpty())
        assertFalse(validHubDownloadHost("huggingface.co.evil.example"))
        assertFalse(validHubDownloadHost("bad-hf.co"))
        assertTrue(validHubDownloadHost("cas-bridge.xethub.hf.co"))
    }

    @Test fun featuredCatalogIsBoundToDistinctValidRepositories() {
        assertEquals(8, featuredHubModels.size)
        assertEquals(8, featuredHubModels.map { it.repo }.distinct().size)
        assertTrue(featuredHubModels.all { validHubRepo(it.repo) && hubInfoUrl(it.repo).host == "huggingface.co" })
    }

    @Test fun onlineSearchAndFavoritesUseProviderMetadataAndOrigin() {
        val ids = listOf("model-a", "model-b")
        assertEquals(listOf("model-b"), onlineModelMatches(ids, mapOf("model-b" to "fast code"), "fast code"))
        val first = onlineFavoriteKey(Route.OPENAI, "https://api.openai.com", "model-a")
        assertNotNull(first)
        assertNotEquals(first, onlineFavoriteKey(Route.GROQ, "https://api.groq.com", "model-a"))
    }
}
