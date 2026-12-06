package io.github.nosferatuzodd7.orbislinktv

import android.content.Context
import androidx.annotation.VisibleForTesting
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ChiakiRemotePlayRepository
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository

/** JVM tests swap in a fake: the native library does not exist there. The app never changes it. */
@VisibleForTesting
internal var remotePlayRepositoryFactory: (Context) -> RemotePlayRepository = { ChiakiRemotePlayRepository(it.applicationContext) }

/** The only place the running app gets its Remote Play implementation from. */
fun remotePlayRepository(context: Context): RemotePlayRepository = remotePlayRepositoryFactory(context)
