package dev.auvia

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ConnectorRegistryTest {
    @Test fun savedProfileCanBeReloadedRevokedAndRemovedWithoutNetwork() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(isDisposableTestPackage(context.packageName))
        val registry = ConnectorRegistry(context)
        val profile = requireNotNull(newApiProfile("Synthetic private connector","https://api.example.com/items",
            ApiVerb.POST,ApiAuth.BEARER,"",true))
        try {
            registry.install(profile,"synthetic-scoped-token")
            val reopened = ConnectorRegistry(context)
            assertTrue(reopened.load().profiles.contains(profile))
            val reduced = reopened.revokeWrites(profile).profiles.single { it.id == profile.id }
            assertFalse(reduced.writeAllowed)
            assertNull(buildApiPlan(reduced,"{}"))
            assertFalse(reopened.remove(reduced).profiles.any { it.id == profile.id })
        } finally {
            registry.load().profiles.firstOrNull { it.id == profile.id }?.let { registry.remove(it) }
        }
    }
}
