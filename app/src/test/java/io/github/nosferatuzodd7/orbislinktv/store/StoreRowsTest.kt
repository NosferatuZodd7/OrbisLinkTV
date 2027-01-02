package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockDetect
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the Store shows for a console, and whether it shows at all. */
@RunWith(RobolectricTestRunner::class) // org.json, for param.json
class StoreRowsTest {
    private fun folder(id: String, name: String = id, version: String = "01.000.000", available: Boolean = true, installable: Boolean = available) =
        CatalogueApp(id, name, "app", "Alguém", version, version, available, installable, 5, "")

    private fun pkg(id: String, version: String = "1.0", firmware: String = "5.05", ps5Version: String = "", ps5Firmware: String = "", ps5Size: String = "", description: String = "") =
        PackageApp(id, "$id do PKG-Zone", description, "Alguém", version, "26 MB", "HomeBrew", firmware, "", "https://api.pkg-zone.com/x", "", ps5Version, ps5Firmware, ps5Size)

    private fun note(app: PackageApp, isPs5: Boolean) =
        storeRows(emptyList(), listOf(app), Installed(), isPs5).single().sources.single().note

    @Test
    fun aPackageGoesWhereTheStoreSaysItRuns() {
        assertNull(note(pkg("LAPY00000"), isPs5 = false))
        assertEquals(StoreNote.Ps4Only, note(pkg("LAPY00000"), isPs5 = true))
        assertEquals(StoreNote.Ps5Only, note(pkg("LAPY00000", firmware = "ps5_supported"), isPs5 = false))
        assertNull(note(pkg("LAPY00000", firmware = "5.05, ps5_supported"), isPs5 = false))
        assertNull(note(pkg("LAPY00000", firmware = "5.05, ps5_supported"), isPs5 = true))
        assertEquals(StoreNote.Ps5Only, note(pkg("PPSA99999"), isPs5 = false))
        // One package is handed out: on a PS5 only when its PS5 build is that one.
        assertEquals(StoreNote.Ps5Build, note(pkg("LAPY00000", ps5Firmware = "4.03", ps5Version = "1.2"), isPs5 = true))
        assertNull(note(pkg("LAPY00000", ps5Firmware = "4.03", ps5Version = "1.0", ps5Size = "26 MB"), isPs5 = true))
        assertEquals(StoreNote.Ps5Build, note(pkg("LAPY00000", ps5Firmware = "4.03", ps5Version = "1.0", ps5Size = "30 MB"), isPs5 = true))
    }

    @Test
    fun anAppFolderIsForThePs5Only() {
        fun note(app: CatalogueApp, isPs5: Boolean) = storeRows(listOf(app), emptyList(), Installed(), isPs5).single().sources.single().note
        assertNull(note(folder("PPSA99999"), isPs5 = true))
        assertEquals(StoreNote.Ps5Folder, note(folder("PPSA99999"), isPs5 = false))
        assertEquals(StoreNote.Soon, note(folder("PPSA99999", available = false), isPs5 = true))
        assertEquals(StoreNote.NotAFolder, note(folder("PPSA99999", installable = false), isPs5 = true))
    }

    @Test
    fun oneCardATitleTheFirstStoreNamesItTheNextFillsTheDescription() {
        val rows = storeRows(
            listOf(folder("PPSA99999", "Jogo de Exemplo")),
            listOf(pkg("LAPY00000"), pkg("PPSA99999", description = "Um jogo")),
            Installed(), isPs5 = true,
        )
        assertEquals(listOf("PPSA99999", "LAPY00000"), rows.map { it.titleId })
        assertEquals("Jogo de Exemplo", rows[0].name)
        assertEquals("Um jogo", rows[0].description)
        assertEquals(listOf(Origin.Catalogue, Origin.Packages), rows[0].sources.map { it.origin })
    }

