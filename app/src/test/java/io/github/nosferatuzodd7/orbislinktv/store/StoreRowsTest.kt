package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockDetect
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps4
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.Ps5
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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

    // ── installed on the console ────────────────────────────────────────────────

    private fun sfo(vararg values: Pair<String, String>): ByteArray {
        val keys = values.joinToString("") { it.first + "\u0000" }.toByteArray()
        val keysAt = 0x14 + 16 * values.size
        val b = ByteBuffer.allocate(keysAt + keys.size + 16 * values.size).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0x46535000).putInt(0x101).putInt(keysAt).putInt(keysAt + keys.size).putInt(values.size)
        var key = 0
        values.forEachIndexed { i, (name, value) ->
            b.putShort(key.toShort()).putShort(0x0204).putInt(value.length + 1).putInt(16).putInt(16 * i)
            key += name.length + 1
        }
        b.put(keys)
        values.forEachIndexed { i, (_, value) -> b.position(keysAt + keys.size + 16 * i); b.put(value.toByteArray()) }
        return b.array()
    }

    @Test
    fun whatIsInstalledIsReadFromTheConsole() {
        val console = FakeConsole()
            .file("/data/homebrew/PPSA99999/sce_sys/param.json", """{"titleId":"PPSA99999","contentVersion":"01.000.003"}""")
            .folder("/data/homebrew/PPSA99998").folder("/data/homebrew/saves")
            .folder("/user/app/LAPY00000").folder("/user/app/LAPY00001")
            .file("/system_data/priv/appmeta/LAPY00000/param.sfo", sfo("APP_VER" to "01.05", "TITLE" to "Jogo de Exemplo", "VERSION" to "01.00"))
        val ps5 = readInstalled(console, isPs5 = true, offered = setOf("LAPY00000"))
        assertEquals(mapOf("PPSA99999" to "01.000.003", "PPSA99998" to ""), ps5.folders)
        assertEquals(mapOf("LAPY00000" to "01.05", "LAPY00001" to ""), ps5.packages)
        assertEquals(emptyMap<String, String>(), readInstalled(console, isPs5 = false, offered = emptySet()).folders)

        assertEquals("01.10", sfoVersion(sfo("APP_VER" to "01.05", "VERSION" to "01.10")))
        assertEquals("", sfoVersion(byteArrayOf(1, 2, 3)))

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
        assertEquals(StoreFailure.NexhenSilent, silentInstaller(Ps5, Unlock.Hen("nexHEN", null)))
        assertEquals(StoreFailure.NoInstallerPs5, silentInstaller(Ps5, Unlock.Hen("HEN", null)))
        assertEquals(9090, PackageInstaller.NexhenPs5.port)
    }
}
