package io.github.nosferatuzodd7.orbislinktv

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.VisibleForTesting
import io.github.nosferatuzodd7.orbislinktv.nova.EncryptedCredentialStore
import io.github.nosferatuzodd7.orbislinktv.nova.NovaClient
import io.github.nosferatuzodd7.orbislinktv.nova.NovaCredentialStore
import io.github.nosferatuzodd7.orbislinktv.nova.NovaException
import io.github.nosferatuzodd7.orbislinktv.nova.NovaTransport
import io.github.nosferatuzodd7.orbislinktv.nova.OkHttpTransport
import io.github.nosferatuzodd7.orbislinktv.novasetup.NOVA_CLIENT_NAME
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaChoiceStore
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaReleases
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaSetup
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
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.session.PadLayouts
import io.github.nosferatuzodd7.orbislinktv.trophies.FtpTrophyFiles
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyFtp
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyVault
import io.github.nosferatuzodd7.orbislinktv.store.ConsoleStore
import io.github.nosferatuzodd7.orbislinktv.store.InstallationId
import io.github.nosferatuzodd7.orbislinktv.store.StoreJobs
import io.github.nosferatuzodd7.orbislinktv.store.answeringInstaller
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** JVM tests swap in a fake: the native library does not exist there. The app never changes it. */
@VisibleForTesting
internal var remotePlayRepositoryFactory: (Context) -> RemotePlayRepository = { context ->
    ChiakiRemotePlayRepository(context.applicationContext) { console, mayBeNexhen -> answeringInstaller(console, mayBeNexhen) }
}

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

/**
 * Whether the experimental NOVA page (connecting NOVA on the console, its status, functions and events) is offered:
 * BuildConfig.NOVA_ENABLED, set by the same two properties as [transferEnabled], so only a debug build or a
 * vX.Y.Z-dev.N pre-release can carry it, never a stable release. JVM tests turn it on. The app never changes it.
 */
@VisibleForTesting
internal var novaEnabled: Boolean = BuildConfig.NOVA_ENABLED

fun novaOffered(): Boolean = novaEnabled

/** Where a console's NOVA Bridge listens (PROTOCOL.md §1). */
internal const val NOVA_PORT = 7710

/** The NOVA Bridge connection to a console (PROTOCOL.md §1: ws://); swappable for tests. */
@VisibleForTesting
internal var novaTransportFactory: (Console) -> NovaTransport = { console ->
    val host = if (':' in console.address) "[${console.address}]" else console.address
    OkHttpTransport("ws://$host:$NOVA_PORT/nova/v1")
}

fun novaTransport(console: Console): NovaTransport = novaTransportFactory(console)

/** The NOVA device credential of a console: Keystore-encrypted, never backed up. Swappable for tests. */
@VisibleForTesting
internal var novaStoreFactory: (Context, Console) -> NovaCredentialStore = { context, console ->
    EncryptedCredentialStore.create(context, console.id)
}

fun novaStore(context: Context, console: Console): NovaCredentialStore = novaStoreFactory(context, console)

/** NOVA-HEN's releases, with the last good files, in app-private storage; swappable for tests. */
@VisibleForTesting
internal var novaReleasesFactory: (Context) -> NovaReleases = { NovaReleases(File(it.filesDir, "nova")) }

fun novaChoices(context: Context): NovaChoiceStore = NovaChoiceStore.create(context)

/** "Install finished." on the console's screen, if its notices are on here. It never holds up nor fails the install. */
internal fun sayInstalled(context: Context, console: Console) {
    if (!novaOffered() || !novaChoices(context).load(console.id).notices) return
    RemotePlaySession.jobScope().launch(Dispatchers.IO) {
        val client = NovaClient(novaTransport(console), novaStore(context, console), NOVA_CLIENT_NAME)
        try {
            client.connect()
            client.login()
            client.sendNotice(context.getString(R.string.nova_notice_installed))
        } catch (_: NovaException) {
        } finally {
            client.disconnect()
        }
    }
}

/** The Store of an unlocked console; swappable for tests. Its lists stay in app-private storage, never backed up. */
@VisibleForTesting
internal var consoleStoreFactory: (Context, Console, Unlock.Hen, StoreJobs) -> ConsoleStore = { context, console, unlock, jobs ->
    ConsoleStore(console, unlock, jobs, storeDir(context), InstallationId.of(context), installed = { sayInstalled(context, console) })
}

fun consoleStore(context: Context, console: Console, unlock: Unlock.Hen): ConsoleStore =
    consoleStoreFactory(context, console, unlock, RemotePlaySession.storeJobs(context))

/**
 * A console's files for its Trophy Vault, read-only, over the FTP ports the Payloads page uses. Swappable for tests.
 */
@VisibleForTesting
internal var trophyFtpFactory: (Console) -> TrophyFtp = { FtpTrophyFiles.forConsole(it.address, it.isPs5) }

/** Whether an unlocked console has trophies this build reads ([TrophyVault.trophiesReadable]). Blocking. */
fun trophiesReadable(console: Console): Boolean? =
    TrophyVault.trophiesReadable(trophyFtpFactory(console), console.isPs5, BuildConfig.PS5_TROPHIES_ENABLED, payloadsFtpAnswers = true)

fun storeDir(context: Context): File = File(context.filesDir, "store")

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

    private var jobScope: CoroutineScope? = null
    private var storeJobs: StoreJobs? = null
    private var novaReleases: NovaReleases? = null
    private val novaSetups = HashMap<String, NovaSetup>()

    /** The console Payloads, NOVA, the Store and the Trophy Vault are for. */
    var target: Console? = null

    /** That NOVA's page was opened to send NOVA: taken by the page that opens, so none made anew later sends it again. */
    var sendsNova = false

    /** By id, the consoles where NOVA is known to run: its own page, or a job that sent it, had an answer from it in this run of the app. Nobody is asked for this; [ConsolesViewModel] takes out the ones that are gone or restarted. */
    val novaRuns = MutableStateFlow(emptySet<String>())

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

    /** The Store's one job at a time, for the whole app: an install goes on when its page is left. */
    fun storeJobs(context: Context): StoreJobs = storeJobs ?: StoreJobs(jobScope(), remotePlayRepository(context)::isStill).also { storeJobs = it }

    /** For what goes on when its page is left. */
    fun jobScope(): CoroutineScope = jobScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default).also { jobScope = it }

    /** One for each console, for the whole app: a NOVA on its way is not left halfway when its page is. */
    fun novaSetup(context: Context, console: Console): NovaSetup = novaSetups.getOrPut(console.id) {
        val releases = novaReleases ?: novaReleasesFactory(context).also { novaReleases = it }
        NovaSetup(releases, novaStore(context, console), jobScope(), InstallationId.of(context), ::novaTransport, remotePlayRepository(context)::isStill, seen = { one, runs -> novaRuns.update { if (runs) it + one.id else it - one.id } })
    }

    @VisibleForTesting
    fun reset() {
        jobScope?.cancel()
        jobScope = null
        novaReleases = null
        novaSetups.clear()
        storeJobs = null
        coordinator?.stop()
        controllers?.stop()
        coordinator = null
        controllers = null
        padLayouts = null
        target = null
        sendsNova = false
        novaRuns.value = emptySet()
    }
}
