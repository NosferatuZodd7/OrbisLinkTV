// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.content.Context
import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.security.MessageDigest

/**
 * How a job ended well: a sentence (%1$s the app's name, %2$s [detail]). [left]: where on the console files of the
 * user's stayed that an update could not take into the new version.
 */
data class StoreOutcome(@param:StringRes val message: Int, val detail: String = "", val left: List<String> = emptyList()) {
    fun text(context: Context, app: String): String {
        val message = context.getString(message, app, detail)
        if (left.isEmpty()) return message
        val more = if (left.size > SHOWN) " (+${left.size - SHOWN})" else ""
        return message + " " + context.getString(R.string.hbstore_files_left, left.take(SHOWN).joinToString() + more)
    }

    private companion object {
        const val SHOWN = 5
    }
}

/** The user stopped the job. */
internal class StoreCancelled : Exception()

/** What a running job tells and is told. */
internal interface JobControl {
    /** Throws [StoreCancelled] once the user has cancelled; called between blocks. */
    fun check()

    /** [stoppable] false: past the point where cancelling still does something. */
    fun at(stage: Stage, done: Long = 0, total: Long = 0, stoppable: Boolean = true)
}

/**
 * The Store's work on one console, one job at a time ([StoreJobs]). Files only pass through the TV: they are checked on
 * the way into [STAGING] on the console and count only once whole. Blocking; every failure is a [StoreException].
 */
