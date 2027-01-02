// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.content.Context
import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.security.MessageDigest

/**
 * How a job ended well: a sentence (%1$s the app's name, %2$s [detail]). [left]: where on the console files of the
 * user's stayed that an update could not take into the new version. [copies]: every earlier copy of the app that is kept
 * there, by its name in [StoreWork.PREVIOUS]. [others]: files of the same tool, from before, in the same folder.
 */
data class StoreOutcome(@param:StringRes val message: Int, val detail: String = "", val left: List<String> = emptyList(), val copies: List<String> = emptyList(), val others: List<String> = emptyList()) {
    fun text(context: Context, app: String): String = listOfNotNull(
        context.getString(message, app, detail) + if (left.isEmpty()) "" else " " + context.getString(R.string.hbstore_files_left, shown(left, "\n")),
        if (others.isEmpty()) null else context.getString(R.string.hbstore_tool_others, shown(others, ", ")),
        if (copies.isEmpty()) null else context.getString(R.string.hbstore_copies_kept, StoreWork.PREVIOUS, shown(copies, ", ")),
    ).joinToString("\n")

    private fun shown(names: List<String>, between: String) = names.take(SHOWN).joinToString(between) + if (names.size > SHOWN) " (+${names.size - SHOWN})" else ""

    private companion object {
        const val SHOWN = 5
    }
}

/** The user stopped the job. */
internal class StoreCancelled : Exception()

/**
 * What this TV has under way on one console, a line each in [file], for when the app is closed before its end. A staging
 * folder it is sending: a later run may delete these. One that was given to an installer to read, which only the user
 * deletes (Storage). And a title ID whose installed version is removed for a new one.
 */
internal class Unfinished(private val file: File) {
    private fun lines(): Set<String> = runCatching { file.readLines().toSet() }.getOrDefault(emptySet())

    fun all(): Set<String> = lines().filterTo(HashSet()) { it.startsWith("/") }

    operator fun plusAssign(path: String) = change { it - (HANDED + path) + path }
    operator fun minusAssign(path: String) = change { it - path - (HANDED + path) }

    fun isHanded(path: String) = HANDED + path in lines()
    fun hand(path: String) = change { it - path + (HANDED + path) }

    fun replacing(): List<String> = lines().filter { it.startsWith(REPLACING) }.map { it.removePrefix(REPLACING) }
    fun replace(titleId: String) = change { it + (REPLACING + titleId) }
    fun replaced(titleId: String) = change { it - (REPLACING + titleId) }

    // One at a time: the page notes what the user was told while a job may be under way.
    @Synchronized
    private fun change(edit: (Set<String>) -> Set<String>) {
        // Lost, they stay on the console: never one here that is not to be deleted.
        runCatching { file.replaceWith(edit(lines()).joinToString("\n").toByteArray()) }.onFailure { file.delete() }
    }

    private companion object {
        const val HANDED = "handed "
        const val REPLACING = "replacing "
    }
}

/** What a running job tells and is told. */
internal interface JobControl {
    /** Throws [StoreCancelled] once the user has cancelled; called between blocks. */
    fun check()

    /** [stoppable] false: past the point where cancelling still does something. */
    fun at(stage: Stage, done: Long = 0, total: Long = 0, stoppable: Boolean = true)

    /** [io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository.isStill] of the job's console; asks the network. */
    fun isStill(sure: Boolean): Boolean = true

    /** The job's name on the console, 16 hexadecimal. */
    val id: String get() = randomHex(8)
}

/**
 * The Store's work on one console, one job at a time ([StoreJobs]). Files only pass through the TV: they are checked on
 * the way into [STAGING] on the console and count only once whole. Blocking; every failure is a [StoreException].
 */
