package dev.auvia

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import org.json.JSONArray

class ConnectorMarketTest {
    @Test fun exactHttpsEndpointCannotContainCredentialsOrLocalIp() {
        assertNotNull(apiEndpoint("https://api.example.com/v1/items?limit=10"))
        listOf("http://api.example.com/test","https://user:pass@api.example.com/test","https://api.example.com:8000/test",
            "https://127.0.0.1/test","https://[::1]/test","https://service.local/test",
            "https://api.example.com/test?access_token=abc","https://api.example.com/test?x-api-key=abc",
            "https://api.example.com/test#fragment").forEach { assertNull(it,apiEndpoint(it)) }
    }
    @Test fun remoteResolutionRejectsPrivateAndLinkLocalAddresses() {
        listOf("127.0.0.1","10.1.2.3","100.64.0.2","169.254.1.2","172.16.0.2","192.168.1.1","::1","fd00::1","fe80::1").forEach {
            assertFalse(it,publicApiAddress(InetAddress.getByName(it)))
        }
        assertTrue(publicApiAddress(InetAddress.getByName("8.8.8.8")))
        assertTrue(publicApiAddress(InetAddress.getByName("2606:4700:4700::1111")))
    }
    private fun profile(verb: ApiVerb = ApiVerb.GET, permit: Boolean = false) =
        requireNotNull(newApiProfile("Tool","https://api.example.com/items",verb,ApiAuth.BEARER,"",permit))
    @Test fun explicitGrantRequiredForNonGet() {
        val read = profile()
        assertNotNull(buildApiPlan(read,""))
        assertNull(buildApiPlan(read,"{}"))
        val write = profile(ApiVerb.POST,true)
        val plan = requireNotNull(buildApiPlan(write,"{\"title\":\"review\"}"))
        assertEquals("{\"title\":\"review\"}",plan.body)
        assertNull(buildApiPlan(write.copy(writeAllowed = false),"{}"))
        assertNull(buildApiPlan(write,"not JSON"))
        assertNull(buildApiPlan(write,"[]"))
        assertNull(buildApiPlan(write,"x".repeat(8001)))
    }
    @Test fun tokensAreSeparateAndHeaderSafe() {
        assertTrue(validApiToken(ApiAuth.NONE,""))
        assertFalse(validApiToken(ApiAuth.NONE,"secret"))
        assertFalse(validApiToken(ApiAuth.BEARER,"secret\nheader"))
        assertTrue(validApiToken(ApiAuth.BEARER,"example-token"))
        assertTrue(apiPresets().all { apiEndpoint(it.url) != null })
        assertNull(newApiProfile("Tool","https://api.example.com",ApiVerb.GET,ApiAuth.NONE,"2025-09-03",false))
    }
    @Test fun modelCanOnlyChooseConfiguredToolsAndAtMostFive() {
        val read = profile()
        val disabled = profile(ApiVerb.POST,false)
        val tools = connectorToolChoices(listOf(read,disabled),true)
        val id = "api:" + read.id
        assertTrue(tools.any { it.id == id })
        assertFalse(tools.any { it.id == "api:" + disabled.id })
        val proposal = JSONArray(listOf(id,"git:RUNS")).toString()
        assertEquals(listOf(id,"git:RUNS"),parseConnectorProposal(proposal,tools))
        assertNull(parseConnectorProposal("[\"git:DELETE_REPO\"]",tools))
        assertNull(parseConnectorProposal(JSONArray(List(6) { id }).toString(),tools))
        assertNull(parseConnectorProposal("[]",tools))
        assertNull(parseConnectorProposal("not JSON",tools))
        val prompt = requireNotNull(connectorPlanningPrompt("Find recent runs",tools))
        assertFalse(prompt.contains("https://api.example.com"))
        assertTrue(prompt.contains(id))
    }
    @Test fun pendingWritesBecomeUncertainNotRetried() {
        val pending = ConnectorHistory("test",0,"Tool","POST","api.example.com",true,ReceiptState.PENDING)
        assertEquals(ReceiptState.UNCERTAIN,interruptedReceipt(pending).state)
        assertEquals(ReceiptState.FAILED,interruptedReceipt(pending.copy(write = false)).state)
        val settled = pending.copy(state = ReceiptState.HTTP_ACCEPTED)
        assertEquals(settled,interruptedReceipt(settled))
    }
    @Test fun stepCannotMixConnectorsOrUseTamperedPlan() {
        val api = requireNotNull(buildApiPlan(profile(),""))
        val git = requireNotNull(buildGitPlan(GitIdentity(2,"owner"),"owner/repo",GitOperation.RUNS,emptyMap()))
        assertTrue(ConnectorStep(api = api).valid())
        assertTrue(ConnectorStep(git = git).valid())
        assertFalse(ConnectorStep(api = api,git = git).valid())
        assertFalse(ConnectorStep().valid())
        assertFalse(ConnectorStep(api = api.copy(body = "{}")).valid())
    }
}
