// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.trophies

import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyFtp
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyRead
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyStep
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyUser
import io.github.nosferatuzodd7.orbislinktv.trophies.Unsupported
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import javax.imageio.ImageIO

/** The vault's view model over the real TrophyVault and TrophyImages and a made-up console. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TrophiesViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()
    private val io = StandardTestDispatcher(dispatcher.scheduler)

    private fun idle() = dispatcher.scheduler.advanceUntilIdle()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun png(width: Int, height: Int) =
        ByteArrayOutputStream().also { ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY), "png", it) }.toByteArray()

    private val png = png(240, 240)

    /** Files by path, their folders implied. [lost]: how many of the next requests go unanswered. */
    class FakeFtp(val files: Map<String, ByteArray>) : TrophyFtp {
        var lost = 0
        var onRequest: (String) -> Unit = {}
        val requests = mutableListOf<String>()

        private fun <T> answer(path: String, value: () -> T?): T {
            requests += path
            onRequest(path)
            if (lost > 0) { lost--; throw FtpException("the console closed the connection") }
            return value() ?: throw FtpException("no such file", final = true, missing = true)
        }

        override fun list(dir: String) = answer(dir) {
            files.keys.filter { it.startsWith("$dir/") }.map { it.removePrefix("$dir/") }.distinctBy { it.substringBefore('/') }
                .map { FtpEntry(it.substringBefore('/'), "$dir/${it.substringBefore('/')}", isDirectory = '/' in it) }.ifEmpty { null }
        }

        override fun size(path: String): Long? { requests += path; return files[path]?.size?.toLong() }
        override fun read(path: String, maxBytes: Int) = answer(path) { files[path] }
        override fun readRange(path: String, offset: Long, length: Int) = answer(path) { files[path]?.drop(offset.toInt())?.take(length)?.toByteArray() }
        override fun readToFile(path: String, target: File, maxBytes: Long) = answer(path) { files[path]?.let(target::writeBytes) }
    }

    private val ps4 = FakeFtp(
        mapOf(
            "/user/home/10000001/username.dat" to "PlayerOne".toByteArray(),
            // Not a list of trophies: there, but it does not read.
            "/user/home/10000001/trophy/db/trophy_local.db" to ByteArray(64),
            "/user/home/10000002/username.dat" to "PlayerTwo".toByteArray(),
            "/user/trophy/conf/NPWR00000_00/ICON0.PNG" to png,
            "/user/trophy/conf/NPWR00000_00/TROP001.PNG" to png,
            "/user/trophy/conf/NPWR00000_00/TROP003.PNG" to png(5000, 2), // not one to decode
        ),
    )

    private fun viewModel(ftp: TrophyFtp, isPs5: Boolean = false, ps5Enabled: Boolean = false, io: CoroutineDispatcher = this.io, stillUnlocked: suspend () -> Boolean = { true }) =
        TrophiesViewModel(
            Console("A1B2C3D4E5F6", "Sala PS4", "192.0.2.10", ConsoleState.Ready, isPs5 = isPs5, systemVersion = ""),
            tmp.root, ftp, ps5Enabled = ps5Enabled, language = "en-US", io = io, stillUnlocked = stillUnlocked,
        )

    /** What the read under way comes to. */
    private fun read(viewModel: TrophiesViewModel): TrophyRead {
        idle()
        return (viewModel.state.value as TrophiesState.Done).read
    }

    @Test
    fun aConsoleThatIsLostIsSaidAndTryAgainReadsIt() {
        ps4.lost = 1
        val viewModel = viewModel(ps4)
        assertEquals(TrophyRead.ConsoleLost, read(viewModel))
        viewModel.refresh()
        assertTrue(read(viewModel) is TrophyRead.Users)
    }

    /** A PS5 with PlayerOne's two games, one of them damaged: no trophies in either, as made up as the rest. */
    private fun ps5(): FakeFtp {
        val conf = """{"trophies":[]}""".toByteArray()
        val ucp = ByteBuffer.allocate(0xA0 + conf.size).putInt(0, 0xB228C60A.toInt()).putInt(0x10, 1).putInt(0x14, 0x40)
            .putLong(0x80, 0xA0).putLong(0x88, conf.size.toLong()).put(0x60, "tropconf.json".toByteArray()).put(0xA0, conf).array()
        val block = ByteBuffer.allocate(0x400).put(0, "T2TD".toByteArray()).putInt(4, 0x10000).putInt(8, 1)
            .putInt(0x30, 0x800).putInt(0x34, 0x30).putLong(0x40, 0x100).array()
        title = ByteBuffer.allocate(0x40).put(0, "T2PD".toByteArray()).putInt(4, 0x10000).putLong(8, 0x420).putLong(0x20, 1).array() +
            block + MessageDigest.getInstance("SHA-256").digest(block)
        val data = "/user/home/10000001/trophy2/nobackup/data"
        return FakeFtp(
            mutableMapOf(
                "/user/home/10000001/username.dat" to "PlayerOne".toByteArray(),
                "$data/NPWR00000_00/TRPTITLE.DAT" to title,
                unread to ByteArray(64),
                "/user/trophy2/nobackup/conf/NPWR00000_00/TROPHY.UCP" to ucp,
                "/user/trophy2/nobackup/conf/NPWR00001_00/TROPHY.UCP" to ucp,
            ),
        )
    }

    private var title = ByteArray(0)
    private val unread = "/user/home/10000001/trophy2/nobackup/data/NPWR00001_00/TRPTITLE.DAT"

    private fun TrophiesViewModel.games() = ((state.value as TrophiesState.Done).read as TrophyRead.Users).users.single().let { user -> user.games.map { it.npCommId } to user.skipped }

    // What was read stays on screen while the rest is read, and the lists are still the first read's.
    @Test
    fun tryAgainKeepsWhatWasReadAndAsksOnlyForTheRest() {
        val ftp = ps5()
        val viewModel = viewModel(ftp, isPs5 = true, ps5Enabled = true)
        val first = read(viewModel)
        val kept = viewModel.state.value as TrophiesState.Done
        assertEquals(listOf("NPWR00000_00") to 1, viewModel.games())
        ftp.requests.clear()
        val seen = mutableListOf<TrophiesState>()
        ftp.onRequest = { seen += viewModel.state.value }
        viewModel.refresh()
        assertEquals(TrophiesState.Reading(kept = kept), viewModel.state.value)
        viewModel.refresh() // pressed twice: one read
        idle()
        assertTrue(seen.isNotEmpty() && seen.all { (it as TrophiesState.Reading).kept == kept })
        assertEquals("damaged still: as before", kept, viewModel.state.value)
        assertEquals("asked once, and never by itself", 1, ftp.requests.count { it == unread })
        assertFalse(ftp.requests.toString(), ftp.requests.any { it == "/user/home" || "NPWR00000_00" in it })

        (ftp.files as MutableMap)[unread] = title
        viewModel.refresh()
        idle()
        assertEquals(listOf("NPWR00000_00", "NPWR00001_00") to 0, viewModel.games())
        assertEquals(first, (viewModel.state.value as TrophiesState.Done).first)
    }

    @Test
    fun aConsoleLostDuringTryAgainKeepsWhatWasReadWhileItIsUnlocked() {
        var unlocked = true
        val ftp = ps5()
        val viewModel = viewModel(ftp, isPs5 = true, ps5Enabled = true) { unlocked }
        read(viewModel)
        val kept = viewModel.state.value
        ftp.lost = 1
        viewModel.refresh()
        idle()
        assertEquals(kept, viewModel.state.value)
        unlocked = false
        ftp.lost = 1
        viewModel.refresh()
        idle()
        assertEquals(TrophiesState.Closed, viewModel.state.value)
    }

    /** A card on screen asks for its picture, and the console does not answer. */
    private fun lose(viewModel: TrophiesViewModel) {
        val art = TrophyArt("NPWR00000_00")
        viewModel.viewModelScope.launch { viewModel.load(art) }
        idle()
        assertNull(viewModel.cached(art))
    }

    // A card's picture waits behind the read: whether it is lost before or after the read's own outcome, the list stays.
    @Test
    fun aPictureLostWithOrAfterTryAgainKeepsTheList() {
        for (slow in listOf(0L, 1_000L)) {
            var unlocked = true
            val ftp = ps5()
            val viewModel = viewModel(ftp, isPs5 = true, ps5Enabled = true) { delay(slow); unlocked }
            read(viewModel)
            val kept = viewModel.state.value
            val seen = mutableListOf<TrophiesState>()
            viewModel.viewModelScope.launch { viewModel.state.collect { seen += it } }
            ftp.lost = 3 // the read, then the picture, asked twice
            viewModel.refresh()
            lose(viewModel)
            assertEquals(0, ftp.lost)
            assertEquals(kept, viewModel.state.value)

            ftp.lost = 2 // the next card's, once the list is back
            lose(viewModel)
            assertEquals(kept, viewModel.state.value)

            (ftp.files as MutableMap)[unread] = title
            viewModel.refresh()
            idle()
            ftp.lost = 2 // and once everything was read
            lose(viewModel)
            assertEquals(2 to 0, viewModel.games().let { (games, skipped) -> games.size to skipped })
            assertFalse(seen.toString(), TrophiesState.Done(TrophyRead.ConsoleLost) in seen)

            unlocked = false
            ftp.lost = 2
            lose(viewModel)
            assertEquals(TrophiesState.Closed, viewModel.state.value)
        }
    }

    // The console is still being asked about a lost picture when Try again is pressed: what is shown is the read's to say.
    @Test
    fun aPictureLostBeforeTryAgainDoesNotInterruptIt() {
        for (answered in listOf(true, false)) {
            val answer = CompletableDeferred<Boolean>()
            val ftp = ps5()
            val viewModel = viewModel(ftp, isPs5 = true, ps5Enabled = true) { answer.await() }
            read(viewModel)
            val kept = viewModel.state.value
            val seen = mutableListOf<TrophiesState>()
            viewModel.viewModelScope.launch { viewModel.state.collect { seen += it } }
            ftp.lost = 2
            lose(viewModel)
            assertEquals(0, ftp.lost)
            if (!answered) ftp.lost = 1 // the read is lost too, and shares the answer
            viewModel.refresh()
            if (answered) answer.complete(true) // while it reads
            idle()
            answer.complete(true)
            idle()
            assertEquals(kept, viewModel.state.value)
            assertFalse(seen.toString(), TrophiesState.Done(TrophyRead.ConsoleLost) in seen)
        }
    }

    @Test
    fun leavingDuringTryAgainStopsIt() {
        val ftp = ps5()
        val viewModel = viewModel(ftp, isPs5 = true, ps5Enabled = true)
        read(viewModel)
        ftp.requests.clear()
        ftp.onRequest = { viewModel.viewModelScope.cancel() } // the list of sets
        viewModel.refresh()
        idle()
        assertEquals(listOf("/user/home/10000001/trophy2/nobackup/data"), ftp.requests)
    }

    // Asked only when the console stops answering; no longer unlocked, the vault closes without saying anything itself.
    @Test
    fun aConsoleNoLongerUnlockedClosesTheVault() {
        var unlocked = true
        var asked = 0
        val viewModel = viewModel(ps4) { asked++; unlocked }
        read(viewModel)
        assertEquals(0, asked)
        unlocked = false
        ps4.lost = 1
        viewModel.refresh()
        idle()
        assertEquals(TrophiesState.Closed, viewModel.state.value)

        val another = viewModel(ps4) { asked++; unlocked }
        read(another)
        ps4.lost = 2 // a picture, asked twice
        runTest(dispatcher) { assertNull(another.load(TrophyArt("NPWR00000_00"))) }
        assertEquals(TrophiesState.Closed, another.state.value)
        assertEquals(2, asked)
    }

    @Test
    fun itSaysWhichUserIsBeingReadWithoutNamingThem() {
        val seen = mutableListOf<TrophiesState>()
        val viewModel = viewModel(ps4)
        assertEquals(TrophiesState.Reading(), viewModel.state.value)
        ps4.onRequest = { if ("trophy_local.db" in it) seen += viewModel.state.value }
        idle()
        assertEquals(listOf(TrophiesState.Reading(TrophyStep(1, 2)), TrophiesState.Reading(TrophyStep(2, 2))), seen)
    }

    @Test
    fun leavingStopsTheReadAtItsNextStep() {
        val viewModel = viewModel(ps4)
        ps4.onRequest = { if ("10000001/trophy" in it) viewModel.viewModelScope.cancel() }
        idle()
        assertTrue(ps4.requests.any { "10000001/trophy" in it })
        assertFalse(ps4.requests.toString(), ps4.requests.any { "10000002/trophy" in it })
        assertEquals("the list's copy is gone", emptyList<String>(), tmp.root.list()!!.toList())
    }

    @Test
    fun aPs5WithoutTheTestBuildsSwitchIsAskedNothing() {
        val viewModel = viewModel(ps4, isPs5 = true)
        assertEquals(TrophyRead.NotSupported(Unsupported.PS5_NOT_IN_THIS_BUILD), read(viewModel))
        assertEquals(emptyList<String>(), ps4.requests)
    }

    @Test
    fun aPictureIsReadOnceAndSoIsItsAbsence() = runTest(dispatcher) {
        val viewModel = viewModel(ps4)
        read(viewModel)
        val icon = TrophyArt("NPWR00000_00")
        assertNull(viewModel.cached(icon))
        assertNotNull(viewModel.load(icon))
        assertNotNull(viewModel.cached(icon))
        assertNotNull(viewModel.load(TrophyArt("NPWR00000_00", 1)))
        assertNull(viewModel.load(TrophyArt("NPWR00000_00", 2)))
        assertNull(viewModel.load(TrophyArt("NPWR00000_00", 3)))
        ps4.requests.clear()
        assertNotNull(viewModel.load(icon))
        assertNull(viewModel.load(TrophyArt("NPWR00000_00", 2)))
        assertNull(viewModel.load(TrophyArt("NPWR00000_00", 3)))
        assertEquals(emptyList<String>(), ps4.requests)
    }

    @Test
    fun oneLostPictureIsAskedAgainAndTwoAreALostConsole() = runTest(dispatcher) {
        val viewModel = viewModel(ps4)
        read(viewModel)
        ps4.lost = 1
        assertNotNull(viewModel.load(TrophyArt("NPWR00000_00")))
        assertTrue(read(viewModel) is TrophyRead.Users)
        ps4.lost = 2
        assertNull(viewModel.load(TrophyArt("NPWR00000_00", 1)))
        assertEquals(TrophyRead.ConsoleLost, read(viewModel))
        // Not remembered as a picture there is none of.
        assertNotNull(viewModel.load(TrophyArt("NPWR00000_00", 1)))
    }

    // A fast scroll, on real threads: a card that left while another's picture was being read is never asked for.
    @Test
    fun aPictureNoLongerShownIsNotAskedFor() = runBlocking {
        val viewModel = viewModel(ps4, io = Dispatchers.IO)
        viewModel.state.first { it is TrophiesState.Done }
        ps4.requests.clear()
        val answer = CountDownLatch(1)
        ps4.onRequest = { answer.await() }
        val stays = async { viewModel.load(TrophyArt("NPWR00000_00", 1)) }
        val gone = async { viewModel.load(TrophyArt("NPWR00000_00")) }
        delay(200) // both have asked; the console has not answered yet
        gone.cancel()
        answer.countDown()
        assertNotNull(stays.await())
        delay(200)
        assertEquals(listOf("/user/trophy/conf/NPWR00000_00/TROP001.PNG"), ps4.requests)
    }

    @Test
    fun anAbsurdPictureIsNotDecoded() {
        assertNotNull(decodePicture(png))
        assertNull(decodePicture(png(5000, 2)))
        assertTrue(decodePicture(png(1000, 600))!!.width <= 320)
    }

    @Test
    fun noNameOrIdIsLoggedOrPrinted() {
        ShadowLog.clear()
        val viewModel = viewModel(ps4)
        val read = read(viewModel) as TrophyRead.Users
        assertEquals(TrophyUser("10000001", "PlayerOne") to 1, read.users.single().let { it.user to it.skipped }) // named, not dropped
        val state = viewModel.state.value
        val said = ShadowLog.getLogs().map { "${it.tag} ${it.msg} ${it.throwable}" } + state.toString()
        for (secret in listOf("PlayerOne", "PlayerTwo", "10000001", "10000002")) assertFalse(said.toString(), said.any { secret in it })
        val logging = Regex("""android\.util\.Log\b|\bLog\.[a-z]+\(|\bprintln\(|\bprint\(|printStackTrace|System\.(out|err)|rememberSaveable|SavedState""")
        val sources = File("src/main/java/io/github/nosferatuzodd7/orbislinktv/ui/trophies").listFiles()!!.toList()
        assertTrue("found the sources", sources.size >= 3)
        assertEquals(emptyList<String>(), sources.filter { logging.containsMatchIn(it.readText()) }.map { it.name })
    }
}
