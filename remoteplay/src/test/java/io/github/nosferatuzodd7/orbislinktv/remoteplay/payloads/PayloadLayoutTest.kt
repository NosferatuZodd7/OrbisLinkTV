// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Activator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The payload rules, ported one-for-one from OrbisLink's `test_payload.cpp`, so the TV behaves like the PC. */
class PayloadLayoutTest {
    @Test
    fun knowsWhereEachConsoleKeepsItsPayloads() {
        val ps4 = PayloadLayout.folders(Kind.PS4)
        assertEquals(4, ps4.size)
        assertEquals("/data/nexHEN/payloads", ps4[0].path)
        assertEquals("goldhen.bin", ps4[1].criticalFile)
        assertEquals(AutoStart.INI, ps4[3].autoStart)
        val ps5 = PayloadLayout.folders(Kind.PS5)
        assertEquals("/data/nexHEN/payloads", ps5[0].path)
        assertEquals(AutoStart.NONE, ps5[0].autoStart) // nexHEN's own payloads.ini is never edited
        assertEquals(PayloadLayout.Folder("nexhen-plugins", "/data/nexHEN/plugins", listOf(".prx", ".sprx", ".elf", ".self")), ps5[1])
        assertEquals("/data/etaHEN/payloads", ps5[2].path)
        assertEquals(AutoStart.MARKER, ps5[2].autoStart)
        assertEquals(listOf("/data/OnionHEN/payloads", "/data/OnionHEN/plugins"), ps5.subList(4, 6).map { it.path })
        for (onion in ps5.subList(4, 6)) assertEquals(listOf(".elf") to AutoStart.MARKER, onion.extensions to onion.autoStart)
        assertEquals("/data/ps5_autoloader/autoload.txt", ps5[6].configPath)
        assertEquals(8, ps5.size)
        assertTrue(ps5[7].nested)
        assertEquals("/data/pldmgr/autoload.txt", ps5[7].configPath)

        val eta = Activator.ETAHEN
        assertEquals(9090, PayloadLayout.loaderPort(Kind.PS4, Activator.GOLDHEN, "goldhen.bin"))
        assertEquals(9021, PayloadLayout.loaderPort(Kind.PS5, eta, "kstuff.ELF"))
        assertEquals(9020, PayloadLayout.loaderPort(Kind.PS5, eta, "etaHEN.bin"))
        assertEquals(9026, PayloadLayout.loaderPort(Kind.PS5, eta, "loader.lua"))
        assertEquals(9025, PayloadLayout.loaderPort(Kind.PS5, eta, "app.jar"))
        assertEquals(50000, PayloadLayout.loaderPort(Kind.PS5, eta, "app.js"))
        assertNull(PayloadLayout.loaderPort(Kind.PS4, Activator.GOLDHEN, "game_patch.prx"))
        assertNull(PayloadLayout.loaderPort(Kind.PS5, eta, "config.ini"))
    }

    // nexHEN (README, docs/configuration.md): ELF loader 9021 on both consoles, .self too on a PS5; BIN loader 9090 on the PS4 only, and on
    // a PS5 9090 is its package server. An ELF must never go to 9090 there.
    @Test
    fun nexhenSendsElfToItsElfLoaderAndBinOnlyToThePs4BinLoader() {
        val nex = Activator.NEXHEN
        assertEquals(9021, PayloadLayout.loaderPort(Kind.PS4, nex, "kstuff.elf"))
        assertEquals(9021, PayloadLayout.loaderPort(Kind.PS5, nex, "ftpsrv.ELF"))
        assertEquals(9090, PayloadLayout.loaderPort(Kind.PS4, nex, "ps4debug.bin"))
        assertNull(PayloadLayout.loaderPort(Kind.PS5, nex, "payload.bin"))
        assertEquals(9021, PayloadLayout.loaderPort(Kind.PS5, nex, "ftpsrv.self"))
        assertNull(PayloadLayout.loaderPort(Kind.PS4, nex, "ftpsrv.self")) // its guide: ELF and BIN there
        assertEquals(listOf(".elf", ".self"), PayloadLayout.folders(Kind.PS5)[0].extensions)
        assertEquals(listOf(".elf", ".bin"), PayloadLayout.folders(Kind.PS4)[0].extensions)
        for (kind in Kind.entries) {
            for (file in listOf("a.elf", "b.bin", "c.self", "d.lua", "e.jar", "f.js", "g.prx")) {
                val port = PayloadLayout.loaderPort(kind, nex, file)
                assertFalse("$kind $file", PayloadLayout.lowerExtension(file) == ".elf" && port == 9090)
                if (kind == Kind.PS5) assertNotEquals("$file must not reach the PS5 package server", 9090, port)
            }
        }
        assertNull(PayloadLayout.loaderPort(Kind.PS5, nex, "loader.lua")) // nexHEN has no Lua/JAR/JS loader
    }

