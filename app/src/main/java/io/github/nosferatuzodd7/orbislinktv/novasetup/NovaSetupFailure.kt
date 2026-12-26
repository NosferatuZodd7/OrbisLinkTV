// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.novasetup

import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.R

/** Why connecting NOVA ended without it, each with its one plain sentence (OrbisLink's `NovaSetupError`). */
enum class NovaSetupFailure(@param:StringRes val message: Int) {
    Cancelled(R.string.nova_setup_cancelled),

    /** A fault of this app's own, ended as a failure like the others: what a console says must never take the app down. */
    Unexpected(R.string.nova_setup_unexpected),
    UnknownConsole(R.string.nova_setup_unknown_console),
    LanNotConfirmed(R.string.nova_setup_lan),

    // NOVA-HEN's releases.
    Unreachable(R.string.nova_setup_unreachable),
    RateLimited(R.string.nova_setup_rate_limited),
    NotPublished(R.string.nova_setup_not_published),
    Download(R.string.nova_setup_download),
    BadRelease(R.string.nova_setup_bad_release),
    AppTooOld(R.string.nova_setup_app_too_old),
    NovaTooOld(R.string.nova_setup_nova_too_old),
    HashMismatch(R.string.nova_setup_hash),
    ReleaseChanged(R.string.nova_setup_release_changed),
    NotAgreed(R.string.nova_setup_not_agreed),
    NotKept(R.string.nova_setup_not_kept),
    NoKeptFile(R.string.nova_setup_no_kept_file),

    // The console.
    /** Silent when asked who it is, or another one has its address. */
    ConsoleSilent(R.string.session_error_unreachable),
    JailbreakInactive(R.string.nova_setup_jailbreak_inactive),
    ConfigRefused(R.string.nova_setup_config_refused),
    Files(R.string.nova_setup_files),
    SettingsDiffer(R.string.nova_setup_settings_differ),
    SettingsNotKept(R.string.nova_setup_settings_not_kept),
    PortClosed(R.string.nova_setup_port_closed),
    WrongLoader(R.string.nova_setup_wrong_loader),

    /** A payload carries the firmwares it knows; on a PS5's other one it ends before its first line, and says nothing. */
    NotStartedPs5(R.string.nova_setup_not_started_ps5),
    LanUnsure(R.string.nova_setup_lan_unsure),
    StartedElsewhere(R.string.nova_setup_started_elsewhere),
    StillRunning(R.string.nova_setup_still_running),
    Occupied(R.string.nova_setup_occupied),
    OldElf(R.string.nova_setup_old_elf),
    NoCode(R.string.nova_setup_no_code),
    Pairing(R.string.nova_setup_pairing),
    NotStored(R.string.nova_setup_not_stored),
}

/** Never carries the pairing code, a secret or what a server said. [offer]: what to ask the user about, for [NovaSetupFailure.NotAgreed]. */
class NovaSetupException(val failure: NovaSetupFailure, val offer: NovaOffer? = null) : Exception(failure.name)
