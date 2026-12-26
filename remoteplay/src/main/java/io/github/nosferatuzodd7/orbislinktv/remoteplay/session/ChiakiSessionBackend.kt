// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.session

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.view.Surface
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ChiakiNative
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState
import java.io.IOException

/** Called by session-jni.c by name and signature: kept through R8 by consumer-rules.pro. */
interface NativeSessionEvents {
    fun onNativeEvent(type: Int, a: Int, b: Int)
}

// session-jni.c EVENT_*.
internal const val EVENT_CONNECTED = 0
internal const val EVENT_QUIT = 1
internal const val EVENT_RUMBLE = 2
internal const val EVENT_LOGIN_PIN = 3
internal const val EVENT_CANT_DISPLAY = 4
internal const val EVENT_DECODER_FAILED = 5

/** The native event codes to [SessionEvents]; a decoder that cannot start, or dies, ends the session as a lost stream would. */
internal fun dispatchNativeEvent(type: Int, a: Int, b: Int, events: SessionEvents) {
    when (type) {
        EVENT_CONNECTED -> events.onConnected()
        EVENT_QUIT -> events.onQuit(QuitReason.of(a), code = b)
        EVENT_RUMBLE -> events.onRumble(a and 0xff, b and 0xff)
        EVENT_LOGIN_PIN -> events.onLoginPinRequested(incorrect = a != 0)
        EVENT_CANT_DISPLAY -> events.onContentBlocked(a != 0)
        EVENT_DECODER_FAILED -> events.onDecoderFailed()
    }
}

/**
 * The registration used for [consoleId] by a session and by wake-up: the newest one, stored last, which its card shows.
 * shortcut: one PSN account per console is assumed; offer a choice when several accounts registered the same console.
 */
internal fun registrationFor(consoleId: String, stored: List<RegisteredConsole>): RegisteredConsole =
    stored.lastOrNull { it.hostId.equals(consoleId, ignoreCase = true) } ?: throw SessionStartException(SessionError.NotRegistered)

/** A decoder that runs on the processor, by the name Android and the usual makers give them: before Android 10 nothing else tells. */
internal fun isSoftwareDecoder(name: String) =
    listOf("OMX.google.", "c2.android.", "OMX.ffmpeg.", "OMX.qcom.video.decoder.hevcswvdec").any { name.startsWith(it, ignoreCase = true) }

/** [RemotePlaySessionBackend] on chiaki-lib (session-jni.c). Runs on a real TV only: the JVM has no libchiakijni. */
class ChiakiSessionBackend(context: Context) : RemotePlaySessionBackend {
    private val store = CredentialStore.create(context.applicationContext)
    private val context = context.applicationContext

    override fun open(request: SessionRequest, events: SessionEvents): BackendSession {
        if (!hasDecoder(VideoCodec.H264.mime)) throw SessionStartException(SessionError.DecoderUnavailable)
        val stored = try {
            store.all()
        } catch (e: IOException) { // CredentialsUnreadableException, CredentialsUnavailableException
            throw SessionStartException(SessionError.CredentialsUnavailable, e)
        }
        try {
            return start(request, registrationFor(request.console.id, stored), events)
        } finally {
            stored.forEach { it.registKey.fill(0); it.rpKey.fill(0) } // native holds its own copy by now
        }
    }

    private fun start(request: SessionRequest, registered: RegisteredConsole, events: SessionEvents): BackendSession {
        val settings = request.settings.resolve(registered.isPs5, hevcDecoderAvailable())
        val listener = object : NativeSessionEvents {
            override fun onNativeEvent(type: Int, a: Int, b: Int) = dispatchNativeEvent(type, a, b, events)
        }
        val ptr = try {
            ChiakiNative.sessionCreate(
                request.console.address, registered.isPs5, registered.registKey, registered.rpKey,
                settings.resolution.width, settings.resolution.height, settings.fps, settings.effectiveBitrateKbps,
                settings.codec.chiakiValue, listener,
            )
        } catch (e: IOException) {
            throw SessionStartException(SessionError.Internal, e)
        } catch (e: LinkageError) {
            throw SessionStartException(SessionError.Internal, e)
        }
        val result = ChiakiNative.sessionStart(ptr)
        if (result != 0) {
            ChiakiNative.sessionClose(ptr, started = false)
            throw SessionStartException(SessionError.Internal, IOException("chiaki error $result"))
        }
        // The stored passcode (if any, e.g. received from the PC) is tried first on a login-PIN request. A typed one is
        // never saved. The passcode String cannot be wiped (JVM), but the arrays here can.
        return NativeSession(ptr, registered.passcode?.toCharArray(), MicRoute(context))
    }

