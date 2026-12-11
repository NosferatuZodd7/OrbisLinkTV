// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.input

/** What kind of controller a gamepad is, from its USB/Bluetooth vendor and product IDs. */
enum class ControllerFamily { DualShock4, DualSense, DualSenseEdge, Generic }

/**
 * A connected gamepad as the app sees it. Every family is sent to the console as a DualShock 4 (decision D10):
 * the family only changes what the diagnostics screen shows.
 */
data class ControllerProfile(
    val family: ControllerFamily,
    val vendorId: Int,
    val productId: Int,
) {
    companion object {
        const val SONY_VENDOR_ID = 0x054C

        // Sony product IDs (the same ones AOSP's Vendor_054c_Product_<id>.kl key layouts are named after).
        const val DS4_V1 = 0x05C4
        const val DS4_V2 = 0x09CC
        const val DUALSENSE = 0x0CE6
        const val DUALSENSE_EDGE = 0x0DF2

        fun detect(vendorId: Int, productId: Int): ControllerProfile {
            val family = if (vendorId != SONY_VENDOR_ID) ControllerFamily.Generic else when (productId) {
                DS4_V1, DS4_V2 -> ControllerFamily.DualShock4
                DUALSENSE -> ControllerFamily.DualSense
                DUALSENSE_EDGE -> ControllerFamily.DualSenseEdge
                else -> ControllerFamily.Generic
            }
            return ControllerProfile(family, vendorId, productId)
        }
    }
}