    // A .bin goes to 9090 only for an activator known to take it there; a PS4 with no known activator sends only ELF.
    @Test
    fun binTo9090OnlyWhenTheDetectedActivatorTakesIt() {
        assertEquals(9090, PayloadLayout.loaderPort(Kind.PS4, Activator.GOLDHEN, "x.bin"))
        assertEquals(9090, PayloadLayout.loaderPort(Kind.PS4, Activator.GOLDHEN, "x.elf")) // GoldHEN's BinLoader takes ELF
        assertNull(PayloadLayout.loaderPort(Kind.PS4, Activator.UNKNOWN, "x.bin"))
        assertEquals(9021, PayloadLayout.loaderPort(Kind.PS4, Activator.UNKNOWN, "x.elf"))
        for (a in Activator.entries) assertNotEquals(9090, PayloadLayout.loaderPort(Kind.PS5, a, "x.bin"))
    }

    @Test
    fun onionhenTakesElfAndNoBinFromTheNetwork() {
        val onion = Activator.ONIONHEN
        assertEquals(9021, PayloadLayout.loaderPort(Kind.PS5, onion, "FTPS00001.elf"))
        assertNull(PayloadLayout.loaderPort(Kind.PS5, onion, "payload.bin")) // its 9020 answers only the console itself
        assertEquals(9026, PayloadLayout.loaderPort(Kind.PS5, onion, "loader.lua")) // not the enabler's loader
    }

    @Test
    fun theActivatorIsReadOffTheFoldersThatExist() {
        assertEquals(Activator.NEXHEN, PayloadLayout.activator(Kind.PS4, setOf("nexhen-payloads", "goldhen-payloads")))
        assertEquals(Activator.NEXHEN, PayloadLayout.activator(Kind.PS5, setOf("etahen-payloads", "nexhen-payloads")))
        assertEquals(Activator.GOLDHEN, PayloadLayout.activator(Kind.PS4, setOf("goldhen-plugins")))
        assertEquals(Activator.ETAHEN, PayloadLayout.activator(Kind.PS5, setOf("etahen-plugins", "autoloader")))
        // OnionHEN's last: a folder it left changes nothing for the others.
        assertEquals(Activator.ONIONHEN, PayloadLayout.activator(Kind.PS5, setOf("onionhen-plugins", "autoloader")))
        assertEquals(Activator.ETAHEN, PayloadLayout.activator(Kind.PS5, setOf("onionhen-payloads", "etahen-payloads"), "HEN"))
        assertEquals(Activator.NEXHEN, PayloadLayout.activator(Kind.PS5, setOf("onionhen-payloads", "nexhen-payloads")))
        assertEquals(Activator.UNKNOWN, PayloadLayout.activator(Kind.PS4, setOf("payload-library")))
        assertEquals(Activator.UNKNOWN, PayloadLayout.activator(Kind.PS5, emptySet()))
    }

    @Test
    fun keepsTheAutoloaderListInOrder() {
        val text = "!5000\nkstuff.elf\n!1000\nftpsrv.elf\nwebsrv.elf\n"
        assertTrue(PayloadLayout.autoloadListed(text, "ftpsrv.elf"))
        assertFalse(PayloadLayout.autoloadListed(text, "FTPSRV.elf")) // names are case-sensitive
        assertEquals(3, PayloadLayout.autoloadEntries(text).size)

        assertEquals("!5000\nkstuff.elf\nwebsrv.elf\n", PayloadLayout.autoloadSet(text, "ftpsrv.elf", false))
        assertEquals("!1000\nftpsrv.elf\nwebsrv.elf\n", PayloadLayout.autoloadSet(text, "kstuff.elf", false))
        assertEquals("kstuff.elf\nshsrv.elf\n", PayloadLayout.autoloadSet("kstuff.elf\n\n", "shsrv.elf", true))
        assertEquals(text, PayloadLayout.autoloadSet(text, "kstuff.elf", true))
        assertEquals("a.elf\n", PayloadLayout.autoloadSet("", "a.elf", true))
        assertEquals("a.elf\r\nb.elf\r\n", PayloadLayout.autoloadSet("a.elf\r\n", "b.elf", true))
    }

