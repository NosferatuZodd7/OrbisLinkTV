// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import android.content.Intent
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import io.github.nosferatuzodd7.orbislinktv.updater.Downloaded
import io.github.nosferatuzodd7.orbislinktv.updater.InstallState
import io.github.nosferatuzodd7.orbislinktv.updater.ReleaseAsset
import io.github.nosferatuzodd7.orbislinktv.updater.ReleaseVersion
import io.github.nosferatuzodd7.orbislinktv.updater.UpdateOffer
import io.github.nosferatuzodd7.orbislinktv.updates.Updates
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

fun offer(tag: String): UpdateOffer {
    val version = ReleaseVersion.parse(tag)!!
    fun asset(name: String) = ReleaseAsset(name, "https://github.com/NosferatuZodd7/OrbisLinkTV/releases/download/$tag/$name", 10)
    return UpdateOffer(version, version.versionCode!!, asset("app.apk"), asset("app.apk.sha256"), asset("update.json"))
}

/** No network, no PackageInstaller: answers are set by the test, calls are recorded. */
class FakeUpdates(override val enabled: Boolean = true) : Updates {
    override val installState = MutableStateFlow<InstallState>(InstallState.Idle)
    var offer: UpdateOffer? = null
    var checkError: Exception? = null
    var prepareError: Exception? = null
    var installAllowed = true
    val checked = mutableListOf<Channel>()
    val prepared = mutableListOf<UpdateOffer>()
    val installed = mutableListOf<Downloaded>()
    var statusWhenDownloaded: (() -> Unit)? = null

    override fun check(channel: Channel): UpdateOffer? {
        checked += channel
        checkError?.let { throw it }
        return offer
    }

    override fun prepare(offer: UpdateOffer, onDownloaded: () -> Unit): Downloaded {
        prepared += offer
        onDownloaded()
        statusWhenDownloaded?.invoke()
        prepareError?.let { throw it }
        return Downloaded(File("update.apk"), "00".repeat(32), 10)
    }

    override fun canInstall() = installAllowed

    override fun unknownSourcesSettings() = Intent("test.UNKNOWN_SOURCES")

    override fun install(apk: Downloaded) {
        installed += apk
    }
}