    /** Only the TV's chip: HEVC decoded on the processor is slow and jerky. */
    override fun hevcDecoderAvailable() = hasDecoder(VideoCodec.H265.mime) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) it.isHardwareAccelerated else !isSoftwareDecoder(it.name)
    }

    private fun hasDecoder(mime: String, wanted: (MediaCodecInfo) -> Boolean = { true }) = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .any { !it.isEncoder && it.supportedTypes.any { type -> type.equals(mime, ignoreCase = true) } && wanted(it) }
}

/**
 * One native session. The pointer is only used under [lock] and only while not [closed]; [close] marks it closed
 * under the lock, then stops and joins outside it, so a surface change never waits for chiaki's threads. The
 * microphone's thread sends each frame under the same lock, so it is stopped outside it.
 */
private class NativeSession(
    private val ptr: Long,
    /** The console's stored passcode, captured at open so it survives the key wipe; wiped on [close]. */
    private val passcode: CharArray?,
    /** Picks and routes the microphone (a Bluetooth headset's call path) each time it starts. */
    route: MicRoute,
) : BackendSession {
    private val lock = Any()
    private var closed = false
    private val stats = DoubleArray(4)
    private val mic = MicCapture(
        send = { pcm -> synchronized(lock) { if (!closed) ChiakiNative.sessionMicFrame(ptr, pcm) } },
        // The recorder failed: the console hears the microphone go off; the next setMicrophone(true) starts a new one.
        ended = { synchronized(lock) { if (!closed) ChiakiNative.sessionSetMicrophone(ptr, false) } },
        route = route,
    )

    override fun storedPasscode(): CharArray? = synchronized(lock) { passcode?.copyOf() }

    override fun submitLoginPin(pin: CharArray) = synchronized(lock) {
        if (closed) return@synchronized
        val bytes = ByteArray(pin.size) { pin[it].code.toByte() } // ASCII digits
        try {
            ChiakiNative.sessionSetLoginPin(ptr, bytes)
        } finally {
            bytes.fill(0)
        }
    }

    override fun setSurface(surface: Surface?) = synchronized(lock) {
        if (!closed) ChiakiNative.sessionSetSurface(ptr, surface)
    }

    override fun setControllerState(state: ControllerState) = synchronized(lock) {
        if (!closed) {
            ChiakiNative.sessionSetControllerState(
                ptr, state.buttons, state.l2, state.r2,
                state.leftX.toInt(), state.leftY.toInt(), state.rightX.toInt(), state.rightY.toInt(),
                state.touch?.x ?: -1, state.touch?.y ?: -1,
            )
        }
    }

    override fun setMuted(muted: Boolean) = synchronized(lock) {
        if (!closed) ChiakiNative.sessionSetMuted(ptr, muted)
    }

    override fun setMicrophone(on: Boolean) {
        if (on && !mic.start()) return // nothing to record: the console is not told
        if (!on) mic.stop()
        val told = synchronized(lock) { !closed && ChiakiNative.sessionSetMicrophone(ptr, on) }
        if (on && !told) mic.stop()
    }

    override fun gotoBed(): Boolean = synchronized(lock) { !closed && ChiakiNative.sessionGotoBed(ptr) }

    override fun stats(): RawStats = synchronized(lock) {
        if (!closed) ChiakiNative.sessionStats(ptr, stats)
        fun measured(v: Double) = v.takeIf { it >= 0 }
        RawStats(stats[0].toLong(), measured(stats[1]), measured(stats[2]), measured(stats[3]))
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            passcode?.fill('\u0000') // the stored passcode leaves no copy once the session is done
            ChiakiNative.sessionSetSurface(ptr, null) // the decoder lets go of the surface first
        }
        try {
            mic.stop()
        } finally {
            ChiakiNative.sessionClose(ptr, started = true)
        }
    }
}