    @Test
    fun turnsGoldhenPluginsOnAndOff() {
        val ini = "; plugins\n" +
            "[default]\n" +
            "/data/GoldHEN/plugins/game_patch.prx=true\n" +
            "/data/GoldHEN/plugins/afr.prx=false\n" +
            "/data/GoldHEN/plugins/old.prx\n" +
            "\n" +
            "[CUSA00001]\n" +
            "/data/GoldHEN/plugins/afr.prx=true\n"
        assertTrue(PayloadLayout.pluginEnabled(ini, "/data/GoldHEN/plugins/game_patch.prx"))
        assertFalse(PayloadLayout.pluginEnabled(ini, "/data/GoldHEN/plugins/afr.prx")) // on for one game only
        assertTrue(PayloadLayout.pluginEnabled(ini, "/data/GoldHEN/plugins/old.prx")) // no value: on
        assertFalse(PayloadLayout.pluginEnabled(ini, "/data/GoldHEN/plugins/missing.prx"))

        val on = PayloadLayout.pluginSet(ini, "/data/GoldHEN/plugins/afr.prx", true)
        assertTrue(PayloadLayout.pluginEnabled(on, "/data/GoldHEN/plugins/afr.prx"))
        assertTrue(on.contains("[CUSA00001]\n/data/GoldHEN/plugins/afr.prx=true"))

        val added = PayloadLayout.pluginSet(ini, "/data/GoldHEN/plugins/fps.prx", true)
        assertTrue(added.contains("old.prx\n/data/GoldHEN/plugins/fps.prx=true\n\n[CUSA00001]"))
        assertEquals(ini, PayloadLayout.pluginSet(ini, "/data/GoldHEN/plugins/fps.prx", false))

        assertEquals(
            "[default]\n/y.prx=true\n\n[CUSA1]\n/x.prx=true\n",
            PayloadLayout.pluginSet("[CUSA1]\n/x.prx=true\n", "/y.prx", true),
        )
    }

    @Test
    fun namesAPayloadWhateverItsVersionAndType() {
        assertEquals("kstuff-lite", PayloadLayout.payloadKey("kstuff-lite_v1.10.elf"))
        assertEquals("goldhen", PayloadLayout.payloadKey("GoldHEN_v2.4b18.3.bin"))
        assertEquals("etahen", PayloadLayout.payloadKey("etaHEN-2.5B.bin"))
        assertEquals("afr", PayloadLayout.payloadKey("afr.prx"))
        assertEquals("ps4debug", PayloadLayout.payloadKey("ps4debug.bin"))
        assertEquals("ps5-app-dumper", PayloadLayout.payloadKey("ps5-app-dumper.elf"))
        assertEquals("ftpsrv", PayloadLayout.payloadKey("ftpsrv.self"))
        assertEquals("fan threshold", PayloadLayout.payloadKey("Fan Threshold 1.0.bin"))
        assertEquals("force_30_fps", PayloadLayout.payloadKey("force_30_fps.prx"))
        // The number a second copy gets.
        assertEquals("kstuff-lite", PayloadLayout.payloadKey("kstuff-lite_v1.10 (2).elf"))
        assertEquals("np-fake-signin", PayloadLayout.payloadKey("np-fake-signin(1) (2).elf"))
        assertEquals("(1)", PayloadLayout.payloadKey("(1).elf"))

        assertEquals("v2.4b18.3", PayloadLayout.payloadVersion("GoldHEN_v2.4b18.3.bin"))
        assertEquals("v1.10", PayloadLayout.payloadVersion("kstuff-lite_v1.10.elf"))
        assertEquals("", PayloadLayout.payloadVersion("ps4debug.bin"))
    }

    // What their authors' pages said in December 2026.
    @Test
    fun saysWhichFirmwareAPs5PayloadIsFor() {
        fun says(file: String, words: String) = assertTrue(file, words in PayloadLayout.knownPayload(file)?.text.orEmpty())
        says("etaHEN-2.5B.bin", "stay on 2.5B")
        says("ps5debug-NG_v1.3.4.elf", "3.00 to 14.42")
        says("OnionHEN.elf", "4.03 to 14.42")
        assertFalse("9020" in PayloadLayout.knownPayload("OnionHEN.elf")!!.text) // it answers only the console itself
        // Whatever its author writes after the number.
        for (version in listOf("v1.06", "1.06", "v1.06-beta", "v1.06-rc1", "v1.06-p2k.5")) {
            says("kstuff-lite_$version.elf", "turn on the debug settings")
            says("kstuff-ng_$version.elf", "up to 13.60")
            says("kstuff-14xx_$version.elf", "only for firmware 14.00 to 14.42")
            says("kstuff-ng-p2k-$version.elf", "1.00 to 14.42")
            says("nexHEN_$version.elf", "from 2.00 on it has the one for that firmware")
        }
        for (other in listOf("kstuff-15xx.elf", "kstuff-other_v1.0.elf", "kstuff-ng2_v1.0.elf")) assertNull(other, PayloadLayout.knownPayload(other))
        says("nexHEN_v1.50.elf", "PS4 and PS5")
        says("pldmgr.elf", "Payload Manager")
        says("kraken-mount.elf", "Kraken Mount")
    }

