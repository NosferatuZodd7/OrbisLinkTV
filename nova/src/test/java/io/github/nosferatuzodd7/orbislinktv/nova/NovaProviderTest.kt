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
        // Only status and events are NOVA v1 capabilities; every other console capability is Unsupported.
        for (c in ConsoleCapability.entries - setOf(ConsoleCapability.STATUS, ConsoleCapability.EVENTS)) {
            assertEquals(CapabilitySupport.UNSUPPORTED, caps[c])
        }
    }

    @Test
    fun untestedWhenMappedCapabilityAbsentFromManifest() {
        val onlyStatus = """[{"id":"system.status","supported":true,"available":true,"permission_required":"READ_SYSTEM","granted":true,"provider":"nova","platforms":[],"limitations":[],"version":"1.0"}]"""
        val caps = NovaProvider.map(NovaMessages.parseCapabilities(JSONArray(onlyStatus)))
        assertEquals(CapabilitySupport.UNTESTED, caps[ConsoleCapability.EVENTS]) // mapped but absent from the manifest
        assertEquals(CapabilitySupport.UNSUPPORTED, caps[ConsoleCapability.NOTIFY]) // not a NOVA v1 capability
    }

    @Test
    fun verifyIdentityRecordsThenFlagsAProviderChange() = runTest {
        var infoCalls = 0
        val transport = FakeTransport().apply {
            responder = { req ->
                val id = req.getString("id")
                when (req.getString("method")) {
                    "auth.login" -> successText(id, """{"session_expires_in_ms":3600000,"granted_scopes":["READ_SYSTEM"],"capabilities":[]}""")
                    "system.getInfo" -> {
                        val providerId = if (infoCalls++ == 0) "nova" else "ps4bridge"
                        successText(id, """{"bridge_version":"1.2.3","protocol_version":"1.0","platform":"host","provider":{"id":"$providerId","name":"x","version":"1"}}""")
                    }
                    else -> errorText(id, "METHOD_NOT_FOUND")
                }
            }
        }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val provider = NovaProvider(NovaClient(transport, store, "OrbisLinkTV").also { it.connect(); it.login() })
        assertEquals(ProviderOutcome.Ok(Unit), provider.verifyIdentity())
        assertEquals(ProviderOutcome.Err(ProviderError.ProviderChanged), provider.verifyIdentity())
    }

    @Test
    fun verifyIdentityRequiresLogin() = runTest {
        val provider = provider(FakeTransport().apply { responder = ::defaultRoute })
        assertEquals(ProviderOutcome.Err(ProviderError.AuthRequired), provider.verifyIdentity())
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
