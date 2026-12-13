package io.github.nosferatuzodd7.orbislinktv

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.VisibleForTesting
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ChiakiRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccountStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.AndroidInputDevices
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerManager
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.InputDeviceSource
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.ChiakiSessionBackend
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.RemotePlaySessionBackend
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionCoordinator
import io.github.nosferatuzodd7.orbislinktv.session.PadLayouts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** JVM tests swap in a fake: the native library does not exist there. The app never changes it. */
@VisibleForTesting
internal var remotePlayRepositoryFactory: (Context) -> RemotePlayRepository = { ChiakiRemotePlayRepository(it.applicationContext) }

/** Likewise for the session backend and the input devices. */
@VisibleForTesting
internal var sessionBackendFactory: (Context) -> RemotePlaySessionBackend = { ChiakiSessionBackend(it.applicationContext) }

@VisibleForTesting
internal var inputDevicesFactory: (Context) -> InputDeviceSource = { AndroidInputDevices(it.applicationContext) }

/** The only place the running app gets its Remote Play implementation from. */
fun remotePlayRepository(context: Context): RemotePlayRepository = remotePlayRepositoryFactory(context)

/** The saved PSN accounts store; swappable for tests. */
@VisibleForTesting
internal var psnAccountStoreFactory: (Context) -> PsnAccountStore = { PsnAccountStore.create(it.applicationContext) }

fun psnAccountStore(context: Context): PsnAccountStore = psnAccountStoreFactory(context)

/**
 * Whether "Receive registration from PC" (orbislink-transfer/1) is offered at all: BuildConfig.TRANSFER_ENABLED, set
 * in a debug build by -PexperimentalTransfer=true and in a release build only by -PtransferInPrerelease=true, which the
 * build accepts for a vX.Y.Z-dev.N pre-release alone (never a stable release). It stays experimental until it has been
 * tested on a real TV and console and an independent review has no open points. JVM tests turn it on to test those
 * screens. The app never changes it.
 */
@VisibleForTesting
internal var transferEnabled: Boolean = BuildConfig.TRANSFER_ENABLED

fun transferOffered(): Boolean = transferEnabled

/** The registration credential store, for the PC-transfer receiver; swappable for tests. Instances share a process-wide lock. */
@VisibleForTesting
internal var credentialStoreFactory: (Context) -> CredentialStore = { CredentialStore.create(it.applicationContext) }

fun credentialStore(context: Context): CredentialStore = credentialStoreFactory(context)

/**
 * Process-wide session pieces: one [SessionCoordinator] (one session at a time) and one [ControllerManager].
 * Main thread only.
 */
internal object RemotePlaySession {
    private var coordinator: SessionCoordinator? = null
    private var controllers: ControllerManager? = null
    private var padLayouts: PadLayouts? = null

    /** The console the pre-session screen is for. */
    var target: Console? = null

    fun coordinator(context: Context): SessionCoordinator = coordinator ?: SessionCoordinator(
        sessionBackendFactory(context.applicationContext),
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
    ).also { created ->
        val main = Handler(Looper.getMainLooper())
        val pads = controllers(context)
        created.onRumble = { left, right -> main.post { pads.rumble(left, right) } }
        coordinator = created
    }

    fun controllers(context: Context): ControllerManager = controllers ?: padLayouts(context).let { layouts ->
        ControllerManager(inputDevicesFactory(context.applicationContext), layouts::layoutOf).also {
            controllers = it
            layouts.onChanged = it::layoutsChanged
        }
    }

    fun padLayouts(context: Context): PadLayouts = padLayouts ?: PadLayouts.create(context.applicationContext).also { padLayouts = it }

    @VisibleForTesting
    fun reset() {
        coordinator?.stop()
        controllers?.stop()
        coordinator = null
        controllers = null
        padLayouts = null
        target = null
    }
}