    @Test
    fun anUpdateIsANewerVersionOfWhatIsInstalledThatThisConsoleTakes() {
        fun row(catalogue: List<CatalogueApp>, packages: List<PackageApp>, installed: Installed) = storeRows(catalogue, packages, installed, isPs5 = true).single()
        val folderIn = row(listOf(folder("PPSA99999", version = "01.000.002")), emptyList(), Installed(folders = mapOf("PPSA99999" to "01.000.001")))
        assertTrue(folderIn.update)
        assertEquals(InstalledAs.Folder, folderIn.installedAs)
        assertEquals("01.000.001", folderIn.installedVersion)
        assertFalse(row(listOf(folder("PPSA99999")), emptyList(), Installed(folders = mapOf("PPSA99999" to "")))
            .update) // a version the console does not say is not an update

        val installed = Installed(packages = mapOf("PPSA99999" to "1.00"))
        val pkgIn = row(emptyList(), listOf(pkg("PPSA99999", version = "1.1")), installed)
        assertTrue(pkgIn.update)
        assertEquals(InstalledAs.Package, pkgIn.installedAs)
        assertFalse(row(emptyList(), listOf(pkg("PPSA99999", version = "1.0")), installed).update)
        assertFalse(row(emptyList(), listOf(pkg("LAPY00000", version = "1.1")), Installed(packages = mapOf("LAPY00000" to "1.0"))).update) // PS4 only
    }

    // Of what the console has, only a newer version is offered, and each store's goes by its own version.
    @Test
    fun whatTheConsoleHasIsNotOfferedOnlyANewerVersionOfTheSameKind() {
        fun offered(catalogue: List<CatalogueApp>, packages: List<PackageApp>, installed: Installed, replaces: Boolean = true) =
            storeRows(catalogue, packages, installed, isPs5 = true).single().ready(replaces).map { it.origin }
        val folder = folder("PPSA99999", version = "01.000.002")
        for ((there, offers) in listOf("01.000.001" to 1, "01.000.002" to 0, "01.000.003" to 0, "" to 0)) {
            assertEquals(there, offers, offered(listOf(folder), emptyList(), Installed(folders = mapOf("PPSA99999" to there))).size)
        }
        val pkg = pkg("PPSA99999", version = "2.0")
        for ((there, offers) in listOf("1.0" to 1, "2.0" to 0, "2.00" to 0, "3.0" to 0)) {
            assertEquals(there, offers, offered(emptyList(), listOf(pkg), Installed(packages = mapOf("PPSA99999" to there))).size)
        }
        // In both stores and installed as a package: the newer package, and the folder never beside it.
        val both = Installed(packages = mapOf("PPSA99999" to "1.0"))
        assertEquals(listOf(Origin.Packages), offered(listOf(folder), listOf(pkg), both))
        assertEquals(emptyList<Origin>(), offered(listOf(folder), listOf(pkg), both, replaces = false))
        // Installed as a folder, a package of the same title has nothing there to be newer than.
        val folderThere = storeRows(listOf(folder), listOf(pkg), Installed(folders = mapOf("PPSA99999" to "01.000.002"), packages = mapOf("PPSA99999" to "1.0")), isPs5 = true).single()
        assertEquals(false to 0, folderThere.update to folderThere.ready(true).size)
        // An update cut halfway: the app is not in its place, whatever the home screen kept of it.
        val cut = storeRows(listOf(folder), emptyList(), Installed(packages = mapOf("PPSA99999" to "")), isPs5 = true).single()
        assertEquals(1, cut.ready(false).size)
        assertNull(cut.installedAs ?: cut.doubt)
    }

    // The one there may be the other app: its version says nothing, and only the question lets it be replaced, also when nobody knows what is there.
    @Test
    fun anAppWhoseIdAnotherOneUsesIsOfferedOverWhateverIsThereAndAsked() {
        val app = folder("PPSA99999", version = "01.000.002").copy(sharesId = true)
        for (there in listOf("01.000.001", "01.000.002", "02.000.000", "")) {
            val row = storeRows(listOf(app), listOf(pkg("PPSA99999")), Installed(folders = mapOf("PPSA99999" to there)), isPs5 = true).single()
            assertEquals(there, listOf(Origin.Catalogue), row.ready(true).map { it.origin })
            assertTrue(there, row.mayReplaceAnother(row.sources[0]))
        }
        fun asked(installed: Installed?) = storeRows(listOf(app), listOf(pkg("PPSA99999")), installed, isPs5 = true).single().let { row -> row.sources.map(row::mayReplaceAnother) }
        assertEquals(listOf(true, false), asked(null))
        assertEquals(listOf(false, false), asked(Installed()))
    }

