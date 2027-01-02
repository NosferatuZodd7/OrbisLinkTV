// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.content.Context
import io.github.nosferatuzodd7.orbislinktv.R

// What is said of the other devices at work on a console: the sentences of operation_cases.tsv, for the PC app and this one.

private const val TITLE_SHOWN = 60

/** Who works from [from], one of the activity file's words, to begin a sentence. */
internal fun who(context: Context, from: String): String = context.getString(
    when (from) {
        "pc" -> R.string.activity_who_pc
        "tv" -> R.string.activity_who_tv
        "phone-pc" -> R.string.activity_who_phone_pc
        else -> R.string.activity_who_phone_tv
    },
).capitalized(context)

/** From where that is: "from the PC". */
internal fun whoOf(context: Context, from: String): String = context.getString(
    when (from) {
        "pc" -> R.string.activity_who_of_pc
        "tv" -> R.string.activity_who_of_tv
        "phone-pc" -> R.string.activity_who_of_phone_pc
        else -> R.string.activity_who_of_phone_tv
    },
)

/** How it goes, and how far it is when that is known. */
internal fun OtherJob.how(context: Context): String {
    if (noNews) return context.getString(R.string.activity_state_no_news, whoOf(context, job.from))
    val percent = job.percentText
    return when (job.state) {
        "waiting" -> context.getString(R.string.activity_state_waiting, whoOf(context, job.from))
        "paused" -> context.getString(R.string.activity_state_paused)
        "sending" -> context.getString(R.string.activity_state_sending) + percent
        "installing" -> context.getString(R.string.activity_state_installing) + percent
        "handed" -> context.getString(R.string.activity_state_handed)
        "removing" -> context.getString(R.string.activity_state_removing)
        "asking" -> context.getString(R.string.activity_state_asking)
        "done" -> context.getString(R.string.activity_state_done)
        "failed" -> context.getString(R.string.activity_state_failed)
        "cancelled" -> context.getString(R.string.activity_state_cancelled)
        else -> context.getString(R.string.activity_state_unconfirmed)
    }
}

/** What [op], one of the activity file's words, is doing. */
internal fun doing(context: Context, op: String): String = context.getString(
    when (op) {
        "install_on_console", "install_pkg", "convert" -> R.string.activity_op_install
        "copy_to_console", "copy_to" -> R.string.activity_op_copy
        "uninstall" -> R.string.activity_op_uninstall
        "uninstall_update" -> R.string.activity_op_uninstall_update
        "delete_pkg" -> R.string.activity_op_delete_pkg
        "store_app", "store_pkg" -> R.string.activity_op_store
        "store_app_remove" -> R.string.activity_op_store_remove
        "store_tool" -> R.string.activity_op_store_tool
        "cheat_put" -> R.string.activity_op_cheat_put
        "cheat_remove" -> R.string.activity_op_cheat_remove
        "patch_on" -> R.string.activity_op_patch_on
        "patch_off" -> R.string.activity_op_patch_off
        "payload_run" -> R.string.activity_op_payload_run
        "payload_boot_on" -> R.string.activity_op_payload_boot_on
        "payload_boot_off" -> R.string.activity_op_payload_boot_off
        "capture_delete" -> R.string.activity_op_capture_delete
        "nova_connect" -> R.string.activity_op_nova_connect
        "nova_update" -> R.string.activity_op_nova_update
        "nova_remove" -> R.string.activity_op_nova_remove
        "leftover_delete" -> R.string.activity_op_leftover_delete
        else -> R.string.activity_op_aside_restore
    },
)

/** What it is doing with the same thing. Anyone may have written the title: one that is long is cut, and what the sentence warns of stays in sight. */
private fun OtherJob.text(context: Context): String {
    val title = if (job.name.length > TITLE_SHOWN) job.name.take(TITLE_SHOWN).dropLastWhile(Char::isHighSurrogate).trimEnd() + "…" else job.name
    if (noNews) return context.getString(R.string.activity_other_no_news, who(context, job.from), title)
    // Handed, waiting, paused or asking: nobody is at work on it now, and it may stay so for ever.
    if (!job.running) return "«$title» · ${whoOf(context, job.from)}. ${how(context)}."
    return context.getString(R.string.activity_other, who(context, job.from), title, doing(context, job.op) + job.percentText)
}

/** The Store's line of a device at work on its console, what changes first and the title last: it is what is cut where room is short. Null: none is. */
internal fun OtherDevices.atWork(context: Context): String? = devices.filterNot { it.noNews }.firstNotNullOfOrNull { other -> other.says.jobs.firstOrNull { it.running } }?.run {
    context.getString(R.string.activity_at_work, doing(context, op).capitalized(context) + percentText, title)
}

private val ActivityJob.percentText get() = if (percent < 0) "" else ", $percent%"

/** As a sentence on this TV begins. */
internal fun String.capitalized(context: Context) = replaceFirstChar { it.titlecase(context.resources.configuration.locales[0]) }

/** The question's words: a sentence a device, those at work first. */
internal fun StoreJob.Asks.text(context: Context): String =
    (others.sortedBy { it.noNews }.distinctBy { it.device }.take(2).map { it.text(context) } + told.text(context)).joinToString("\n")

internal fun Told.text(context: Context): List<String> = listOfNotNull(
    if (newer) context.getString(R.string.activity_newer) else null,
    if (unknown) context.getString(R.string.activity_cannot_know_others) else null,
    sending?.let { context.getString(R.string.activity_other_same_console, who(context, it)) },
)