internal class StoreWork(
    private val files: ConsoleFiles,
    private val control: JobControl,
    /** Staged packages an installer may still be reading ([StoreJobs.reading]): nothing here deletes or writes over them. */
    private val reading: MutableSet<String>,
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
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
        val installed = onConsole { files.listOrNull(APPS) }.orEmpty().any { it.isDirectory && it.name.equals(app.titleId, ignoreCase = true) }
        if (installed && !installer.uninstalls) throw StoreException(StoreFailure.DeleteFirst)
        if (installed && !agreedToReplace) throw StoreException(StoreFailure.AlreadyInstalled)

        makeStaging()
        val staged = freeName(app.titleId) { "$STAGING/$it.pkg" in reading }.let { "$STAGING/$it.pkg" }
        inUse = false
        try {
            val size = send(app, web, staged)
            control.check()
            val finished = (if (installer.takesPath) null else serve(staged, size, console, installer.local!!)).use { server ->
                // Last: nothing that can still go wrong on this TV comes after it.
                if (installed) talking(installer) { uninstall(app.titleId) }
                follow(installer, server?.url ?: staged, app.titleId, size, server)
            }
            return StoreOutcome(if (finished) R.string.hbstore_installed else R.string.hbstore_install_followed)
        } finally {
            // One kept goes before the first install of another run of the app.
            if (inUse) reading += staged else runCatching { files.delete(staged) }
        }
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
        onConsole { files.size(staged) }?.let { if (it != sent) throw StoreException(StoreFailure.ConsoleWouldNotWrite) }
        return sent
    }

    /**
     * Starts the install and stays until the console has the whole package. True when it said so (or the task left its
     * list, as the PC reads it); false when nothing moves any more and nothing says why: the console goes on by itself.
     * However else it ends, the installer is told to stop.
     */
    private fun follow(installer: Installer, target: String, titleId: String, size: Long, server: StagedFileServer?): Boolean {
        control.at(Stage.Installing, 0, size, stoppable = installer.stops)
        inUse = installer.takesPath
        val task = talking(installer) {
            try {
                install(target)
            } catch (e: StoreException) {
                // A refusal is certain. No answer, or one that is not a refusal, is not: it may have begun, and nexHEN
                // can be asked by the path.
                inUse = inUse && (e.failure == silent || e.failure == StoreFailure.InstallerChanged) && !stopped(installer, target)
                throw e
            }
        }
        try {
            return watch(installer, task, titleId, size, server).also { finished -> if (finished) inUse = false }
        } catch (e: Exception) {
            if (stopped(installer, task)) inUse = false
            if (e !is StoreCancelled || !inUse) throw e
            // It could not be told, and has the file: it goes on by itself, unless the whole console went away.
            onConsole { files.listOrNull(STAGING) }
            return false
        }
    }

    /** One lost answer says nothing: a few tries. */
    private fun stopped(installer: Installer, task: String): Boolean {
        if (!installer.stops) return false
        repeat(STOP_TRIES) {
            if (it > 0) sleep(POLL_MS)
            if (installer.stop(task)) return true
        }
        return false
    }

    private fun watch(installer: Installer, task: String, titleId: String, size: Long, server: StagedFileServer?): Boolean {
        val started = now()
        var moved = started
        var done = 0L
        var gone = 0
        var missed = 0 // polls in a row the console did not answer in any way
        var missedSince = 0L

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
                installer.progress(task).also { if (answered) missed = 0 }
            } catch (e: StoreException) {
                if (e.failure != installer.silent) throw e
                // Closed meanwhile (the console downloads on without it), or the whole console went away.
                answered = false
                if (server != null) look { files.listOrNull(STAGING) }
                null
            }
            if (step?.finished == true) return true
            // What the installer does not count is seen elsewhere: in what this TV served, or in the console's own copy.
            val seen = when {
                server != null -> maxOf(step?.doneBytes ?: 0, server.served)
                step != null -> (size * step.percent / 100).toLong()
                else -> look { files.size("$APPS/$titleId/app.pkg") } ?: 0
            }
            if (missed >= LOST_POLLS && now() - missedSince >= LOST_MS) throw StoreException(StoreFailure.ConsoleLost)
            // A task no longer in the installer's list ended; one whose installer closed ended if the console has it all.
            gone = if (step == null && (answered || seen >= size)) gone + 1 else 0
            if (gone >= 3 && (server == null || seen >= size)) return true
            if (seen > done) {
                done = seen
                moved = now()
                control.at(Stage.Installing, minOf(done, size), size, stoppable = installer.stops)
            }
            if (missed > 0) continue // first whether the console is still there
            if (server != null && done == 0L && now() - started > NO_START_MS) throw StoreException(StoreFailure.NotFetched)
            if (now() - moved > STALLED_MS) {
                if (server == null) return false
                throw StoreException(StoreFailure.CouldNotFetch)
            }
        }
    }

    /** Runs an installer's call; when it does not answer, whether that is the installer or the whole console. */
    private fun <T> talking(installer: Installer, call: Installer.() -> T): T = try {
        installer.call()
    } catch (e: StoreException) {
        if (e.failure == installer.silent) onConsole { files.listOrNull(STAGING) }
        throw e
    }

    /**
     * A catalogue app (PS5): its folder unpacked into staging as the archive streams by, moved to where ShadowMountPlus
     * looks only once the archive's SHA-256 is the signed one's. The copy it replaces is kept in [PREVIOUS], and what
     * the user added to it goes on into the new one (`StoreInstaller::install` on the PC).
     */
    fun installFolder(app: CatalogueApp, detail: CatalogueDetail, web: Downloader): StoreOutcome {
        control.at(Stage.Checking)
        val id = app.titleId
        requirePlain(id)
        if (!Regex("[0-9a-f]{64}").matches(detail.sha256)) throw StoreException(StoreFailure.ArchiveHash)
        val size = online(StoreFailure.DownloadBroke) { web.body(detail.artifactUrl, "0-0").use { it.total } }
        val archive = AppArchive.open(size, id) { offset, length ->
            online(StoreFailure.DownloadBroke) {
                web.body(detail.artifactUrl, "$offset-${offset + length - 1}").use { it.input.readUpTo(length) }
            }
        }
        makeStaging()
        val staging = "$STAGING/$id"
        onConsole { removeTree(staging) }
        var live = false
        try {
            onConsole {
                files.makeDir(staging)
                archive.folders.forEach { files.makeDir("$staging/$it") }
            }
            val param = ByteArrayOutputStream()
            val sha256 = SteadyDownload(web, detail.artifactUrl, pause = ::waitToRetry).use { input ->
                archive.unpack(input, passed = { control.check(); control.at(Stage.Sending, it, size) }) { path, write ->
                    onConsole { files.upload("$staging/$path") { out -> write(if (path == AppArchive.PARAM) Copied(out, param) else out) } }
                }
            }
            if (sha256 != detail.sha256) throw StoreException(StoreFailure.ArchiveHash)
            val declared = (param(param.toByteArray()) ?: throw StoreException(StoreFailure.ArchiveDamaged)).text("titleId")
            if (declared.isNotEmpty() && declared != id) throw StoreException(StoreFailure.ArchiveOtherApp, declared.take(32))

            control.check()
            control.at(Stage.HomeScreen, stoppable = false)
            val opened = openToAll(listOf(staging) + (archive.folders + archive.files.map { it.first }).map { "$staging/$it" })
            val left = onConsole { goLive(id, staging) }
            live = true
            return StoreOutcome(if (opened) R.string.hbstore_installed_app else R.string.hbstore_installed_app_closed, left = left)
        } finally {
            if (!live) runCatching { removeTree(staging) }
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
     * The app in [staging] takes its place; the copy it replaces waits in [PREVIOUS], and what the user added to it goes
     * on into the new one. Nothing in [PREVIOUS] is deleted unless the app's folder has it too. Returns what stayed behind.
     */
    private fun goLive(id: String, staging: String): List<String> {
        val target = "$HOMEBREW/$id"
        val previous = "$PREVIOUS/$id"
        files.makeDir(HOMEBREW)
        files.makeDir(PREVIOUS)
        val copies = files.listAll(PREVIOUS).map { it.name }
        // Set aside by an earlier update, perhaps one that was cut before it could say so.
        val left = copies.filter { it.startsWith("$id-") }.mapTo(ArrayList()) { "$PREVIOUS/$it" }
        val replacing = files.listOrNull(target) != null
        // With no app in place, that copy is the app: an update was cut between the two renames below.
        if (replacing && id in copies) left += clearPrevious(id, previous, target)
        try {
            if (replacing) move(target, previous)
            move(staging, target)
        } catch (e: FtpException) {
            if (replacing) runCatching { files.rename(previous, target) }
            throw e
        }
        if (replacing || id in copies) left += carryOver(previous, target)
        return left
    }

    /** An earlier update's copy makes room: what it still has of the user's goes in now, or the copy is set aside. */
    private fun clearPrevious(id: String, previous: String, target: String): List<String> {
        val left = carryOver(previous, target)
        if (left.isEmpty()) {
            try {
                removeTree(previous)
                return left
            } catch (e: FtpException) {
                if (!e.final) throw e
            }
        }
        val aside = moveAside(previous, PREVIOUS, id)
        return left.ifEmpty { listOf(previous) }.map { aside + it.removePrefix(previous) }
    }

    /**
     * What [from] has and [to] lacks goes into [to], links as links; nothing in [to] is ever replaced. Returns the paths
     * that stayed in [from]: a refused move, a file where [to] has a folder or a link, a folder that could not be read.
     */
    private fun carryOver(from: String, to: String): List<String> {
        val left = ArrayList<String>()
        fun into(inside: String) {
            val there = files.listAll(to + inside).associateBy { it.name }
            for (entry in files.listAll(from + inside)) {
                val child = "$inside/${entry.name}"
                val same = there[entry.name]
                try {
                    when {
                        same == null -> move(from + child, to + child)
                        same.isDirectory && entry.isDirectory -> into(child)
                        same.isDirectory != entry.isDirectory || same.isSymlink != entry.isSymlink -> left += from + child
                    }
                } catch (e: FtpException) {
                    left += from + child
                    if (!e.final) files.listAll(to) // a console that is gone ends it here, not at every file
                }
            }
        }
        try {
            if (listed(from)?.isSymlink == true) left += from else into("")
        } catch (_: FtpException) {
            left += from // and whatever else is in it
        }
        return left
    }

    /** A rename whose answer was lost may have been done all the same: then the name is gone from its folder. */
    private fun move(from: String, to: String) {
        try {
            files.rename(from, to)
        } catch (e: FtpException) {
            if (e.final || listed(from) != null) throw e
        }
    }

    private fun listed(path: String) = files.listAll(path.substringBeforeLast('/')).firstOrNull { it.name == path.substringAfterLast('/') }

    /** Takes a catalogue app off the home screen's folder. Its saves are the system's and stay. */
    fun remove(titleId: String): StoreOutcome {
        control.at(Stage.HomeScreen, stoppable = false)
        requirePlain(titleId)
        return onConsole {
            val target = "$HOMEBREW/$titleId"
            if (files.listOrNull(target) == null) return@onConsole StoreOutcome(R.string.hbstore_not_installed)
            // Open question for the owner, delete instead of move: `removeTree(target); val kept = ""` is the whole change.
            val kept = moveAside(target, REMOVED, titleId)
            StoreOutcome(R.string.hbstore_removed_app, kept)
        }
    }

    private fun moveAside(path: String, folder: String, titleId: String): String {
        files.makeDir(ROOT)
        files.makeDir(folder)
        val there = files.listAll(folder).mapTo(HashSet()) { it.name }
        // An app moved there twice keeps both copies.
        return "$folder/${freeName(titleId) { it in there }}".also { move(path, it) }
    }

    private fun freeName(titleId: String, taken: (String) -> Boolean) =
        generateSequence(1) { it + 1 }.map { if (it == 1) titleId else "$titleId-$it" }.first { !taken(it) }

    /** An official tool ([verified] gives its checked bytes) into the payload folder; nothing is run or set to start. */
    fun putTool(folder: String, fileName: String, verified: () -> ByteArray): StoreOutcome {
        control.at(Stage.Checking)
        val bytes = verified()
        control.check()
        control.at(Stage.Sending, 0, bytes.size.toLong())
        onConsole {
            files.makeDir(folder)
            val part = "$folder/$fileName.part"
            try {
                files.upload(part) { it.write(bytes) }
                if (files.list(folder).any { it.name == fileName }) files.delete("$folder/$fileName")
                files.rename(part, "$folder/$fileName")
            } catch (e: Exception) {
                runCatching { files.delete(part) }
                throw e
            }
        }
        return StoreOutcome(R.string.hbstore_tool_put, "$folder/$fileName")
    }

    private fun makeStaging() = onConsole {
        files.makeDir(ROOT)
        files.makeDir(STAGING)
        // Packages of an earlier run: only the TV puts files here (the PC's Store has folders).
        files.listAll(STAGING).filter { !it.isDirectory && it.path !in reading }.forEach { files.delete(it.path) }
    }

    private fun removeTree(path: String) {
        for (entry in files.listOrNull(path, files::listAll) ?: return) if (entry.isDirectory) removeTree(entry.path) else files.delete(entry.path)
        files.removeDir(path)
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
        private const val BLOCK = 64 * 1024
        private const val POLL_MS = 1_000L
        private const val NO_START_MS = 60_000L
        private const val STALLED_MS = 180_000L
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