    // Never an update nor an older version, nor what may be another app; one that a cut update left is ended by Install.
    @Test
    fun onlyTheVeryVersionThatIsThereCanBeRepaired() {
        val app = folder("PPSA99999", version = "01.000.002")
        fun row(app: CatalogueApp, there: String, isPs5: Boolean = true, cut: Set<String> = emptySet()) =
            storeRows(listOf(app), listOf(pkg("PPSA99999", version = "9.0")), Installed(folders = mapOf("PPSA99999" to there), cutUpdates = cut), isPs5).single()
        assertEquals(app, row(app, "01.000.002").repairable)
        assertEquals(0, row(app, "01.000.002").ready(true).size)
        for (there in listOf("01.000.001", "01.000.003", "")) assertNull(there, row(app, there).repairable)
        assertNull(row(app.copy(sharesId = true), "01.000.002").repairable)
        assertNull(row(app.copy(installable = false), "01.000.002").repairable)
        assertNull(row(app, "01.000.002", isPs5 = false).repairable)
        assertNull(row(app, "01.000.002", cut = setOf("PPSA99999")).repairable)
        for (installed in listOf(null, Installed(), Installed(packages = mapOf("PPSA99999" to "01.000.002")))) {
            assertNull(storeRows(listOf(app), listOf(pkg("PPSA99999", version = "01.000.002")), installed, isPs5 = true).single().repairable)
        }
    }

    // What the page says of a cut update, and Install with it, is only for what this console takes.
    @Test
    fun aCutUpdateIsEndedOnlyByWhatThisConsoleTakesAndNeverByAnOlderVersion() {
        val app = folder("PPSA99999", version = "01.000.002")
        fun finishes(app: CatalogueApp, there: String?, isPs5: Boolean = true) =
            storeRows(listOf(app), listOf(pkg("PPSA99999", version = "9.0")), Installed(folders = there?.let { mapOf("PPSA99999" to it) }.orEmpty(), cutUpdates = setOf("PPSA99999")), isPs5).single().sources.map { it.finishes }
        for (there in listOf("01.000.002", "", "1.0")) assertEquals(there, listOf(true, false), finishes(app, there))
        for (there in listOf("01.000.001", "01.000.003", null)) assertEquals("$there", listOf(false, false), finishes(app, there))
        assertEquals(listOf(false, false), finishes(app.copy(installable = false), ""))
        assertEquals(listOf(false, false), finishes(app, "", isPs5 = false))
    }

