package io.github.nosferatuzodd7.orbislinktv.nova

/**
 * NOVA as a [ConsoleProvider]: wraps a [NovaClient] and maps the NOVA Bridge capability manifest (PROTOCOL.md §5) onto
 * the shared tri-state vocabulary, following nova-sdk `docs/PROVIDER.md` §6.
 *
 * Capability table (§6.1): NOVA v1 models only `status` (`system.status`) and `events`. `install`, `uninstall`,
 * `installQueue`, `restMode`, `klog`, `saves`, `files` and `notify` have no NOVA v1 method and are always
 * [CapabilitySupport.UNSUPPORTED] — in particular `diagnostics.getLogs` is NOVA's own redacted log, not `klog`, and the
 * `notifications.*` methods are the Runtime's own inbox, not `notify`.
 *
 * @param testedVersions the Bridge versions this app has been tested against (hello `bridge_version`); empty means no
 *   list, so a supported capability is never reported [CapabilitySupport.UNTESTED] (§6.2).
 */
class NovaProvider(
    private val client: NovaClient,
    private val testedVersions: List<String> = emptyList(),
) : ConsoleProvider {
    override val id: String = "nova"
    override val displayName: String = "NOVA Bridge"

    private data class Identity(val helloProvider: String?, val getInfoProviderId: String?, val protocolMajor: String?)

    @Volatile private var identity: Identity? = null

    // Once the console's identity changes, this object is spent: every later call answers ProviderChanged (§6.5).
    @Volatile private var changed = false

    override suspend fun detect(): ProviderOutcome<Boolean> {
        if (client.isLive()) return ProviderOutcome.Ok(true)
        return try {
            client.connect()
            ProviderOutcome.Ok(true)
        } catch (e: NovaException) {
            // Connected but no 1.x protocol = not this provider (§6.3); anything else = cannot tell.
            if (e.code == NovaErrorCode.UNSUPPORTED_VERSION) ProviderOutcome.Ok(false)
            else ProviderOutcome.Err(ProviderError.from(e))
        }
    }

    override suspend fun version(): ProviderOutcome<String> {
        client.serverHello()?.takeIf { client.isLive() }?.let { return ProviderOutcome.Ok(it.bridgeVersion) }
        return try {
            ProviderOutcome.Ok(client.connect().bridgeVersion)
        } catch (e: NovaException) {
            ProviderOutcome.Err(ProviderError.from(e))
        }
    }

    override suspend fun capabilities(): ProviderOutcome<Map<ConsoleCapability, CapabilitySupport>> {
        if (changed) return ProviderOutcome.Err(ProviderError.ProviderChanged)
        val manifest = client.capabilityManifest() ?: return ProviderOutcome.Err(ProviderError.AuthRequired)
        val bridgeVersion = client.serverHello()?.bridgeVersion.orEmpty()
        return ProviderOutcome.Ok(map(manifest, bridgeVersion, testedVersions))
    }

    /**
     * Identity check (§6.5), run by the caller after every login (the first and each automatic re-login). It compares
     * the console's identity to the one recorded at the first login: the hello `provider` (covers pairings without
     * READ_SYSTEM), and, when `system.getInfo` is usable for this pairing, its `provider.id` and the major of its
     * `protocol_version`. Each field is compared only when known on both sides. A mismatch marks this object changed,
     * closes the connection (stopping events) and answers [ProviderError.ProviderChanged] for good; the app then drops
     * the object and runs detection again. If the identity cannot be read (transport/session error), that error is
     * returned and the check runs again on the next call.
     */
    suspend fun verifyIdentity(): ProviderOutcome<Unit> {
        if (changed) return ProviderOutcome.Err(ProviderError.ProviderChanged)
        val info = try {
            client.call("system.getInfo")
        } catch (e: NovaException) {
            // getInfo not usable for this pairing: fall back to the hello-only check. Otherwise the identity cannot
            // be read right now, so surface the error and try again next time.
            when (e.code) {
                NovaErrorCode.PERMISSION_DENIED,
                NovaErrorCode.METHOD_NOT_FOUND,
                NovaErrorCode.CAPABILITY_UNSUPPORTED,
                NovaErrorCode.CAPABILITY_UNAVAILABLE -> null
                else -> return ProviderOutcome.Err(ProviderError.from(e))
            }
        }
        val current = Identity(
            helloProvider = client.serverHello()?.provider?.takeIf { it.isNotEmpty() },
            getInfoProviderId = info?.optJSONObject("provider")?.optString("id")?.takeIf { it.isNotEmpty() },
            protocolMajor = info?.optString("protocol_version")?.substringBefore('.')?.takeIf { it.isNotEmpty() },
        )
        val recorded = identity
        if (recorded == null) {
            identity = current
            return ProviderOutcome.Ok(Unit)
        }
        if (differs(recorded.helloProvider, current.helloProvider) ||
            differs(recorded.getInfoProviderId, current.getInfoProviderId) ||
            differs(recorded.protocolMajor, current.protocolMajor)
        ) {
            changed = true
            client.disconnect()
            return ProviderOutcome.Err(ProviderError.ProviderChanged)
        }
        return ProviderOutcome.Ok(Unit)
    }

    companion object {
        /** The NOVA capability id behind each shared capability; absent = NOVA v1 has no equivalent. */
        private val NOVA_ID: Map<ConsoleCapability, String> = mapOf(
            ConsoleCapability.STATUS to "system.status",
            ConsoleCapability.EVENTS to "events",
        )

        /** True only when both sides know the value and they differ (§6.5). */
        private fun differs(a: String?, b: String?): Boolean = a != null && b != null && a != b

        /**
         * Manifest → tri-state (§6.2): a mapped capability that is absent from the manifest or has `supported:false`
         * is [CapabilitySupport.UNSUPPORTED]; `supported:true` is [CapabilitySupport.SUPPORTED], or
         * [CapabilitySupport.UNTESTED] only when a [testedVersions] list is set that does not contain [bridgeVersion].
         * `available` and `granted` do not change the tri-state. A capability NOVA v1 does not model is always
         * UNSUPPORTED.
         */
        fun map(
            manifest: List<Capability>,
            bridgeVersion: String = "",
            testedVersions: List<String> = emptyList(),
        ): Map<ConsoleCapability, CapabilitySupport> {
            val byId = manifest.associateBy { it.id }
            return ConsoleCapability.entries.associateWith { cap ->
                val novaId = NOVA_ID[cap] ?: return@associateWith CapabilitySupport.UNSUPPORTED
                val c = byId[novaId]
                when {
                    c == null || !c.supported -> CapabilitySupport.UNSUPPORTED
                    testedVersions.isNotEmpty() && bridgeVersion !in testedVersions -> CapabilitySupport.UNTESTED
                    else -> CapabilitySupport.SUPPORTED
                }
            }
        }
    }
}
