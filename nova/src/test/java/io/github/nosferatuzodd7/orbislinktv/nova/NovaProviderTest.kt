package io.github.nosferatuzodd7.orbislinktv.nova

import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/** The ConsoleProvider seam: NOVA manifest → tri-state, plus detect/version through the fake transport. */
@RunWith(RobolectricTestRunner::class)
class NovaProviderTest {

    private fun provider(transport: FakeTransport, store: FakeCredentialStore = FakeCredentialStore()) =
        NovaProvider(NovaClient(transport, store, "OrbisLinkTV"))

    @Test
    fun mapsManifestOntoTriState() {
        val caps = NovaProvider.map(NovaMessages.parseCapabilities(JSONArray(MANIFEST)))
        assertEquals(CapabilitySupport.SUPPORTED, caps[ConsoleCapability.STATUS]) // supported+available+granted
        assertEquals(CapabilitySupport.SUPPORTED, caps[ConsoleCapability.EVENTS])
        assertEquals(CapabilitySupport.UNTESTED, caps[ConsoleCapability.NOTIFY]) // supported but not available
        assertEquals(CapabilitySupport.UNSUPPORTED, caps[ConsoleCapability.KLOG]) // diagnostics not supported
        // NOVA v1 has no equivalent for these.
        for (c in listOf(ConsoleCapability.INSTALL, ConsoleCapability.UNINSTALL, ConsoleCapability.INSTALL_QUEUE,
                ConsoleCapability.REST_MODE, ConsoleCapability.SAVES, ConsoleCapability.FILES)) {
            assertEquals(CapabilitySupport.UNSUPPORTED, caps[c])
        }
    }

    @Test
    fun untestedWhenMappedCapabilityAbsentFromManifest() {
        val onlyStatus = """[{"id":"system.status","supported":true,"available":true,"permission_required":"READ_SYSTEM","granted":true,"provider":"nova","platforms":[],"limitations":[],"version":"1.0"}]"""
        val caps = NovaProvider.map(NovaMessages.parseCapabilities(JSONArray(onlyStatus)))
        assertEquals(CapabilitySupport.UNTESTED, caps[ConsoleCapability.EVENTS])
        assertEquals(CapabilitySupport.UNTESTED, caps[ConsoleCapability.NOTIFY])
    }

    @Test
    fun capabilitiesRequireLogin() = runTest {
        val outcome = provider(FakeTransport()).capabilities()
        assertEquals(ProviderOutcome.Err(ProviderError.AuthRequired), outcome)
    }

    @Test
    fun detectAndVersionWhenBridgeAnswers() = runTest {
        val provider = provider(FakeTransport().apply { responder = ::defaultRoute })
        assertEquals(ProviderOutcome.Ok(true), provider.detect())
        assertEquals(ProviderOutcome.Ok("1.2.3"), provider.version())
    }

    @Test
    fun detectUnreachableWhenConnectFails() = runTest {
        val provider = provider(FakeTransport(hello = null, failOnConnect = IOException("no route")))
        assertEquals(ProviderOutcome.Err(ProviderError.Unreachable), provider.detect())
    }
}