    // The console lists it from the first moment of an install, maybe another device's: neither installed nor to be sent.
    @Test
    fun aPackageWhoseVersionCannotBeReadIsNotSaidToBeInstalledNorOffered() {
        val console = FakeConsole().file("/user/app/LAPY00000/app.pkg", "1")
        fun row() = storeRows(emptyList(), listOf(pkg("LAPY00000")), readInstalled(console, isPs5 = false, offered = setOf("LAPY00000"))!!, isPs5 = false).single()
        assertNull(row().installedAs)
        assertEquals(Doubt.NoVersion, row().doubt)
        assertEquals(0, row().ready(true).size)
        console.file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "01.00"))
        assertEquals(InstalledAs.Package, row().installedAs)
        assertNull(row().doubt)
    }

    // A failed install leaves the folder behind, with nothing in it and no app on the home screen to delete.
    @Test
    fun anEmptyFolderThatTheSystemDoesNotKnowIsNoApp() {
        val meta = "/system_data/priv/appmeta"
        val console = FakeConsole().folder("/user/app/LAPY00000").folder("$meta/LAPY00001")
        fun row() = storeRows(emptyList(), listOf(pkg("LAPY00000")), readInstalled(console, isPs5 = false, offered = setOf("LAPY00000"))!!, isPs5 = false).single()
        assertNull(row().doubt)
        assertEquals(1, row().ready(true).size)

        // What was not read does not say so.
        for (refused in listOf("list /user/app/LAPY00000", "list $meta", "list $meta/external")) {
            console.refuses = { it == refused }
            assertEquals(refused, Doubt.NoVersion, row().doubt)
        }
        console.refuses = { false }
        console.folders -= "$meta/LAPY00001" // nothing at all there: a server that shows an empty folder for one it cannot open
        assertEquals(Doubt.NoVersion, row().doubt)
        console.folder("$meta/LAPY00001")
        for (known in listOf("$meta/LAPY00000", "$meta/external/LAPY00000", "/user/app/LAPY00000/part")) {
            console.folder(known)
            assertEquals(known, Doubt.NoVersion, row().doubt)
            console.folders -= known
        }
        assertNull(row().doubt)
    }

    @Test
    fun anAppOnTheExtendedStorageHasItsVersionThere() {
        val console = FakeConsole().folder("/user/app/LAPY00000").file("/system_data/priv/appmeta/external/LAPY00000/param.sfo", sfo("APP_VER" to "01.00"))
        assertEquals(mapOf("LAPY00000" to "01.00"), readInstalled(console, isPs5 = false, offered = setOf("LAPY00000"))!!.packages)
    }

    // ── installed on the console ────────────────────────────────────────────────

    @Test
    fun whatIsInstalledIsReadFromTheConsole() {
        val console = FakeConsole()
            .file("/data/homebrew/PPSA99999/sce_sys/param.json", """{"titleId":"PPSA99999","contentVersion":"01.000.003"}""")
            .folder("/data/homebrew/PPSA99998").folder("/data/homebrew/saves")
            .folder("/user/app/LAPY00000").folder("/user/app/LAPY00001")
            .file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "01.05", "TITLE" to "Jogo de Exemplo", "VERSION" to "01.00"))
        val ps5 = readInstalled(console, isPs5 = true, offered = setOf("LAPY00000"))!!
        assertEquals(mapOf("PPSA99999" to "01.000.003", "PPSA99998" to ""), ps5.folders)
        assertEquals(mapOf("LAPY00000" to "01.05", "LAPY00001" to ""), ps5.packages)
        assertEquals(emptyMap<String, String>(), readInstalled(console, isPs5 = false, offered = emptySet())!!.folders)

        assertEquals("01.10", sfoVersion(sfo("APP_VER" to "01.05", "VERSION" to "01.10")))
        assertEquals("", sfoVersion(byteArrayOf(1, 2, 3)))

        // Nested without end: a version not known.
        console.file("/data/homebrew/PPSA99999/sce_sys/param.json", "{\"a\":" + "[".repeat(500_000))
        assertEquals("", readInstalled(console, isPs5 = true, offered = emptySet())!!.folders["PPSA99999"])

        // Every console has /user/app: one that does not open it said nothing of what it has. An app folder's may not be there yet.
        for (refused in listOf("/user/app", "/data/homebrew")) {
            console.refuses = { it == "list $refused" }
            assertNull(refused, readInstalled(console, isPs5 = true, offered = emptySet()))
        }
        console.refuses = { false }
        console.folders -= "/user/app"
        assertNull(readInstalled(console, isPs5 = true, offered = emptySet()))
        assertEquals(Installed(), readInstalled(FakeConsole(), isPs5 = true, offered = emptySet()))

        console.gone = true
        assertEquals(StoreFailure.ConsoleLost, failureOf { readInstalled(console, isPs5 = true, offered = emptySet()) })
    }

    // ── whether it shows, and what it says of the installer ─────────────────────

    // Several enablers' folders, or an installer that does not answer, never hide it.
    @Test
    fun theStoreShowsOnEveryUnlockedConsoleThatIsAwake() {
        val ps4 = Ps4.copy(state = ConsoleState.Ready)
        assertTrue(storeOffered(Ps5, Unlock.Hen("etaHEN", null, port = 1337)))
        assertTrue(storeOffered(Ps5, Unlock.Hen("HEN", null)))
        assertTrue(storeOffered(ps4, Unlock.Hen("GoldHEN", "2.4b18")))
        val both = listOf("GoldHEN", "nexHEN").map { FtpEntry(it, "/data/$it", isDirectory = true) }
        for (installer in listOf(PackageInstaller.NexhenPs4, PackageInstaller.Rpi, null)) {
            assertTrue("$installer", storeOffered(ps4, UnlockDetect.detect("220 ftp", both, installer = installer)))
        }
        assertFalse(storeOffered(Ps5, Unlock.RemotePlayOnly))
        assertFalse(storeOffered(Ps5, null)) // not probed, or lost
        assertFalse(storeOffered(Ps5.copy(state = ConsoleState.Standby), Unlock.Hen("etaHEN", null, port = 1337)))
    }

    @Test
    fun aSilentInstallerIsNamedByTheEnablerElseEachOnesWayIsTold() {
        for (each in PackageInstaller.entries) assertNull(silentInstaller(if (each == PackageInstaller.Rpi) Ps4 else Ps5, Unlock.Hen("HEN", null, installer = each)))
        assertEquals(StoreFailure.RpiClosed, silentInstaller(Ps4, Unlock.Hen("GoldHEN", "2.4b18")))
        assertEquals(StoreFailure.NexhenSilent, silentInstaller(Ps4, Unlock.Hen("nexHEN", null, folderOnly = true)))
        assertEquals(StoreFailure.NoInstallerPs4, silentInstaller(Ps4, Unlock.Hen("HEN", null)))
        assertEquals(StoreFailure.DpiOff, silentInstaller(Ps5, Unlock.Hen("etaHEN", null, port = 1337)))
        assertEquals(StoreFailure.NoInstallerPs5, silentInstaller(Ps5, Unlock.Hen("etaHEN", null, port = 1337, maybeOnionhen = true)))
        assertEquals(StoreFailure.NexhenSilent, silentInstaller(Ps5, Unlock.Hen("nexHEN", null)))
        assertEquals(StoreFailure.OnionhenSilent, silentInstaller(Ps5, Unlock.Hen("OnionHEN", null, port = 1337, folderOnly = true)))
        assertEquals(StoreFailure.NoInstallerPs5, silentInstaller(Ps5, Unlock.Hen("HEN", null)))
        assertEquals(9090, PackageInstaller.NexhenPs5.port)
    }

    // Its page on 12800 answered: the package goes there, from a browser.
    @Test
    fun onionhensPageIsNamedWhenItIsWhatAnswers() {
        val silent = silentInstaller(Ps5, Unlock.Hen("OnionHEN", null, port = 1337))!!
        assertTrue("$silent", ":12800" in RuntimeEnvironment.getApplication().getString(silent.message))
    }

    // etaHEN 3.0 has no DPI_v2 in its config.ini, and its toolbox has the switch in every version.
    private fun ways() {
        fun said(id: Int) = RuntimeEnvironment.getApplication().getString(id)
        for (id in listOf(R.string.hbstore_error_dpi_off, R.string.hbstore_error_no_installer_ps5)) assertTrue(said(id), "config.ini" !in said(id) && "Services" in said(id) && "toolbox" in said(id))
        for (id in listOf(R.string.hbstore_error_ftp_silent, R.string.payloads_error, R.string.nova_setup_jailbreak_inactive)) assertTrue(said(id), "FTPS00001.elf" in said(id) && "Services" in said(id))
    }

    @Test fun eachJailbreaksWayToTurnItOnIsItsOwn() = ways()
    @Test @Config(qualifiers = "pt-rPT") fun eachJailbreaksWayToTurnItOnIsItsOwnPt() = ways()
}
