// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.updates

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.updater.AndroidApkInspector
import io.github.nosferatuzodd7.orbislinktv.updater.ApkInstaller
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import io.github.nosferatuzodd7.orbislinktv.updater.Downloaded
import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import io.github.nosferatuzodd7.orbislinktv.updater.InstallResultReceiver
import io.github.nosferatuzodd7.orbislinktv.updater.InstallState
import io.github.nosferatuzodd7.orbislinktv.updater.UpdateOffer
import io.github.nosferatuzodd7.orbislinktv.updater.Updater
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** What the Updates screen uses from :updater: [AndroidUpdates] on a device, a fake in tests. The calls block. */
interface Updates {
    /** False for every build but an official release (BuildConfig.UPDATER_ENABLED). */
    val enabled: Boolean
    val installState: StateFlow<InstallState>

    fun check(channel: Channel): UpdateOffer?

    fun prepare(offer: UpdateOffer, onDownloaded: () -> Unit): Downloaded

    fun canInstall(): Boolean

    fun unknownSourcesSettings(): Intent

    fun install(apk: Downloaded)
}

class AndroidUpdates(context: Context) : Updates {
    private val app = context.applicationContext
    override val enabled = BuildConfig.UPDATER_ENABLED
    private val updater = Updater(
        BuildConfig.UPDATER_REPOSITORY, enabled, BuildConfig.RELEASE_CERT_SHA256.split(',').filter { it.isNotEmpty() }.toSet(),
        AndroidApkInspector(app), File(app.cacheDir, "updates"), Downloader(),
    )
    private val installer = ApkInstaller(app)
    override val installState = InstallResultReceiver.events

    override fun check(channel: Channel) = updater.check(channel)

    override fun prepare(offer: UpdateOffer, onDownloaded: () -> Unit) = updater.prepare(offer, onDownloaded)

    override fun canInstall() = installer.canInstall()

    override fun unknownSourcesSettings() = installer.unknownSourcesSettings()

    override fun install(apk: Downloaded) = installer.install(apk)
}

/** Replaced in tests. */
var updatesFactory: (Context) -> Updates = ::AndroidUpdates

/** The chosen channel; until the user picks one, Beta on a -dev.N pre-release (installed from the beta channel), else Stable. */
class UpdateChannelStore(private val prefs: SharedPreferences, private val versionName: String = BuildConfig.VERSION_NAME) {
    fun load(): Channel = prefs.getString(KEY, null)?.let { name -> Channel.entries.firstOrNull { it.name == name } }
        ?: if ("-dev." in versionName) Channel.BETA else Channel.STABLE

    fun save(channel: Channel) = prefs.edit { putString(KEY, channel.name) }

    companion object {
        private const val KEY = "channel"

        fun create(context: Context) = UpdateChannelStore(context.getSharedPreferences("updates", Context.MODE_PRIVATE))
    }
}
