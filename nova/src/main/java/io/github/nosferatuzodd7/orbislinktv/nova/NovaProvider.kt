package io.github.nosferatuzodd7.orbislinktv.nova

/**
 * NOVA as a [ConsoleProvider]: wraps a [NovaClient] and maps the NOVA Bridge capability manifest (PROTOCOL.md §5) onto
 * the shared tri-state vocabulary. The only provider for now; the interface is the seam for others later.
 *
 * Capability mapping (per the maintainer, pending the SDK's canonical table in nova-sdk docs/PROVIDER.md): NOVA v1
 * models only `status` and `events`. `notify` (a toast on the console screen) and `klog` (the kernel log) are
 * [CapabilitySupport.UNSUPPORTED] — the Bridge's `notifications` methods are the Runtime's own inbox and `diagnostics`
 * returns NOVA's redacted own log, neither of which is what those capabilities mean. `install`, `uninstall`,
 * `installQueue`, `restMode`, `saves` and `files` are also Unsupported: NOVA v1 has no such method (§6; rest mode is
 * Remote Play's). A mapped capability the manifest omits is [CapabilitySupport.UNTESTED].
 */
class NovaProvider(private val client: NovaClient) : ConsoleProvider {
    override val id: String = "nova"
    override val displayName: String = "NOVA Bridge"

    private data class Identity(val providerId: String, val protocolMajor: String)

    @Volatile private var identity: Identity? = null

    override suspend fun detect(): ProviderOutcome<Boolean> {
        client.serverHello()?.let { return ProviderOutcome.Ok(true) }
        return try {
            client.connect()
            ProviderOutcome.Ok(true)
        } catch (e: NovaException) {
            ProviderOutcome.Err(ProviderError.from(e))
        }
    }

    override suspend fun version(): ProviderOutcome<String> {
        client.serverHello()?.let { return ProviderOutcome.Ok(it.bridgeVersion) }
        return try {
            ProviderOutcome.Ok(client.connect().bridgeVersion)
        } catch (e: NovaException) {
            ProviderOutcome.Err(ProviderError.from(e))
        }
    }

    override suspend fun capabilities(): ProviderOutcome<Map<ConsoleCapability, CapabilitySupport>> {
        val manifest = client.capabilityManifest() ?: return ProviderOutcome.Err(ProviderError.AuthRequired)
        return ProviderOutcome.Ok(map(manifest))
    }

    /**
     * Reads the full (post-login) `system.getInfo` and records `provider.id` + the protocol major on the first call;
     * a later change of either means the console now runs a different provider or major, reported
     * [ProviderError.ProviderChanged]. The caller runs this after login and on each reconnect. Pre-login it is
     * [ProviderError.AuthRequired] (the reduced `system.getInfo` carries no provider details, §4.3).
     */
    suspend fun verifyIdentity(): ProviderOutcome<Unit> {
        val info = try {
            client.call("system.getInfo")
        } catch (e: NovaException) {
            return ProviderOutcome.Err(ProviderError.from(e))
        }
        val current = Identity(
            providerId = info.optJSONObject("provider")?.optString("id").orEmpty(),
            protocolMajor = info.optString("protocol_version").substringBefore('.'),
        )
        val recorded = identity
        return when {
            recorded == null -> {
                identity = current
                ProviderOutcome.Ok(Unit)
            }
            recorded != current -> ProviderOutcome.Err(ProviderError.ProviderChanged)
            else -> ProviderOutcome.Ok(Unit)
        }
    }

    companion object {
        /** The NOVA capability id behind each shared capability; absent = NOVA v1 has no equivalent. */
        private val NOVA_ID: Map<ConsoleCapability, String> = mapOf(
            ConsoleCapability.STATUS to "system.status",
            ConsoleCapability.EVENTS to "events",
        )

        /**
         * supported + available + granted → [CapabilitySupport.SUPPORTED]; supported but not usable now (unavailable or
         * not granted) → [CapabilitySupport.UNTESTED]; a mapped capability the manifest omits → UNTESTED; a capability
         * NOVA v1 does not model → [CapabilitySupport.UNSUPPORTED].
         */
        fun map(manifest: List<Capability>): Map<ConsoleCapability, CapabilitySupport> {
            val byId = manifest.associateBy { it.id }
            return ConsoleCapability.entries.associateWith { cap ->
                val novaId = NOVA_ID[cap] ?: return@associateWith CapabilitySupport.UNSUPPORTED
                val c = byId[novaId] ?: return@associateWith CapabilitySupport.UNTESTED
                when {
                    !c.supported -> CapabilitySupport.UNSUPPORTED
                    c.available && c.granted -> CapabilitySupport.SUPPORTED
                    else -> CapabilitySupport.UNTESTED
                }
            }
        }
    }
}
