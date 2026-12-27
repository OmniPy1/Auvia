package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class MarketTest {
    private fun row(id:String, rate:String, description:String="") = """
        {"id":"$id","description":"$description","pricing":{"prompt":"$rate","completion":"0"},
        "architecture":{"input_modalities":["text"],"output_modalities":["text"]}}
    """
    private val entries = catalog("""{"data":[
        ${row("org/free:free","0","Uncensored model")},
        ${row("org/paid","0.0000015")},
        ${row("org/variable","-1")},
        ${row("org/fake:free","1")},
        ${row("org/exp","1E9999999")},
        ${row("org/bad","NaN")},
        ${row("org/other","0").replace("text","image")}
    ]}""")
    @Test fun filtersAndLimitsReflectActualRates() {
        assertEquals(2,entries.size)
        val free = entries.matching(Tier.FREE,"",Listing.TAGGED).single()
        assertEquals("org/free:free",free.id)
        assertEquals(0,free.routing().getJSONObject("max_price").getInt("prompt"))
        assertFalse(free.routing().getBoolean("allow_fallbacks"))
        val paid = entries.matching(Tier.PAID,"PAID",Listing.ALL).single()
        assertEquals("1.5",paid.input.toPlainString())
        assertTrue(entries.matching(Tier.PAID,"",Listing.TAGGED).isEmpty())
        assertTrue(taggedModel("dolphin-llama3:8b"))
    }
    @Test fun aliasNamesWorkWhileNonChatAndBatchRowsAreExcluded() {
        val alias = "~org/fast-latest:free"
        val batch = row("org/generation:batch","1")
        val other = row("org/background","1").replaceFirst("{","{\"endpoints\":[\"/api/v1/embeddings\"],")
        val found = catalog("""{"data":[${row(alias,"0")},$batch,$other]}""")
        assertEquals(alias, found.single().id)
        val request = Request(Route.ROUTER,ROUTER_HOST,alias,"Hello")
        assertTrue(request.authorized(false,request))
        assertNotNull(speakerKey(Route.ROUTER, ROUTER_HOST,alias))
    }
    @Test fun informationAndModelSettingsRoundTrip() {
        val info = serverDescriptions("""{"models":[{"name":"one","details":{"family":"test","parameter_size":"3B","quantization_level":"Q4"}}]}""", Route.OLLAMA)
        assertEquals("test · 3B · Q4",info["one"])
        assertEquals("org/paid",entries.matching(Tier.ALL,"",Listing.STANDARD).single().id)
        assertEquals("Uncensored model",entries.first().about)
        val prefs = Workspace(styles = mapOf("device" to "Keep it short"))
        assertEquals(prefs,Workspace.decode(prefs.encode()))
    }
    @Test fun keysCanOnlyGoToTheApprovedRouter() {
        val req = Request(Route.ROUTER,ROUTER_HOST,"org/free:free","prompt")
        assertTrue(req.authorized(false,req))
        assertFalse(req.authorized(true,req))
        for (host in listOf("https://example.org",ROUTER_HOST+".example.org",ROUTER_HOST+"@example.org")) {
            val altered = req.copy(origin=host)
            assertFalse(altered.authorized(false,altered))
            assertTrue(runCatching { endpoint(host,"chat",Route.ROUTER) }.isFailure)
        }
        assertEquals(ROUTER_HOST + "/api/v1/chat/completions",endpoint(ROUTER_HOST,"chat",Route.ROUTER).toString())
    }
}
