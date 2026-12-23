// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import java.io.File
import java.io.IOException
import java.net.InetAddress

/** The Store's list for one console; an error is one store's, the other's apps still show. */
data class StoreContents(val rows: List<StoreRow>, val catalogue: StoreList<CatalogueApp>, val packages: StoreList<PackageApp>)

/**
 * The Store of one unlocked console ([storeOffered] said so): what the screen asks. [dir] is app-private storage for
 * the two lists; nothing else of the Store stays on the TV. [refresh] blocks; the rest starts a job in [jobs] and
 * returns false while another runs.
 */
class ConsoleStore internal constructor(
    private val console: Console,
    private val unlock: Unlock.Hen,
    private val jobs: StoreJobs,
    dir: File,
    private val files: ConsoleFiles,
    private val folderWeb: Downloader,
    private val packageWeb: Downloader,
    private val catalogue: Catalogue = Catalogue(dir, folderWeb),
    private val packages: PackageStore = PackageStore(dir, packageWeb),
) {
    constructor(console: Console, unlock: Unlock.Hen, jobs: StoreJobs, dir: File) : this(
        console, unlock, jobs, dir,
        files = FtpClient(FtpClient.Config(host = console.address, port = unlock.port, readTimeoutMs = 30_000)),
        folderWeb = catalogueWeb(BuildConfig.VERSION_NAME),
        packageWeb = packagesWeb(),
    )

    private val installer = packageInstaller(console, unlock)

    private fun work(control: JobControl) = StoreWork(files, control, jobs.reading(console.id))

    /** Both lists and what is on the console. A [StoreException] here is the console's: without it nothing can be told. */
    fun refresh(): StoreContents {
        val folders = catalogue.refresh()
        val pkgs = packages.refresh()
        val installed = readInstalled(files, console.isPs5, pkgs.apps.mapTo(HashSet()) { it.titleId })
        return StoreContents(storeRows(folders.apps, pkgs.apps, installed, console.isPs5, packagesInstall = installer != null), folders, pkgs)
    }

    /** What a catalogue app's own signed file says about it. Blocking. */
    fun detail(app: CatalogueApp): CatalogueDetail = catalogue.detail(app.titleId)

    /** [agreedToReplace]: the user confirmed that the installed version is removed once the new one is verified. */
    fun install(source: StoreSource, agreedToReplace: Boolean): Boolean {
        val name = source.folder?.name ?: source.pkg!!.name
        return jobs.start(name) { control ->
            source.note?.let { throw StoreException(if (it == StoreNote.InstallerUnknown) StoreFailure.InstallerUnknown else StoreFailure.PackageKind) }
            val work = work(control)
            if (source.folder != null) {
                work.installFolder(source.folder, catalogue.detail(source.folder.titleId), folderWeb)
            } else {
                val address = try {
                    InetAddress.getByName(console.address)
                } catch (_: IOException) {
                    throw StoreException(StoreFailure.ConsoleLost)
                }
                work.installPackage(source.pkg!!, packageWeb, Installer.of(installer!!, console.address), address, agreedToReplace)
            }
        }
    }

    /** Only a catalogue app ([InstalledAs.Folder]) can be removed from here, as on the PC. */
    fun remove(row: StoreRow): Boolean = jobs.start(row.name) { work(it).remove(row.titleId) }

    /** An official tool the user agreed to, into the payload folder; running it is Payloads' business. */
    fun putTool(tools: OfficialTools, offer: ToolOffer): Boolean = jobs.start(offer.tool.label) { control ->
        require(offer.tool in tools.offered(console))
        work(control).putTool(OfficialTools.folder(unlock), offer.fileName) { tools.download(offer) }
    }
}
