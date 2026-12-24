// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.novasetup

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.nosferatuzodd7.orbislinktv.nova.Capability
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting

/** One of NOVA's optional functions, as the manifest of the NOVA that runs gives it (PROTOCOL.md §5). */
enum class NovaFunction {
    /** That NOVA does not have it: it needs a newer one. */
    Missing,

    /** Turned off in the console's settings. */
    Off,

    /** On there, and this TV's pairing lacks its permission. */
    Refused,

    /** On there, and not to be had right now. */
    Unavailable,
    Ready;

    /** Whether the console has it on, whatever this TV may do with it. */
    val runs get() = this >= Refused

    companion object {
        const val SPACE = "storage.space"
        const val NOTICES = "console.notify"

        fun of(capabilities: List<Capability>, id: String): NovaFunction {
            val one = capabilities.firstOrNull { it.id == id } ?: return Missing
            return if (!one.supported) Off else if (!one.granted) Refused else if (!one.available) Unavailable else Ready
        }
    }
}

/**
 * What the user chose for NOVA on one console, here only: nothing is ever turned off on the console, where another app
 * may be using it. [diskSpace] null: never chosen, shown when the console has it on. [waiting]: turned on here and not
 * seen running yet, as NOVA reads its settings only when it starts.
 */
data class NovaChoices(
    val lanAccepted: Boolean = false,
    val diskSpace: Boolean? = null,
    val notices: Boolean = false,
    val waiting: Set<NovaSetting> = emptySet(),
) {
    /** With [setting] turned [on] or off here; [seen] is what the NOVA that runs says of it, if one does. */
    fun with(setting: NovaSetting, on: Boolean, seen: NovaFunction?): NovaChoices {
        val waits = if (on && seen?.runs != true) waiting + setting else waiting - setting
        return if (setting == NovaSetting.DiskSpace) copy(diskSpace = on, waiting = waits) else copy(notices = on, waiting = waits)
    }

    /** Once a NOVA answered: what runs no longer waits, what is off there does, and what it does not have is given up. */
    fun seen(space: NovaFunction, console: NovaFunction): NovaChoices {
        fun waits(set: Set<NovaSetting>, setting: NovaSetting, wanted: Boolean, state: NovaFunction) = if (wanted && state == NovaFunction.Off) set + setting else set - setting
        return copy(
            diskSpace = diskSpace.takeUnless { it == true && space == NovaFunction.Missing },
            notices = notices && console != NovaFunction.Missing,
            waiting = waits(waits(waiting, NovaSetting.DiskSpace, diskSpace == true, space), NovaSetting.Notices, notices, console),
        )
    }
}

/** [NovaChoices] by console, in the app's private SharedPreferences: nothing secret. */
class NovaChoiceStore(private val prefs: SharedPreferences) {
    fun load(consoleId: String): NovaChoices {
        val flags = prefs.getStringSet(consoleId.lowercase(), null).orEmpty()
        return NovaChoices(
            lanAccepted = LAN in flags,
            diskSpace = if (SPACE_ON in flags) true else if (SPACE_OFF in flags) false else null,
            notices = NOTICES in flags,
            waiting = NovaSetting.entries.filterTo(mutableSetOf()) { WAITS + it.name in flags },
        )
    }

    fun save(consoleId: String, choices: NovaChoices) = prefs.edit {
        putStringSet(
            consoleId.lowercase(),
            setOfNotNull(
                LAN.takeIf { choices.lanAccepted },
                choices.diskSpace?.let { if (it) SPACE_ON else SPACE_OFF },
                NOTICES.takeIf { choices.notices },
            ) + choices.waiting.map { WAITS + it.name },
        )
    }

    companion object {
        private const val LAN = "lan_accepted"
        private const val SPACE_ON = "disk_space_on"
        private const val SPACE_OFF = "disk_space_off"
        private const val NOTICES = "notices"
        private const val WAITS = "waits_"

        fun create(context: Context) = NovaChoiceStore(context.getSharedPreferences("nova_choices", Context.MODE_PRIVATE))
    }
}
