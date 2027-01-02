// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The cases OrbisLink on the PC runs too: jailbreak_cases.tsv is the same file, byte for byte. Its head says what each column is. */
@RunWith(RobolectricTestRunner::class) // org.json
class JailbreakCasesTest {
    private val installers = mapOf(
        "nexhen" to setOf(PackageInstaller.NexhenPs4, PackageInstaller.NexhenPs5), "etahen" to setOf(PackageInstaller.EtahenDpi2),
        "rpi" to setOf(PackageInstaller.Rpi), "silent" to setOf(null),
    )
    private val folders = mapOf("etahen" to "/data/etaHEN/payloads", "autoloader" to "/data/ps5_autoloader", "ask" to null)

    @Test
    fun everyCaseEndsAsTheTableSays() {
        val lines = javaClass.getResource("/jailbreak_cases.tsv")!!.readText().lines().filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.split('\t') }
        val names = lines.first()
        for (line in lines.drop(1)) {
            assertEquals(line[0], names.size, line.size)
            check(names.zip(line).toMap())
        }
        assertEquals(42, lines.size)
    }

    private fun check(case: Map<String, String>) {
        val at = case.getValue("case")
        val console = Console("A1B2C3D4E5F6", "PS4 Sala", "127.0.0.1", ConsoleState.Ready, isPs5 = case["kind"] == "ps5", systemVersion = "09000000")
        val calls = mapOf(
            "GET /state" to (case["state"] to """{"deleteAfter":false,"items":[]}"""),
            "GET /" to (case["dpi"] to "<html><head><title>etaHEN DPIv2</title></head></html>"),
            "POST /api/is_exists" to (case["rpi"] to """{ "status": "success", "exists": "false" }"""),
        )
        FakeInstallerPort { call, _ ->
            when (calls[call]?.first) {
                "yes" -> 200 to calls.getValue(call).second
                "onion" -> 200 to "<html><head><title>OnionHEN Package Installer</title></head></html>"
                "bad" -> 200 to "<html>${calls.getValue(call).second.replace("DPIv2", "")}"
                else -> 404 to "not found"
            }
        }.use { installer ->
            val greeted = case.getValue("greeting")
            val data = case.getValue("folders").split(',').filter { it != "none" }.map { FtpEntry(it, "/data/$it", isDirectory = true) }.takeIf { case["folders"] != "unread" }
            val found = UnlockProbe({ it, mayBeNexhen -> answeringInstaller(it, mayBeNexhen) { ConsoleHttp("127.0.0.1", installer.port) } }) { _, port ->
                if (port == case.getValue("ftp").toInt()) (if (greeted == "ftpsrv") "220-ftpsrv.elf" else "220 $greeted v2.4b18") to data else null
            }.probe(console) as Unlock.Hen

            assertEquals(at, case["name"], found.name)
            assertEquals(at, "2.4b18".takeIf { greeted == found.name }, found.version)
            val by = when {
                found.name == "HEN" -> "unknown"
                found.folderOnly -> if (found.installer == null) "folder" else "rpi+folder"
                found.installer != null && found.installer != PackageInstaller.Rpi || found.name == "OnionHEN" -> "api" // only its page names OnionHEN
                else -> if (greeted == found.name) "greeting" else "port"
            }
            assertEquals(at, case["by"], by)
            assertTrue("$at: ${found.installer}", found.installer in installers.getValue(case.getValue("installer")))
            assertTrue(at, storeOffered(console, found))
            assertEquals(at, case["installer"] == "silent", silentInstaller(console, found) != null)
            if (console.isPs5) assertEquals(at, folders.getValue(case.getValue("tools")), OfficialTools.folder(found))
            for ((call, reply) in calls) if (reply.first == "-") assertTrue("$at: $call", installer.asked.none { it.first == call })
        }
    }
}
