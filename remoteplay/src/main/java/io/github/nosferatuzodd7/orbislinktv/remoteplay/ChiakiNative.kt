// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

/** Entry point to the native chiaki-lib build (libchiakijni.so). Every call here blocks: never on the main thread. */
object ChiakiNative {
    /** How many entries [discoveryProbe] and [discoveryScan] return per console, in the order [consolesFrom] reads. */
    internal const val FIELDS_PER_CONSOLE = 8

    init {
        System.loadLibrary("chiakijni")
    }

    /** Runs `chiaki_lib_init()` and returns `chiaki_error_string()` of its result ("Success" when it worked). */
    external fun libInit(): String

    /**
     * Asks [address] on the PS4 and PS5 discovery ports; waits at most [timeoutMs].
     * [ps4Port] 0 means the protocol's ports; anything else is for tests only.
     * Returns [FIELDS_PER_CONSOLE] UTF-8 byte arrays (or null) per console that answered; empty when nobody did.
     * Throws [IllegalArgumentException] when the address does not resolve, [java.io.IOException] without a socket.
     */
    @JvmName("discoveryProbe") // internal names are mangled on the JVM; the C symbol is Java_..._discoveryProbe
    internal external fun discoveryProbe(address: String, timeoutMs: Int, ps4Port: Int): Array<ByteArray?>

    /** Sends search requests to IPv4 [broadcasts] and [hosts] for [timeoutMs]; same result as [discoveryProbe]. */
    @JvmName("discoveryScan")
    internal external fun discoveryScan(broadcasts: Array<String>, hosts: Array<String>, timeoutMs: Int): Array<ByteArray?>

    /**
     * Registers on the console at [address] (chiaki_regist), blocking at most [timeoutMs]. [accountId] is 8 bytes
     * little-endian. Returns [RegistBlob.SIZE] bytes, read by [RegistBlob.read]: they hold the keys, so wipe them.
     */
    @JvmName("register")
    internal external fun register(
        address: String,
        ps5: Boolean,
        systemVersion: String,
        accountId: ByteArray,
        pin: Int,
        timeoutMs: Int,
    ): ByteArray

    /** Sends the wake-up packet; [registKey] is `rp_regist_key` (16 bytes). Returns a ChiakiErrorCode, 0 on success. */
    @JvmName("wakeup")
    internal external fun wakeup(address: String, registKey: ByteArray, ps5: Boolean): Int

    // Remote Play session (session-jni.c). sessionCreate copies the keys into chiaki; the caller wipes its arrays.

    /** Sets up decoders and `chiaki_session_init`; returns the native session. Throws [java.io.IOException]. */
    @JvmName("sessionCreate")
    internal external fun sessionCreate(
        host: String,
        ps5: Boolean,
        registKey: ByteArray,
        rpKey: ByteArray,
        width: Int,
        height: Int,
        fps: Int,
        bitrateKbps: Int,
        codec: Int,
        listener: io.github.nosferatuzodd7.orbislinktv.remoteplay.session.NativeSessionEvents,
    ): Long

    /** `chiaki_session_start`: a ChiakiErrorCode, 0 on success. */
    @JvmName("sessionStart")
    internal external fun sessionStart(session: Long): Int

    /** Answers a login-PIN request with [pin] (ASCII digits); chiaki copies them and the native buffer is wiped. */
    @JvmName("sessionSetLoginPin")
    internal external fun sessionSetLoginPin(session: Long, pin: ByteArray)

    /** Stops and joins (when [started]) and frees the session: [session] is invalid afterwards. Blocks. */
    @JvmName("sessionClose")
    internal external fun sessionClose(session: Long, started: Boolean)

    /** The decoder's output surface; null stops the decoder and releases the old surface before returning. */
    @JvmName("sessionSetSurface")
    internal external fun sessionSetSurface(session: Long, surface: android.view.Surface?)

    /**
     * A `ChiakiControllerState`, field by field (input.ControllerState documents the mapping); [touchX] -1 is no finger
     * on the touchpad, otherwise one at ([touchX], [touchY]) that keeps its touch id until it is lifted.
     */
    @JvmName("sessionSetControllerState")
    internal external fun sessionSetControllerState(
        session: Long, buttons: Int, l2: Int, r2: Int, leftX: Int, leftY: Int, rightX: Int, rightY: Int, touchX: Int, touchY: Int,
    )

    /** Mutes or unmutes the console's audio on this TV (the stream goes on). */
    @JvmName("sessionSetMuted")
    internal external fun sessionSetMuted(session: Long, muted: Boolean)

    /**
     * Turns this TV's microphone on or off for the console (chiaki's MIC_CONNECT once, then MIC_TOGGLE); false when the
     * session is not connected or chiaki could not take it. [sessionMicFrame] is encoded and sent only while it is on.
     */
    @JvmName("sessionSetMicrophone")
    internal external fun sessionSetMicrophone(session: Long, on: Boolean): Boolean

    /** One 10 ms frame (480 samples of 48 kHz mono 16-bit PCM) from a direct [pcm] buffer, Opus-encoded and sent. */
    @JvmName("sessionMicFrame")
    internal external fun sessionMicFrame(session: Long, pcm: java.nio.ByteBuffer)

    /** Asks the console to enter rest mode; false when the session is not connected or the request failed. */
    @JvmName("sessionGotoBed")
    internal external fun sessionGotoBed(session: Long): Boolean

    /** Fills [out] with frames rendered, Mbit/s, packet loss and connect RTT in ms; -1 where unmeasured. */
    @JvmName("sessionStats")
    internal external fun sessionStats(session: Long, out: DoubleArray)
}
