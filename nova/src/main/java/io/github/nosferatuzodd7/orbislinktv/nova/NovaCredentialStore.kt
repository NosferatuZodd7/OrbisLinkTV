package io.github.nosferatuzodd7.orbislinktv.nova

import android.content.Context

/** Where the device credential (PROTOCOL.md §4.2) is kept. A fake backs the tests. */
interface NovaCredentialStore {
    fun load(): DeviceCredential?
    fun save(credential: DeviceCredential)
    fun clear()
}

/**
 * App-private storage for the device credential. Android app files are already per-app ([Context.MODE_PRIVATE]); the
 * secret is never logged and never written outside this store. EncryptedSharedPreferences would be a plus but is not
 * required. The device secret is never sent again after pairing (§4.2).
 */
class PrefsCredentialStore(
    context: Context,
    name: String = "nova_credential",
) : NovaCredentialStore {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun load(): DeviceCredential? {
        val id = prefs.getString(KEY_ID, null) ?: return null
        val secret = prefs.getString(KEY_SECRET, null) ?: return null
        val scopes = prefs.getStringSet(KEY_SCOPES, emptySet()).orEmpty().mapNotNull { Scope.fromWire(it) }.toSet()
        return DeviceCredential(id, secret, scopes)
    }

    override fun save(credential: DeviceCredential) {
        prefs.edit()
            .putString(KEY_ID, credential.deviceId)
            .putString(KEY_SECRET, credential.deviceSecret)
            .putStringSet(KEY_SCOPES, credential.grantedScopes.map { it.name }.toSet())
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_ID = "device_id"
        const val KEY_SECRET = "device_secret"
        const val KEY_SCOPES = "granted_scopes"
    }
}
