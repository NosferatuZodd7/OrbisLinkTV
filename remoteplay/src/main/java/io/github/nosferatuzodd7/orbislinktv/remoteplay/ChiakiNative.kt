// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

/** Entry point to the native chiaki-lib build (libchiakijni.so). */
object ChiakiNative {
    init {
        System.loadLibrary("chiakijni")
    }

    /** Runs `chiaki_lib_init()` and returns `chiaki_error_string()` of its result ("Success" when it worked). */
    external fun libInit(): String
}
