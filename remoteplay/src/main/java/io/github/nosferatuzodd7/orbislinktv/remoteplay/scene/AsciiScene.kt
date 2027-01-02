// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.scene

import java.nio.ByteBuffer

/** libscenes.so (src/main/cpp/scenes), which is not Remote Play's: a device that cannot load it has no scenes, and everything else. */
internal object SceneNative {
    val loaded = try {
        // A build of it for the machine the tests run on (docs/testing.md).
        System.getProperty("orbislinktv.scenes")?.let { System.load(it) } ?: System.loadLibrary("scenes")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun create(name: String, columns: Int, rows: Int, letters: ByteArray, cellWidth: Int, cellHeight: Int): Long
    external fun draw(handle: Long, seconds: Double, pixels: ByteBuffer): Boolean
    external fun stillSecond(name: String): Double
    external fun destroy(handle: Long)
}

/**
 * A moving picture made of letters: "bonfire" or "bloom" (docs/design.md, "Themes"). [width] x [height] px. Used by one thread at
 * a time, and not after [close].
 */
class AsciiScene private constructor(private var handle: Long, val width: Int, val height: Int, val stillSecond: Double) : AutoCloseable {
    /** The scene at [seconds], in [pixels]: a direct buffer of [width] x [height] premultiplied ARGB_8888 pixels. */
    fun draw(seconds: Double, pixels: ByteBuffer) = check(handle != 0L && SceneNative.draw(handle, seconds, pixels)) { "not a direct buffer of $width x $height" }

    override fun close() {
        SceneNative.destroy(handle)
        handle = 0
    }

    companion object {
        /** [letters]: ' ' to '~' one under the other, each [cellWidth] x [cellHeight], one byte of ink a pixel. Null where there is no such scene. */
        fun make(name: String, columns: Int, rows: Int, letters: ByteArray, cellWidth: Int, cellHeight: Int): AsciiScene? {
            if (!SceneNative.loaded) return null
            val handle = SceneNative.create(name, columns, rows, letters, cellWidth, cellHeight)
            return if (handle == 0L) null else AsciiScene(handle, columns * cellWidth, rows * cellHeight, SceneNative.stillSecond(name))
        }
    }
}
