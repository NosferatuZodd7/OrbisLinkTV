package io.github.nosferatuzodd7.orbislinktv.nova

/**
 * NOVA as a [ConsoleProvider]: wraps a [NovaClient] and maps the NOVA Bridge capability manifest (PROTOCOL.md §5) onto
 * the shared tri-state vocabulary. The only provider for now; the interface is the seam for others later.
 *
 * The capability mapping is a judgement call until the SDK freezes the language-neutral interface: NOVA v1 models
 * status, events, notifications and diagnostic logs, and structurally has no package install, rest mode, save or
 * arbitrary-file access (§6: "no shell, memory, process-control or arbitrary-path method"). Those are reported
 * [CapabilitySupport.UNSUPPORTED]. A mapped capability the manifest does not list is [CapabilitySupport.UNTESTED].
 */
class NovaProvider(private val client: NovaClient) : ConsoleProvider {
    override val id: String = "nova"
    override val displayName: String = "NOVA Bridge"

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

    companion object {
        /** The NOVA capability id behind each shared capability; absent = NOVA v1 has no equivalent. */
        private val NOVA_ID: Map<ConsoleCapability, String> = mapOf(
            ConsoleCapability.STATUS to "system.status",
            ConsoleCapability.EVENTS to "events",
            ConsoleCapability.NOTIFY to "notifications",
            ConsoleCapability.KLOG to "diagnostics",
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
