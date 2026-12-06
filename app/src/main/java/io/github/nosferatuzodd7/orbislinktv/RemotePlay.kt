package io.github.nosferatuzodd7.orbislinktv

import android.content.Context
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository

/** The only place the running app gets its Remote Play implementation from. */
@Suppress("UNUSED_PARAMETER")
fun remotePlayRepository(context: Context): RemotePlayRepository =
    // shortcut: empty until feature/remoteplay-discovery is merged; then return ChiakiRemotePlayRepository(context)
    object : RemotePlayRepository {
        override suspend fun discoverConsoles(): Result<List<Console>> = Result.success(emptyList())

        override suspend fun addConsole(address: String): Result<Console> =
            Result.failure(UnsupportedOperationException("Adding a console is not available yet"))
    }
