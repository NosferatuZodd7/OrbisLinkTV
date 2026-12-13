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
    fun unsupportedWhenMappedCapabilityAbsentFromManifest() {
        val onlyStatus = """[{"id":"system.status","supported":true,"available":true,"permission_required":"READ_SYSTEM","granted":true,"provider":"nova","platforms":[],"limitations":[],"version":"1.0"}]"""
        val caps = NovaProvider.map(NovaMessages.parseCapabilities(JSONArray(onlyStatus)))
        // §6.2: a mapped capability absent from the manifest is UNSUPPORTED (available/granted play no part).
        assertEquals(CapabilitySupport.UNSUPPORTED, caps[ConsoleCapability.EVENTS])
        assertEquals(CapabilitySupport.UNSUPPORTED, caps[ConsoleCapability.NOTIFY]) // not a NOVA v1 capability
    }

    @Test
    fun supportedButAvailableOrGrantedFalseStaysSupported() {
        // §6.2: available and granted do not change the tri-state; only `supported` and the tested-versions list do.
        val caps = NovaProvider.map(NovaMessages.parseCapabilities(JSONArray(MANIFEST)))
        assertEquals(CapabilitySupport.SUPPORTED, caps[ConsoleCapability.STATUS])
        assertEquals(CapabilitySupport.SUPPORTED, caps[ConsoleCapability.EVENTS])
    }

    @Test
    fun untestedOnlyWhenBridgeVersionNotInTestedList() {
        val manifest = NovaMessages.parseCapabilities(JSONArray(MANIFEST))
        // bridge 1.2.3 is not in the tested list → the supported capabilities are UNTESTED.
        val untested = NovaProvider.map(manifest, bridgeVersion = "1.2.3", testedVersions = listOf("1.0.0"))
        assertEquals(CapabilitySupport.UNTESTED, untested[ConsoleCapability.STATUS])
        // in the list → SUPPORTED.
        val tested = NovaProvider.map(manifest, bridgeVersion = "1.2.3", testedVersions = listOf("1.2.3"))
        assertEquals(CapabilitySupport.SUPPORTED, tested[ConsoleCapability.STATUS])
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
    fun verifyIdentityFallsBackToHelloWhenGetInfoDenied() = runTest {
        val transport = FakeTransport().apply {
            responder = { req ->
                val id = req.getString("id")
                when (req.getString("method")) {
                    "auth.login" -> successText(id, """{"session_expires_in_ms":3600000,"granted_scopes":[],"capabilities":[]}""")
                    "system.getInfo" -> errorText(id, "PERMISSION_DENIED", "no READ_SYSTEM")
                    else -> errorText(id, "METHOD_NOT_FOUND")
                }
            }
        }
        val store = FakeCredentialStore(DeviceCredential("dev-1", DEVICE_SECRET, setOf(Scope.READ_SYSTEM)))
        val provider = NovaProvider(NovaClient(transport, store, "OrbisLinkTV").also { it.connect(); it.login() })
        // getInfo is denied for this pairing, so the hello provider carries the identity check (§6.5).
        assertEquals(ProviderOutcome.Ok(Unit), provider.verifyIdentity())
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
    fun aFullBridgeOrAnEndedSessionIsUnreachableNotAuthRequired() {
        val full = NovaException(NovaErrorCode.TRANSPORT_ERROR, "Bridge is full (HTTP 503)", retryable = true, retryAfterMs = 1_000)
        assertEquals(ProviderError.Unreachable, ProviderError.from(full))
        assertEquals(ProviderError.Unreachable, ProviderError.from(NovaException(NovaErrorCode.SESSION_EXPIRED, "x")))
        assertEquals(ProviderError.AuthRequired, ProviderError.from(NovaException(NovaErrorCode.UNAUTHENTICATED, "x")))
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
