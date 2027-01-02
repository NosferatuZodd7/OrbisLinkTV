// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import java.io.File
import java.io.IOException
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A reading's, that ends with the page it is for. */
private class Reading(private val active: () -> Boolean) : JobControl {
    override fun check() { if (!active()) throw StoreCancelled() }
    override fun at(stage: Stage, done: Long, total: Long, stoppable: Boolean) = Unit
}

/**
 * The Store's list for one console; an error is one store's, the other's apps still show. [cut]: the title IDs whose
 * installed version was removed for a new one that did not get there, and the user was not [ConsoleStore.told].
 */
data class StoreContents(val rows: List<StoreRow>, val catalogue: StoreList<CatalogueApp>, val packages: StoreList<PackageApp>, val cut: List<String> = emptyList()) {
    /** What the console has could not be read. */
    val unread get() = rows.any { it.doubt == Doubt.NotRead }
}

/**
 * The Store of one unlocked console ([storeOffered] said so): what the screen asks. [dir] is app-private storage for
 * the two lists and the names of what is in staging; nothing else of the Store stays on the TV. [refresh] blocks; the rest starts a job in [jobs] and
 * returns false while another runs.
 */
class ConsoleStore internal constructor(
    val console: Console,
    unlock: Unlock.Hen,
    private val jobs: StoreJobs,
    private val dir: File,
    private val installation: String,
    private val files: (port: Int) -> ConsoleFiles,
    private val folderWeb: Downloader,
    private val packageWeb: Downloader,
    private val catalogue: Catalogue = Catalogue(dir, folderWeb),
    private val packages: PackageStore = PackageStore(dir, packageWeb),
    private val counts: DownloadCounts = DownloadCounts(dir, packageWeb),
    private val answering: (Unlock.Hen) -> PackageInstaller? = { answeringInstaller(console, it::mayBeNexhen) },
    private val installer: (PackageInstaller) -> Installer = { Installer.of(it, ConsoleHttp(console.address, it.port)) },
    private val installed: () -> Unit = {},
    private val activityFiles: (port: Int) -> ConsoleFiles = files,
) {
    /** [installation]: [InstallationId]'s. [installed]: told of each install that finished on the console. */
    constructor(console: Console, unlock: Unlock.Hen, jobs: StoreJobs, dir: File, installation: String, installed: () -> Unit = {}) : this(
        console, unlock, jobs, dir, installation,
        files = { FtpClient(FtpClient.Config(host = console.address, port = it, readTimeoutMs = 30_000, busyMs = 8_000)) },
        folderWeb = catalogueWeb(BuildConfig.VERSION_NAME),
        packageWeb = packagesWeb(),
        installed = installed,
        // A job waits for none of it long, and where there is room for one connection alone the job's goes first.
        activityFiles = { FtpClient(FtpClient.Config(host = console.address, port = it, connectTimeoutMs = 3_000, readTimeoutMs = 5_000, writeTimeoutMs = 5_000, busyMs = 500)) },
    )

    /** What the console's last probe found; whoever probes it again while the Store is open says so here. */
    @Volatile var unlock: Unlock.Hen = unlock

    private val unfinished = Unfinished(File(dir, "staged-${console.id}"))

    val isPs5 get() = console.isPs5

    /** Whether the installer removes an installed package itself; the others need it deleted on the console first. */
    val replacesPackages get() = unlock.installer == PackageInstaller.Rpi

    /** Said while no package installer answers; app folders need none. */
    val silent get() = silentInstaller(console, unlock)

    /** Where [putTool] puts a tool on the console; null when that is not known. */
    val toolFolder get() = OfficialTools.folder(unlock)

    /** The tools to offer here: none outside test builds, none for a PS4. */
    fun offered(tools: OfficialTools): List<OfficialTool> = tools.offered(console)

    /** The user was told that the installed version of [titleId] is gone. */
    fun told(titleId: String) = unfinished.replaced(titleId)

    private fun work(control: JobControl) = StoreWork(files(unlock.port), control, unfinished, installation)

    /** Starts a job that its activity file on the console tells of, if its FTP server answers: [op] and [paths], what it touches there, as the table of operations has them. */
    private fun start(
        op: String, name: String, titleId: String, paths: (id: String) -> List<String>, stage: Stage = Stage.Checking, several: Boolean = false, work: (JobControl) -> StoreOutcome,
    ): Boolean {
        val said = if (unlock.ftpSilent) null else StoreJobs.Said(activity) { ActivityJob(it, op, "tv", "waiting", name, titleId, paths = paths(it)) }
        return jobs.start(console, name, stage, titleId, said, several = several, work = work)
    }

    private val activity get() = jobs.activity(console, unlock.port, installation, activityFiles)

    /** Whether one of this app's pages is reading the console now. */
    val isRead get() = jobs.isRead(console)

    /** What the other devices do on the console; null when it does not say. Blocking, in turn with what a job here says there. */
    fun others(): OtherDevices? = if (unlock.ftpSilent) null else activity.look()

    private fun staged(id: String) = "${StoreWork.STAGING}/$installation/$id"

    /** Both lists and what is on the console. A [StoreException] here is the console's: without it nothing can be told. */
    fun refresh(): StoreContents = foreseen {
        val folders = catalogue.refresh()
        val pkgs = packages.refresh()
        val replacing = unfinished.replacing()
        val installed = readInstalled(files(unlock.port), console.isPs5, (folders.apps.map { it.titleId } + pkgs.apps.map { it.titleId } + replacing).toSet())
        // One the console has with its version is there, the old or the new; without it, it may be what came of the new one.
        val (cut, there) = if (installed == null) emptyList<String>() to emptyList() else replacing.partition { installed.packages[it].isNullOrEmpty() }
        there.forEach(::told)
        installed?.packages?.forEach { (id, version) -> if (version.isNotEmpty()) jobs.arrived(console, id) }
        val rows = storeRows(folders.apps, pkgs.apps, installed, console.isPs5, counts = counts.known(), onItsWay = { jobs.isOnItsWay(console, it) })
        StoreContents(rows.inStoreOrder(), folders, pkgs, cut)
    }

    /**
     * Asks PKG-Zone how often each of its apps was downloaded, slowly, until done or cancelled.
     * shortcut: what it learns orders the list from the next [refresh] on, so no card moves under the focus.
     */
    suspend fun count(contents: StoreContents) = withContext(Dispatchers.IO) { counts.update(contents.packages.apps.map { it.titleId }) }

    /** What a catalogue app's own signed file says about it. Blocking. */
    fun detail(app: CatalogueApp): CatalogueDetail = foreseen { catalogue.detail(app.titleId) }

    /** [row], of another console's list, as this one has it: one reading, of this title alone. Blocking; a [StoreException] is the console's. */
    fun look(row: StoreRow): StoreRow = foreseen {
        val installed = readInstalled(files(unlock.port), console.isPs5, setOf(row.titleId))
        if (!installed?.packages?.get(row.titleId).isNullOrEmpty()) jobs.arrived(console, row.titleId)
        storeRows(row.sources.mapNotNull { it.folder }, row.sources.mapNotNull { it.pkg }, installed, console.isPs5, onItsWay = { jobs.isOnItsWay(console, it) }).single()
    }

    /**
     * [agreedToReplace]: the user confirmed that the installed version is removed once the new one is verified, or that what is there may be another app ([StoreRow.mayReplaceAnother]).
     * [lists]: the Store whose list [source] is of. [several]: asked for on other consoles too.
     */
    fun install(source: StoreSource, agreedToReplace: Boolean, lists: ConsoleStore = this, several: Boolean = false): Boolean {
        val name = source.folder?.name ?: source.pkg!!.name
        val titleId = source.folder?.titleId ?: source.pkg!!.titleId
        val paths = { id: String -> listOfNotNull(staged(id), if (source.folder != null) "$HOMEBREW/$titleId" else null) }
        return start(if (source.folder != null) "store_app" else "store_pkg", name, titleId, paths, several = several) { control ->
            if (!source.installable) throw StoreException(StoreFailure.PackageKind)
            if (jobs.isOnItsWay(console, titleId)) throw StoreException(StoreFailure.AlreadyDownloading)
            val work = work(control)
            val outcome = if (source.folder != null) {
                work.installFolder(source.folder, lists.catalogue.detail(source.folder.titleId), folderWeb, agreedToReplace)
            } else {
                val address = try {
                    InetAddress.getByName(console.address)
                } catch (_: IOException) {
                    throw StoreException(StoreFailure.ConsoleLost)
                }
                // The one that answers now: the user may have turned it on since the probe, or started another jailbreak.
                val kind = answering(unlock) ?: throw StoreException(silentInstaller(console, unlock.copy(installer = null))!!)
                work.installPackage(source.pkg!!, packageWeb, installer(kind), address, agreedToReplace)
            }
            if (outcome.message == R.string.hbstore_install_followed) jobs.handedOver(console, titleId) else installed() // that one goes on there
            outcome
        }
    }

    /** Puts right what [app], a [StoreRow.repairable], lacks on the console; no other version of it is ever put there. */
    fun repair(app: CatalogueApp): Boolean = start("store_app", app.name, app.titleId, { listOf(staged(it), "$HOMEBREW/${app.titleId}") }, Stage.Looking) { control ->
        work(control).installFolder(app, catalogue.detail(app.titleId), folderWeb, agreedToReplace = false, repairs = true)
    }

    /** Only a catalogue app ([InstalledAs.Folder]) can be removed from here, as on the PC. */
    fun remove(row: StoreRow): Boolean = start("store_app_remove", row.name, row.titleId, { listOf("$HOMEBREW/${row.titleId}") }, Stage.Removing) { work(it).remove(row.titleId) }

    /** What was left on the console's drives. Not while a job runs. Blocking; no longer [active], it throws after the request under way. */
    fun leftovers(active: () -> Boolean): Leftovers = foreseen { work(Reading(active)).leftovers() }

    fun removeLeftover(one: Leftover): Boolean = start("leftover_delete", one.name, one.titleId, { listOf(one.path) }, Stage.Deleting) { control ->
        // Without its file the console cannot install it: it can be given again.
        work(control).removeLeftover(one).also { if (one.kind == Leftover.Kind.Handed) jobs.arrived(console, one.name.removeSuffix(".pkg"), installed = false) }
    }

    /** An official tool the user agreed to, into the payload folder; running it is Payloads' business. */
    fun putTool(tools: OfficialTools, offer: ToolOffer): Boolean = start("store_tool", offer.tool.label, "", { listOfNotNull(toolFolder?.let { folder -> "$folder/${offer.fileName}" }) }) { control ->
        require(offer.tool in tools.offered(console))
        work(control).putTool(toolFolder ?: throw StoreException(StoreFailure.ToolNoFolder), offer.fileName) { tools.download(offer) }
    }
}