internal class StoreWork(
    disk: ConsoleFiles,
    private val control: JobControl,
    private val unfinished: Unfinished,
    /** This app's name on the console ([InstallationId]): what it sends goes into a folder of its own, and no other is touched. */
    private val installation: String,
    private val newJob: () -> String = { control.id },
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val own = "$STAGING/$installation"

    /** Ends the name of a tool on its way into its folder. */
    private val arriving = ".orbislink-$installation-new"

    private val files: ConsoleFiles = SameConsole(disk)

    /** The staged package was handed over by its path, and nothing says the console is done with it: it must stay. */
    private var inUse = false

    /**
     * A package, OrbisLink's way (`StoreController::installPackage`): whole and verified first, and only then is the
     * installed version removed ([agreedToReplace], after a confirmation that says so) and the new one installed.
     */
    fun installPackage(app: PackageApp, web: Downloader, installer: Installer, console: InetAddress, agreedToReplace: Boolean): StoreOutcome {
        control.at(Stage.Checking)
        requirePlain(app.titleId)
        talking(installer) { check() }
        var read = false
        val replaces = {
            // One that does not let its list be read can still be installed to: its installer says what is there.
            // Read once and refused now, it does not say that nothing is there.
            val there = onConsole(StoreFailure.ConsoleWouldNotRead) {
                (if (read) files.list(APPS) else given { files.list(APPS) }?.also { read = true }).orEmpty().firstOrNull { it.isDirectory && it.name.equals(app.titleId, ignoreCase = true) }
                    ?.let { files.packageVersion(app.titleId) }?.takeUnless { it.isEmpty() && files.leftover(app.titleId) }
            }
            if (!there.isNullOrEmpty()) refuseUnlessNewer(compareLooseVersions(app.version, there))
            if (there != null && !installer.uninstalls) throw StoreException(StoreFailure.DeleteFirst)
            // One whose version is not known may be this one: it is not removed for it.
            if (there != null && (!agreedToReplace || there.isEmpty())) throw StoreException(StoreFailure.AlreadyInstalled)
            there != null
        }
        replaces()

        val job = startJob()
        val staged = "$job/${app.titleId}.pkg"
        inUse = false
        try {
            val size = send(app, web, staged)
            control.check()
            val finished = (if (installer.takesPath) null else serve(staged, size, console, installer.local!!)).use { server ->
                val install = {
                    if (installer.takesPath) unfinished.hand(job) // whatever becomes of this run, it may be read from here on
                    follow(installer, server?.url ?: staged, app.titleId, size, server)
                }
                // Looked at again, as the download takes long: another device may have put a newer version there meanwhile.
                if (replaces()) replace(app.titleId, installer, install) else {
                    control.check() // that look may have taken long too, and not every installer can be stopped
                    install()
                }
            }
            return StoreOutcome(if (finished) R.string.hbstore_installed else R.string.hbstore_install_followed)
        } catch (e: StoreException) {
            throw e.apply { maybeGoesOn = inUse }
        } finally {
            if (!inUse) endJob(job)
        }
    }

    /**
     * Removes the installed version, then does [install]: nothing that can still go wrong on this TV before it comes later
     * than this. However else it ends once that version is gone, a stop included, the failure says so.
     */
    private fun replace(titleId: String, installer: Installer, install: () -> Boolean): Boolean {
        control.at(Stage.Replacing, stoppable = false)
        control.check() // the last look: no stop is taken from the line above on
        unfinished.replace(titleId) // until it is installed or the user was told ([ConsoleStore.told]): the app may be closed before
        var removed = false
        try {
            talking(installer, sure = true) { uninstall(titleId) }
            removed = true
            return install().also { unfinished.replaced(titleId) }
        } catch (e: Exception) {
            // It may have been done and only its answer lost.
            if (!removed) removed = runCatching { requireStill(sure = true); files.list(APPS).none { it.name.equals(titleId, ignoreCase = true) } }.getOrDefault(false)
            if (!removed) {
                // Refused, it was not begun, and an app gone later went by the user. Any other end may still see it done.
                if (e is StoreException && e.failure !in setOf(installer.silent, StoreFailure.ConsoleLost, StoreFailure.InstallerChanged)) unfinished.replaced(titleId)
                throw e
            }
            val failed = e as? StoreException ?: StoreException(if (e is StoreCancelled) StoreFailure.Stopped else StoreFailure.Unexpected)
            throw StoreException(failed.failure, failed.detail, oldRemoved = true)
        }
    }

    /** What the console has, or has newer, is not installed again. [order]: the new version against the one there. */
    private fun refuseUnlessNewer(order: Int) {
        if (order <= 0) throw StoreException(if (order == 0) StoreFailure.AlreadyInstalled else StoreFailure.NewerInstalled)
    }

    /** A stalled download is cancelled between its tries. */
    private fun waitToRetry(ms: Long) {
        sleep(ms)
        control.check()
    }

    private fun serve(staged: String, size: Long, console: InetAddress, local: InetAddress) = try {
        StagedFileServer(files, staged, size, console, local)
    } catch (_: IOException) {
        throw StoreException(StoreFailure.NotFetched) // the TV's address changed meanwhile
    }

    /** Streams the package into [staged], its first bytes and its MD5 checked on the way; returns its size. */
    private fun send(app: PackageApp, web: Downloader, staged: String): Long {
        if (!app.packageUrl.startsWith("https://", ignoreCase = true)) throw StoreException(StoreFailure.NotHttps)
        val md5 = MessageDigest.getInstance("MD5")
        var sent = 0L
        SteadyDownload(web, app.packageUrl, pause = ::waitToRetry).use { input ->
            val buffer = ByteArray(BLOCK)
            var filled = 0
            while (filled < MAGIC.size) filled += input.read(buffer, filled, MAGIC.size - filled).also { if (it < 0) throw StoreException(StoreFailure.NotAPackage) }
            // Nothing of it reaches the console when it is something else (a web page, a PS5 image).
            if (!buffer.copyOf(filled).contentEquals(MAGIC)) throw StoreException(StoreFailure.NotAPackage)
            onConsole {
                files.upload(staged) { out ->
                    while (filled >= 0) {
                        control.check()
                        out.write(buffer, 0, filled)
                        md5.update(buffer, 0, filled)
                        sent += filled
                        control.at(Stage.Sending, sent, input.total)
                        filled = input.read(buffer, 0, buffer.size)
                    }
                }
            }
            // Without an MD5 the size is all there is to tell a whole file from a cut one.
            if (app.md5.isEmpty() && input.total != sent) throw StoreException(StoreFailure.DownloadBroke)
        }
        if (app.md5.isNotEmpty() && hex(md5.digest()) != app.md5) throw StoreException(StoreFailure.PackageHash)
        onConsole(StoreFailure.ConsoleWouldNotRead) { files.size(staged) }?.let { if (it != sent) throw StoreException(StoreFailure.ConsoleWouldNotWrite) }
        return sent
    }

    /**
     * Starts the install and stays until the console has the whole package. True when it said so, or has it; false when the
     * task left its list without that, or nothing moves any more and nothing says why: the console goes on by itself.
     * However else it ends, the installer is told to stop.
     */
    private fun follow(installer: Installer, target: String, titleId: String, size: Long, server: StagedFileServer?): Boolean {
        val task = handOver(installer, target, size)
        try {
            return watch(installer, task, titleId, size, server).also { finished -> if (finished) inUse = false }
        } catch (e: Exception) {
            val going = !stopped(installer, task) && (inUse || installer is NexhenInstaller && server != null && server.served >= size)
            if (!going) inUse = false
            if (e !is StoreCancelled || !going) throw e
            // It could not be told, and has the file: it goes on by itself, unless the whole console went away.
            stillThere()
            return false
        }
    }

    /** Asks [installer] for the install, again while it is busy with another's: until then nothing of this one has begun, so that wait can be stopped. */
    private fun handOver(installer: Installer, target: String, size: Long): String {
        val begun = now()
        installer.taken = { control.at(Stage.Installing, 0, size, stoppable = installer.stops) }
        control.at(Stage.Installing, 0, size, stoppable = installer.stops)
        while (true) {
            try {
                return talking(installer, sure = true) {
                    inUse = takesPath
                    try {
                        install(target)
                    } catch (e: StoreException) {
                        // A refusal is certain. No answer, or one that is not a refusal, is not: it may have begun, and nexHEN
                        // can be asked by the target.
                        val unsure = e.failure == silent || e.failure == StoreFailure.InstallerChanged
                        val left = unsure && (takesPath || this is NexhenInstaller) && !stopped(installer, target)
                        inUse = inUse && left
                        throw e
                    }
                }
            } catch (e: StoreException) {
                if (e.failure != StoreFailure.InstallerBusy || now() - begun > BUSY_MS) throw e
            }
            val job = target.substringBeforeLast('/')
            unfinished += job // the app closed now, the next run deletes it
            control.at(Stage.Installing, 0, size)
            sleep(POLL_MS)
            control.check()
            unfinished.hand(job)
        }
    }

    /** One lost answer says nothing: a few tries. */
    private fun stopped(installer: Installer, task: String): Boolean {
        if (!installer.stops) return false
        repeat(STOP_TRIES) {
            if (it > 0) sleep(POLL_MS)
            if (runCatching { installer.here(sure = true) { stop(task) } }.getOrDefault(false)) return true
        }
        return false
    }

    private fun watch(installer: Installer, task: String, titleId: String, size: Long, server: StagedFileServer?): Boolean {
        var started = now()
        var moved = started
        var done = 0L
        var gone = 0
        var missed = 0 // polls in a row the console did not answer in any way
        var missedSince = 0L
        var unclear = 0 // polls in a row its installer answered with something this app does not know
        var unclearSince = 0L
        // nexHEN taking the package from this TV. It keeps the items that ended in its list, so one that is gone is not one
        // that is done; and it counts no bytes, so what is sent, again too, or its percentage tells that it is at work.
        val queued = server?.takeIf { installer is NexhenInstaller }
        var writes = 0L
        var percent = 0.0

        // An install takes hundreds of polls: one that gets no answer is not a console lost. Null then, or when refused.
        fun <T> look(block: () -> T): T? = try {
            block().also { missed = 0 }
        } catch (e: FtpException) {
            if (e.final) missed = 0 else if (missed++ == 0) missedSince = now()
            null
        }
        while (true) {
            sleep(POLL_MS)
            control.check() // also when nobody can cancel: the app may be closing
            var answered = installer.stops
            val step = try {
                installer.here { progress(task) }.also { if (answered) missed = 0; unclear = 0 }
            } catch (e: StoreException) {
                if (e.failure == StoreFailure.InstallerChanged) {
                    if (unclear++ == 0) unclearSince = now()
                    if (unclear >= LOST_POLLS && now() - unclearSince >= LOST_MS) throw e
                } else if (e.failure != installer.silent) throw if (queued != null && e.detail == NexhenInstaller.NOT_STARTED) refusedInLog(task) ?: e else e
                // Closed meanwhile (the console downloads on without it), or the whole console went away.
                answered = false
                if (server != null) look { files.listOrNull(STAGING) }
                null
            }
            if (step?.finished == true) return true
            if (queued != null) {
                if (step?.waits == true) started = now()
                if (step?.waits == true || queued.writes != writes || step != null && step.percent != percent) moved = now()
                writes = queued.writes
                percent = step?.percent ?: percent
            }
            // What the installer does not count is seen elsewhere: in what this TV served, or in the console's own copy.
            val seen = when {
                server != null -> maxOf(step?.doneBytes ?: 0, server.served)
                step != null -> (size * step.percent / 100).toLong()
                else -> look { files.size("$APPS/$titleId/app.pkg") } ?: 0
            }
            if (missed >= LOST_POLLS && now() - missedSince >= LOST_MS) throw StoreException(StoreFailure.ConsoleLost)
            // A task no longer in the installer's list ended; one whose installer closed ended if the console has it all: a
            // poll that the console did not answer in any way counts neither way.
            gone = if (step != null || !answered && (queued != null || seen < size)) 0 else if (missed > 0) gone else gone + 1
            if (gone >= 3 && queued != null) { if (seen >= size) return false else throw StoreException(StoreFailure.Stopped) }
            if (gone >= 3 && (server == null || seen >= size)) return seen >= size
            if (seen > done) {
                done = seen
                moved = now()
                control.at(Stage.Installing, minOf(done, size), size, stoppable = installer.stops)
            }
            if (missed > 0) continue // first whether the console is still there
            if (server != null && done == 0L && now() - started > NO_START_MS) throw StoreException(if (queued != null && !answered) installer.silent else StoreFailure.NotFetched)
            if (now() - moved > STALLED_MS) {
                if (server == null || queued != null && done >= size) return false
                throw StoreException(if (queued != null && !answered) installer.silent else StoreFailure.CouldNotFetch)
            }
        }
    }

    /** Why a PS5's nexHEN did not start [target], from the end of its log; null when that does not tell. */
    private fun refusedInLog(target: String): StoreException? = try {
        val size = files.size(NexhenInstaller.LOG) ?: 0
        val end = ByteArrayOutputStream().also { files.copyRange(NexhenInstaller.LOG, maxOf(0, size - LOG_END), LOG_END, it) }
        NexhenInstaller.refusalIn(end.toByteArray().decodeToString(), target)?.let(StoreFailure::ofCode)
    } catch (_: FtpException) {
        null
    }

    /** As another console's silence, for whoever asks this one: it is not there. */
    private fun requireStill(sure: Boolean = false) { if (!control.isStill(sure)) throw FtpException("the console did not say that it is still there") }

    /**
     * Every request of a job is a connection of its own, to an address that may be another console's by now: it is asked
     * who answers there before each, and with its connection open when it changes something. What is in [own] only once refused, as no other console has a job's folder; so the
     * folders are made as the rest. What changes anything else needs an answer, but for clearing up [own] and the file at a name that is only [arriving].
     * shortcut: one that answers FTP and is silent when asked who it is costs 2 s a request; ask less often if one does.
     */
    private inner class SameConsole(private val files: ConsoleFiles) : ConsoleFiles {
        private fun <T> at(path: String, changes: Boolean = false, request: () -> T): T {
            if (path.startsWith("$own/")) return try { request() } catch (e: FtpException) { if (e.final) requireStill(); throw e }
            if (!changes) return requireStill().let { request() }
            return files.asking({ requireStill(sure = path != own && !path.endsWith(arriving)) }, request)
        }

        override fun list(dir: String, maxBytes: Int) = at(dir) { files.list(dir, maxBytes) }
        override fun listAll(dir: String) = at(dir) { files.listAll(dir) }
        override fun fetch(path: String, maxBytes: Int) = at(path) { files.fetch(path, maxBytes) }
        override fun size(path: String) = at(path) { files.size(path) }
        override fun copyRange(path: String, offset: Long, length: Long, sink: OutputStream) = at(path) { files.copyRange(path, offset, length, sink) }
        override fun store(path: String, bytes: ByteArray) = at(path, changes = true) { files.store(path, bytes) }
        override fun upload(path: String, write: (OutputStream) -> Unit) = at(path, changes = true) { files.upload(path, write) }
        override fun delete(path: String) = at(path, changes = true) { files.delete(path) }
        override fun rename(from: String, to: String) = at(to, changes = true) { files.rename(from, to) }
        override fun makeDir(path: String) = files.asking({ requireStill() }) { files.makeDir(path) }
        override fun removeDir(path: String) = at(path, changes = true) { files.removeDir(path) }
        override fun openToAll(path: String) = at(path, changes = true) { files.openToAll(path) }
    }

    /** As [SameConsole], for each request of the installer's calls, of which one may make several. [sure]: those that remove or install. */
    private fun <T> Installer.here(sure: Boolean = false, call: Installer.() -> T): T {
        http.opened = { onConsole { requireStill(sure) } }
        return call()
    }

    /** Runs an installer's call; when it does not answer, whether that is the installer or the whole console. */
    private fun <T> talking(installer: Installer, sure: Boolean = false, call: Installer.() -> T): T = try {
        installer.here(sure, call)
    } catch (e: StoreException) {
        if (e.failure == installer.silent) stillThere()
        throw e
    }

    /** Throws [StoreFailure.ConsoleLost] when the whole console went away; a refusal is an answer too. */
    private fun stillThere() = onConsole { given { files.list(STAGING) } }

    /**
     * A catalogue app (PS5): its folder unpacked into staging as the archive streams by, moved to where ShadowMountPlus
     * looks only once the archive's SHA-256 is the signed one's. The copy it replaces is kept in [PREVIOUS], and what
     * the user added to it goes on into the new one (`StoreInstaller::install` on the PC). [agreedToReplace]: the user
     * confirmed that it may take the place of another app with its title ID ([StoreRow.mayReplaceAnother]). [repairs]: the
     * app that is there is looked at, and only when something of it is missing does the same version take its place.
     */
    fun installFolder(app: CatalogueApp, detail: CatalogueDetail, web: Downloader, agreedToReplace: Boolean, repairs: Boolean = false): StoreOutcome {
        control.at(if (repairs) Stage.Looking else Stage.Checking)
        val id = app.titleId
        requirePlain(id)
        // The version there says nothing when it may be another app's; the same one again ends an update that was cut.
        val order = if (app.sharesId) null else Catalogue.compareContentVersions(app.contentVersion, onConsole { files.folderVersion(id) })
        val cut by lazy { id in onConsole { files.cutUpdates() } }
        // Never an update; a repair that was cut may have left no app there to say its version.
        if (repairs) { if (app.sharesId || order != 0 && (order != null || !cut)) throw StoreException(StoreFailure.NotSameVersion) }
        else if (order != null && (order != 0 || !cut)) refuseUnlessNewer(order)
        if (!Regex("[0-9a-f]{64}").matches(detail.sha256)) throw StoreException(StoreFailure.ArchiveHash)
        val size = online(StoreFailure.DownloadBroke) { web.body(detail.artifactUrl, "0-0").use { it.total } }
        val archive = AppArchive.open(size, id) { offset, length ->
            online(StoreFailure.DownloadBroke) {
                web.body(detail.artifactUrl, "$offset-${offset + length - 1}").use { it.input.readUpTo(length) }
            }
        }
        // As it is now: open on the console, the app may write while this goes on.
        val before = onConsole { contents(id) }
        // One that was cut is only ended, and the copy it began to replace is kept.
        if (app.sharesId && !agreedToReplace && before.isNotEmpty() && !cut) throw StoreException(StoreFailure.AlreadyInstalled)
        if (repairs && !cut) {
            if (before.isEmpty()) throw StoreException(StoreFailure.NotSameVersion) // removed just now
            val closed = ArrayList<String>()
            if (lacking("$HOMEBREW/$id", archive, closed).isEmpty()) {
                if (closed.isEmpty()) return StoreOutcome(R.string.hbstore_repair_nothing)
                control.check()
                control.at(Stage.Repairing, stoppable = false)
                return StoreOutcome(if (openToAll(closed)) R.string.hbstore_repair_permissions else R.string.hbstore_installed_app_closed)
            }
        }
        control.check()
        val staging = startJob()
        try {
            onConsole { archive.folders.forEach { files.makeDir("$staging/$it") } }
            val param = ByteArrayOutputStream()
            val sha256 = SteadyDownload(web, detail.artifactUrl, pause = ::waitToRetry).use { input ->
                archive.unpack(input, passed = { control.check(); control.at(Stage.Sending, it, size) }) { path, write ->
                    onConsole { files.upload("$staging/$path") { out -> write(if (path == AppArchive.PARAM) Copied(out, param) else out) } }
                }
            }
            if (sha256 != detail.sha256) throw StoreException(StoreFailure.ArchiveHash)
            val said = param(param.toByteArray()) ?: throw StoreException(StoreFailure.ArchiveDamaged)
            val declared = said.text("titleId")
            if (declared.isNotEmpty() && declared != id) throw StoreException(StoreFailure.ArchiveOtherApp, declared.take(32))
            if (repairs && said.text("contentVersion") != app.contentVersion) throw StoreException(StoreFailure.NotSameVersion)

            control.check()
            control.at(if (repairs) Stage.Repairing else Stage.HomeScreen, stoppable = false)
            val opened = openToAll(listOf(staging) + (archive.folders + archive.files.map { it.first }).map { "$staging/$it" })
            val (left, copies) = onConsole { goLive(app, staging, archive, before) }
            return StoreOutcome(if (!opened) R.string.hbstore_installed_app_closed else if (repairs) R.string.hbstore_repaired else R.string.hbstore_installed_app, left = left, copies = copies)
        } finally {
            endJob(staging)
        }
    }

    /** The console starts an app only when its files are open to everyone; a server that will not do it is said, not fatal. */
    private fun openToAll(paths: List<String>): Boolean {
        for (path in paths) {
            try {
                files.openToAll(path)
            } catch (e: FtpException) {
                if (!e.final) throw StoreException(StoreFailure.ConsoleLost)
                return false
            }
        }
        return true
    }

    /**
     * What of [archive] the app's folder [folder] on the console has not, or has as something else or at another size: each
     * a path inside it, "" for the folder itself. Not in a listing is missing; without an answer it throws, and nothing is.
     * [closed], for an app that was just listed, gets the whole path of each that is there and is not, or may not be, open
     * to everyone; there, a folder that is listed and is then said not to exist is no answer either.
     */
    private fun lacking(folder: String, archive: AppArchive, closed: MutableList<String>? = null): List<String> = onConsole(StoreFailure.ConsoleWouldNotRead) {
        val there = HashMap<String, FtpEntry>()
        val lacks = ArrayList<String>()
        for (path in listOf("") + archive.folders) {
            control.check()
            val list = { files.listAll("$folder/$path".removeSuffix("/")) }
            val entries = if (path.isNotEmpty() && there[path]?.isDirectory != true) null else if (closed != null) list() else ifThere(list)
            if (entries == null) lacks += path else entries.forEach { there["$path/${it.name}".removePrefix("/")] = it }
        }
        for ((path, entry) in archive.files) {
            val one = there[path]
            // A listing may cut a large size short; SIZE gives the whole of it.
            if (one == null || one.isDirectory || one.size != entry.size && files.size("$folder/$path") != entry.size) lacks += path
        }
        if (closed != null) {
            if (listed(folder)?.open != true) closed += folder
            (archive.folders + archive.files.map { it.first }).filter { there[it]?.open != true }.mapTo(closed) { "$folder/$it" }
        }
        lacks
    }

    /**
     * What goes live in [path]. [folders] and [files] are its archive's, never read from the live folder: the app may have
     * made files there since. Every name is a path from [path], "/data/save.dat"; [path] itself is "".
     */
    private class NewVersion(val path: String, val folders: Set<String>, val files: Set<String>) {
        /** What a newer copy had, gone on or not, folders that could not be read included: an older copy never fills its place. */
        val taken = HashSet<String>()

        fun isTaken(name: String) = generateSequence(name) { if (it.isEmpty()) null else it.substringBeforeLast('/') }.any { it in taken }
    }

    /**
     * Everything in the installed app's folder, down to the bottom: its path, and a file's size and date. Empty when it
     * is not installed. A link is not gone through.
     * shortcut: 12 folders deep, as a link back to its own folder has no end on a server that lists links as folders;
     * more when an app has real ones deeper.
     */
    private fun contents(id: String): Set<String> {
        val seen = HashSet<String>()
        fun into(folder: FtpEntry, depth: Int) {
            control.check()
            seen += folder.path + "/"
            if (folder.isSymlink || depth > 12) return
            for (entry in files.listAll(folder.path)) if (entry.isDirectory) into(entry, depth + 1) else seen += "${entry.path} ${entry.size} ${entry.modified}"
        }
        onConsole(StoreFailure.ConsoleWouldNotRead) { if (files.listOrNull(HOMEBREW) != null) listed("$HOMEBREW/$id")?.let { into(it, 0) } }
        return seen
    }

    /**
     * The app in [staging] takes its place, and what the user added to the copy it replaces goes on into it; nothing is
     * replaced when the installed app is no longer as it was [before], or [staging] is not all of [archive]. The names in [PREVIOUS] are the PC Store's
     * (`StoreInstaller::install`), so each app goes on with what the other left:
     * - `<ID>-moving-<n>`: files still going on, perhaps of an update that was cut. The next one goes on with it.
     * - `<ID>-<n>`: gone through. No update touches it again or deletes it: a file of the app that the user changed is only there.
     * - `<ID>`: an older OrbisLink's: gone through like the first, as the oldest.
     * - `<ID>-replaced`: an older OrbisLink TV's, left as it is.
     *
     * Returns what stayed behind, and every copy that is there now, by name.
     */
    private fun goLive(one: CatalogueApp, staging: String, archive: AppArchive, before: Set<String>): Pair<List<String>, List<String>> {
        val id = one.titleId
        val version = NewVersion("$HOMEBREW/$id", archive.folders.mapTo(HashSet()) { "/$it" }, archive.files.mapTo(HashSet()) { "/${it.first}" })
        val kept = "$PREVIOUS/$id"
        files.makeDir(HOMEBREW)
        files.makeDir(PREVIOUS)
        fun numbered(entries: List<FtpEntry>, prefix: String) = entries
            .mapNotNull { entry -> Regex("$prefix([1-9][0-9]{0,5})").matchEntire(entry.name)?.let { it.groupValues[1].toInt() to entry } }
            .sortedByDescending { it.first }
        // The app before the copies: what left its folder by now is then among them.
        if (contents(id) != before) throw StoreException(StoreFailure.AppChanged)
        val app = onConsole(StoreFailure.ConsoleWouldNotRead) { listed(version.path) } // none: an update was cut between the two renames below, or the app was removed
        val earlier = onConsole(StoreFailure.ConsoleWouldNotRead) { files.listAll(PREVIOUS) }
        val moving = numbered(earlier, "$id-moving-")
        val newest = (moving.firstOrNull()?.first ?: 0) + if (app != null) 1 else 0
        val aside = "$kept-moving-$newest"
        // The newest first: of two files with one name, that is the one in use.
        val copies = listOfNotNull(app?.copy(path = aside)) + moving.map { it.second } + earlier.filter { it.name == id }
        // Another device's Storage may have deleted from it, down to here.
        if (lacking(staging, archive).isNotEmpty()) throw StoreException(StoreFailure.SentNotWhole)
        // Last of all, as that look takes long: another device may have put a newer version there meanwhile.
        if (!one.sharesId && (Catalogue.compareContentVersions(one.contentVersion, files.folderVersion(id)) ?: 0) < 0) throw StoreException(StoreFailure.AppChanged)
        fun cut() = StoreException(StoreFailure.UpdateCut, copies.singleOrNull()?.path ?: PREVIOUS) // the user's files may be in any
        try {
            if (app != null) move(version.path, aside)
            move(staging, version.path)
        } catch (e: FtpException) {
            val last = copies.firstOrNull()?.path ?: throw e
            if (app != null) runCatching { files.rename(aside, version.path) }
            if (runCatching { requireStill(sure = true); listed(last) == null }.getOrDefault(false)) throw e // back in place
            throw cut()
        }
        // That deletion ends with the old name: what it took by then is seen here. Left as it is, for the next install: by now
        // it may be another device's, or have files of the user's. Without an answer nothing is known to be missing.
        if (runCatching { lacking(version.path, archive) }.getOrNull().orEmpty().isNotEmpty()) throw if (copies.isEmpty()) StoreException(StoreFailure.AppNotWhole) else cut()

        var gone = false
        val left = copies.map { copy ->
            // Each request to a console that is gone is a wait of many seconds.
            if (gone) listOf("") else try {
                carryOver(copy, version)
            } catch (_: StoreException) {
                gone = true
                listOf("")
            }
        }
        // Last of all their numbers, the oldest first, so that no update finds one without the newer ones. With a newer
        // copy there by now, another device is updating and takes from these too: they keep the names it knows.
        val now = if (gone) null else runCatching { files.listAll(PREVIOUS) }.getOrNull()
        val ours = now != null && (numbered(now, "$id-moving-").firstOrNull()?.first ?: 0) <= newest
        var number = now?.let { numbered(it, "$id-").firstOrNull()?.first } ?: 0
        val there = (now ?: copies).mapTo(LinkedHashSet()) { it.path }
        val stayed = copies.zip(left).asReversed().flatMap { (copy, names) ->
            val path = if (ours) numberedOrNot(copy.path, "$kept-${++number}") else copy.path
            there -= copy.path
            there += path
            names.map { path + it }
        }
        return stayed to there.map { it.substringAfterLast('/') }.filter { it == id || it.startsWith("$id-") }
    }

    /** Where [copy] is after the try to name it [own]. In doubt [own]: a copy that kept its name is told again next time. */
    private fun numberedOrNot(copy: String, own: String): String {
        val seen = { runCatching { listed(copy) != null }.getOrNull() }
        if (seen() == null) return copy
        val refused = try {
            files.rename(copy, own)
            false
        } catch (e: FtpException) {
            e.final
        }
        return if (refused || seen() == true) copy else own
    }

    /**
     * What [from] has and the new [version] lacks goes on into it, links as links; nothing there is ever replaced. Returns
     * what stayed in [from], "" for all of it: a refused move, a name that changed its kind or that a newer copy or the
     * app has too, a link where the version has a folder, a folder that could not be read. Throws [StoreFailure.ConsoleLost] at the first sign of it.
     */
    private fun carryOver(from: FtpEntry, version: NewVersion): List<String> {
        val left = ArrayList<String>()
        fun stays(name: String) {
            left += name
            version.taken += name
        }
        fun carry(name: String, block: () -> Unit) {
            try {
                block()
            } catch (e: FtpException) {
                stays(name)
                if (!e.final && isGone()) throw StoreException(StoreFailure.ConsoleLost)
            }
        }
        fun into(folder: String) {
            val entries = files.listAll(from.path + folder)
            if (entries.isEmpty()) return // not asked about, as on the PC: the question would delete it
            if (!isFull(from.path + folder)) return stays(folder)
            for (entry in entries) {
                val name = "$folder/${entry.name}"
                when {
                    entry.isDirectory && name in version.folders -> carry(name) { into(name) }
                    !entry.isDirectory && !entry.isSymlink && name in version.files -> {} // the new version's own
                    version.isTaken(name) -> stays(name)
                    else -> {
                        version.taken += name
                        // Looked for right before each move: some servers rename over a file without a word.
                        carry(name) { if (listed(version.path + name) != null) stays(name) else move(from.path + name, version.path + name) }
                    }
                }
            }
        }
        if (from.isDirectory) carry("") { into("") } else stays("")
        return left
    }

    /** After an answer that never came: whether it was the console going away, or silent when asked who it is, not that one answer lost. */
    private fun isGone() = try {
        files.listAll(PREVIOUS)
        !control.isStill(sure = true)
    } catch (again: FtpException) {
        !again.final
    }

    /** A rename whose answer was lost was done only if the new name is there and the old one is seen gone; one said to be done, unless the old name is still there. */
    private fun move(from: String, to: String) {
        try {
            files.rename(from, to)
        } catch (e: FtpException) {
            val done = try { listed(to) != null && listed(from) == null } catch (_: FtpException) { false }
            if (e.final || !done) throw e
            return
        }
        if (runCatching { listed(from) }.getOrNull() != null) throw FtpException("not renamed", final = true)
    }

    private fun listed(path: String) = files.listAll(path.substringBeforeLast('/')).firstOrNull { it.name == path.substringAfterLast('/') }

    /** Takes a catalogue app off the home screen's folder. Its saves are the system's and stay. */
    fun remove(titleId: String): StoreOutcome {
        control.at(Stage.Removing, stoppable = false)
        requirePlain(titleId)
        return onConsole {
            val target = "$HOMEBREW/$titleId"
            if (onConsole(StoreFailure.ConsoleWouldNotRead) { files.listOrNull(target) } == null) return@onConsole StoreOutcome(R.string.hbstore_not_installed)
            // Open question for the owner, delete instead of move: `removeTree(target); val kept = ""` is the whole change.
            val kept = moveAside(target, REMOVED, titleId)
            StoreOutcome(R.string.hbstore_removed_app, kept)
        }
    }

    private fun moveAside(path: String, folder: String, titleId: String): String {
        files.makeDir(ROOT)
        files.makeDir(folder)
        val there = onConsole(StoreFailure.ConsoleWouldNotRead) { files.listAll(folder) }.mapTo(HashSet()) { it.name }
        // An app moved there twice keeps both copies.
        val kept = "$folder/${freeName(titleId) { it in there }}"
        try {
            move(path, kept)
        } catch (e: FtpException) {
            if (runCatching { listed(path) != null }.getOrDefault(false)) throw e // still in place
            throw StoreException(StoreFailure.RemovalCut, kept)
        }
        return kept
    }

    private fun freeName(name: String, taken: (String) -> Boolean) =
        generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name-$it" }.first { !taken(it) }

    /** An official tool ([verified] gives its checked bytes) into the payload folder; nothing is run or set to start. */
    fun putTool(folder: String, fileName: String, verified: () -> ByteArray): StoreOutcome {
        control.at(Stage.Checking)
        val bytes = verified()
        control.check()
        control.at(Stage.Sending, 0, bytes.size.toLong())
        // "kstuff.elf" is what this app called kstuff-lite's before; by that name alone it may be another's too.
        fun sameTool(name: String) = name != fileName &&
            (PayloadLayout.payloadKey(name) == PayloadLayout.payloadKey(fileName) || PayloadLayout.knownPayload(fileName)?.let { it == PayloadLayout.knownPayload(name) } == true)
        val others = onConsole {
            requireStill(sure = true)
            files.makeDir(folder)
            val target = "$folder/$fileName"
            // Not names the payload menus list, and no other device's.
            val part = "$target$arriving"
            val old = "$target.orbislink-$installation-old" // the earlier one, set aside
            val there = onConsole(StoreFailure.ConsoleWouldNotRead) { files.listAll(folder) }.associateBy { it.name }
            if (there[fileName]?.isDirectory == true) throw StoreException(StoreFailure.ToolIsFolder, target)
            val left = old.substringAfterLast('/') in there // of an earlier run
            // What may go back: with a tool in place, or one deleted since, the earlier run ended well (its new file is gone too) and its old one is out of date.
            var aside = left && part.substringAfterLast('/') in there && fileName !in there
            try {
                files.upload(part) { it.write(bytes) }
                if (fileName in there) {
                    if (left) files.delete(old)
                    aside = true
                    move(target, old)
                }
                move(part, target)
            } catch (e: Exception) {
                // Another device may have put its own there meanwhile.
                if (aside) runCatching { if (listed(target) == null) files.rename(old, target) }
                // Not back: the new file stays too, and the next run knows by it that this one did not end.
                if (aside && runCatching { listed(target) }.getOrNull() == null) throw StoreException(StoreFailure.ToolCut)
                runCatching { files.delete(part) }
                throw e
            }
            if (left || aside) runCatching { files.delete(old) }
            there.values.filter { !it.isDirectory && sameTool(it.name) }.map { it.name }
        }
        return StoreOutcome(R.string.hbstore_tool_put, "$folder/$fileName", others = others)
    }

    /**
     * What is on the console's drives of what OrbisLink sends or keeps, whoever's it is, for the user to see. Not to be
     * asked while a job of this TV's runs: its own folder would be among them.
     */
    fun leftovers(): Leftovers = onConsole {
        val found = ArrayList<Leftover>()
        var whole = true
        fun <T> reading(otherwise: T, block: () -> T): T = try {
            control.check()
            block()
        } catch (e: FtpException) {
            if (!e.final && isGone()) throw e // else only that folder, on a drive with a fault
            whole = false
            otherwise
        }
        // No app of ours makes a link, nor a name with a folder in it.
        fun list(folder: String) = reading(emptyList()) { files.listAll(folder).filterNot { it.isSymlink || '/' in it.name || it.name == ".." } }
        fun add(kind: Leftover.Kind, entry: FtpEntry, name: String?) = reading(Unit) {
            val called = name ?: if (entry.isDirectory) files.listAll(entry.path).minOfOrNull { it.name }?.removeSuffix(".orbislink-part") else null
            found += Leftover(kind, entry.path, called ?: entry.name, entry.isDirectory, sizeOf(entry), entry.modified)
        }
        val inPlace = reading(emptyList()) { files.listOrNull(HOMEBREW).orEmpty() }.map { it.name }
        for (drive in listOf("/data") + (0..7).map { "/mnt/usb$it" } + (0..1).map { "/mnt/ext$it" }) {
            val there = reading(emptyList()) {
                files.listOrNull("$drive/orbislink") ?: emptyList<FtpEntry>().also {
                    // Its drive lists it: it is there, and could not be opened.
                    if (files.listOrNull(drive).orEmpty().any { it.name == "orbislink" && it.isDirectory }) whole = false
                }
            }.map { it.name }
            if ("staging" in there) for (entry in list("$drive/orbislink/staging")) when {
                !entry.isDirectory || !entry.name.matches(INSTALLATION) -> add(Leftover.Kind.OldNames, entry, entry.name.takeIf { !it.matches(OLD_JOB) })
                entry.path != own -> list(entry.path).forEach { add(Leftover.Kind.Other, it, null) }
                else -> list(entry.path).forEach { add(if (unfinished.isHanded(it.path)) Leftover.Kind.Handed else Leftover.Kind.Mine, it, null) }
            }
            for ((folder, kind) in listOf("previous" to Leftover.Kind.Previous, "removed" to Leftover.Kind.Removed)) {
                if (folder in there) list("$drive/orbislink/$folder").forEach {
                    val app = it.name.substringBefore('-')
                    add(if (kind == Leftover.Kind.Previous && app !in inPlace) Leftover.Kind.Only else kind, it, app)
                }
            }
        }
        Leftovers(found, whole)
    }

    /** Everything in [entry]. shortcut: 12 folders deep, as [contents]. */
    private fun sizeOf(entry: FtpEntry, depth: Int = 0): Long = when {
        !entry.isDirectory -> entry.size
        entry.isSymlink || depth > 12 -> 0
        else -> {
            control.check()
            files.listAll(entry.path).sumOf { sizeOf(it, depth + 1) }
        }
    }

    /** Deletes [one], if it is still what was listed and asked about: something that is being written to is not. */
    fun removeLeftover(one: Leftover): StoreOutcome {
        control.at(Stage.Deleting, stoppable = false)
        val same = onConsole(StoreFailure.ConsoleWouldNotRead) { ifThere { listed(one.path)?.let { it.isDirectory == one.folder && (one.folder || it.modified == one.modified) && sizeOf(it) == one.size } } }
        if (same != true) throw StoreException(StoreFailure.LeftoverChanged)
        // Its folder has it in, so asking deletes nothing: one that is a link leads out of OrbisLink's own.
        var folder = one.path.substringBeforeLast('/')
        while (!folder.endsWith("/orbislink")) {
            val real = onConsole { try { isFull(folder) } catch (e: FtpException) { if (!e.final) throw e; false } }
            if (!real) throw StoreException(StoreFailure.DeleteUnsure, folder, deleted = false)
            folder = folder.substringBeforeLast('/')
        }
        // Asked about as the earlier copy of an app that is there: without the app, or in doubt, it may be the only one.
        if (one.kind == Leftover.Kind.Previous && onConsole { given { files.list(HOMEBREW) } }.orEmpty().none { it.name == one.name }) throw StoreException(StoreFailure.LeftoverChanged)
        onConsole { requireStill(sure = true) } // what is in [own] too, which [SameConsole] leaves to a refusal
        removeTree(one.path)
        unfinished -= one.path
        if (one.path.startsWith("$own/")) runCatching { files.removeDir(own) }
        return StoreOutcome(R.string.storage_deleted)
    }

    /** Makes a folder for one job. Another app at work on this console has its own, and neither ever touches the other's. */
    private fun startJob(): String = onConsole {
        requireStill(sure = true)
        files.makeDir(ROOT)
        files.makeDir(STAGING)
        files.makeDir(own)
        // What a run that stopped was still sending. Not there by its own folder: an earlier version's, left for the user.
        for (path in unfinished.all()) if (!path.startsWith("$own/") || runCatching { removeTree(path) }.isSuccess) unfinished -= path
        val job = "$own/${newJob()}"
        unfinished += job
        files.makeDir(job)
        job
    }

    /** Deletes what is left of [job], or the next one does. */
    private fun endJob(job: String) {
        unfinished += job
        runCatching {
            removeTree(job)
            unfinished -= job
            files.removeDir(own) // refused while another job's is in it
        }
    }

    /**
     * Deletes [path] and what is in it, a link as itself, never what it leads to ([ConsoleFiles.removeFolderOrLink]). What
     * stops it is thrown for the user to read: the folder or file, and, once inside [path], whether anything already went.
     */
    private fun removeTree(path: String) {
        var at = path
        var doubt = false
        var inside = false
        var some = false
        fun remove(entry: FtpEntry) {
            at = entry.path
            if (!entry.isDirectory) files.delete(entry.path) else try {
                files.removeFolderOrLink(entry.path)
            } catch (e: FtpException) {
                doubt = e.final && !e.notEmpty
                if (!e.notEmpty) throw e
                inside = true
                files.listAll(entry.path).forEach { remove(it) }
                at = entry.path
                files.removeDir(entry.path)
            }
            some = true
        }
        try {
            listed(path)?.let { remove(it) }
        } catch (e: FtpException) {
            val failure = if (!e.final) StoreFailure.ConsoleLost else if (doubt) StoreFailure.DeleteUnsure else StoreFailure.DeleteRefused
            // An answer that never came may have been a yes: "nothing" is said only after a no.
            throw StoreException(failure, at, deleted = some.takeIf { inside && (it || e.final) })
        }
    }

    /**
     * Whether [path], listed as a folder, is one with something in it, to go into; an empty one is gone after this. Throws
     * for a link: the PS5's servers list one as the folder it leads to, and only RMD's answer tells them apart. Without
     * DELE, as the PC's askFolder: that would delete the user's link.
     */
    private fun isFull(path: String): Boolean = try {
        files.removeDir(path)
        false
    } catch (e: FtpException) {
        if (!e.notEmpty) throw e
        true
    }

    private fun requirePlain(titleId: String) = require(Regex("[A-Z0-9]{9}").matches(titleId)) { "not a title ID" }

    private class Copied(private val out: OutputStream, private val copy: ByteArrayOutputStream) : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            out.write(bytes, offset, length)
            if (copy.size() < 1 shl 20) copy.write(bytes, offset, length)
        }
    }

    companion object {
        const val ROOT = "/data/orbislink"
        const val STAGING = "$ROOT/staging"
        const val PREVIOUS = "$ROOT/previous"
        const val REMOVED = "$ROOT/removed"
        private val INSTALLATION = Regex("[0-9a-f]{8}")
        private val OLD_JOB = Regex("[0-9a-f]{16}") // OrbisLink's queue, up to 1.4.5
        private const val BLOCK = 64 * 1024
        private const val POLL_MS = 1_000L
        private const val NO_START_MS = 60_000L
        private const val BUSY_MS = 120_000L
        private const val STALLED_MS = 180_000L
        private const val LOG_END = 64L * 1024
        private const val STOP_TRIES = 3
        private const val LOST_POLLS = 3
        private const val LOST_MS = 30_000L
        private val MAGIC = byteArrayOf(0x7F, 'C'.code.toByte(), 'N'.code.toByte(), 'T'.code.toByte())
    }
}

private fun java.io.InputStream.readUpTo(size: Int): ByteArray {
    val out = ByteArray(size)
    var got = 0
    while (got < size) {
        val n = read(out, got, size - got)
        if (n < 0) break
        got += n
    }
    return out.copyOf(got)
}