    @Test
    fun knowsTheCommonPayloadsByTheirWholeName() {
        fun source(file: String) = PayloadLayout.knownPayload(file)?.source ?: "(unknown)"
        assertEquals("https://github.com/aydencharles/onionHEN", source("OnionHEN.elf"))
        assertEquals("https://github.com/Pharaoh2k/ps5debug-NG", source("ps5debug-NG.elf"))
        assertEquals("https://github.com/Pharaoh2k/ps5debug-NG", source("ps5debug-NG_v1.3.3.elf"))
        assertEquals("https://github.com/ps5-payload-dev/klogsrv", source("klogsrv.elf"))
        assertEquals("https://github.com/devchmod/TITAN-CORE", source("TITAN-CORE-v1.0.elf"))

        assertNotNull(PayloadLayout.knownPayload("ps5debug.elf"))
        assertNotEquals(PayloadLayout.knownPayload("ps5debug.elf"), PayloadLayout.knownPayload("ps5debug-NG.elf"))
        assertNotNull(PayloadLayout.knownPayload("kstuff-lite_v1.11.elf"))
        assertEquals(PayloadLayout.knownPayload("kstuff-lite_v1.11.elf"), PayloadLayout.knownPayload("kstuff.elf"))
        assertNull(PayloadLayout.knownPayload("kstuffx.elf"))
        assertNull(PayloadLayout.knownPayload("kstuff-lite-test.elf"))
        assertNotEquals(PayloadLayout.knownPayload("onionHEN.elf"), PayloadLayout.knownPayload("hen.bin"))
        assertNotEquals(PayloadLayout.knownPayload("hyperhen.elf"), PayloadLayout.knownPayload("hen.bin"))
        assertNull(PayloadLayout.knownPayload("onionHEN-ftpsrv-plugin.elf"))
        assertNull(PayloadLayout.knownPayload("hyperhen_elfldr.elf"))
        assertNull(PayloadLayout.knownPayload("onion_elfldr.elf"))
        assertNotNull(PayloadLayout.knownPayload("relapse.elf"))
        assertNull(PayloadLayout.knownPayload("relapsed.elf"))
        assertNull(PayloadLayout.knownPayload(""))
        assertNull(PayloadLayout.knownPayload(".elf"))

        // Jailbreaks, and HyperHEN (it carries one and fakelibs), are named only: no link.
        for (file in listOf("relapse.elf", "relapse-exploit.elf", "byepervisor.elf", "HyperHEN_v0.9.5.elf")) {
            assertEquals("", source(file))
        }

        for (file in listOf("OnionHEN.elf", "ps5debug-NG.elf", "klogsrv.elf", "etaHEN-2.5B.bin")) {
            val url = source(file)
            assertTrue(url.startsWith("https://github.com/"))
            assertFalse(url.contains("/download/"))
        }
    }

    // Named and described only: never a link to an author's page.
    @Test
    fun knowsTheAccountActivatorsByTheirWholeName() {
        fun text(file: String) = PayloadLayout.knownPayload(file)?.also { assertEquals(file, "", it.source) }?.text
        for (file in listOf("offact.elf", "OffAct_v0.3.elf", "offact_v0.1 (1).elf")) assertEquals(file, "Activates a PSN account on the console offline.", text(file))
        for (file in listOf("AIO-Activator.elf", "aio-activator_v1.2.elf", "AIO-Activator (1).elf", "ps5-account-activator.elf")) {
            assertTrue(file, text(file).orEmpty().startsWith("An account activator: writes an Account ID and a fake PSN sign-in"))
        }
        for (file in listOf("np-fake-signin.elf", "np-fake-signin(1) (2).elf")) assertTrue(file, text(file).orEmpty().startsWith("Writes a fake PSN sign-in"))
        for (file in listOf("my-activator.elf", "offact2.elf", "np-fake-signin-off.elf", "account-activator.elf")) assertNull(file, text(file))
    }
}
