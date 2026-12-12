// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccountStore
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

// Software AES key: the Android Keystore does not exist on the JVM (as in PsnAccountStoreTest).
class RegistrationReceiverStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val accounts by lazy { PsnAccountStore(tmp.root.resolve("psn-accounts.bin")) { key } }
    private val store by lazy {
        RegistrationReceiver.store(CredentialStore(tmp.root.resolve("credentials.bin")) { key }, accounts)
    }

    @Test
    fun aReceivedAccountIsAddedWithThePcName() {
        store.accountSaved("AQIDBAUGBwg=", "Player")
        assertEquals(listOf(PsnAccount("AQIDBAUGBwg=", "Player")), accounts.all())
    }

    @Test
    fun aNameGivenOnTheTvIsKept() {
        accounts.save(PsnAccount("AQIDBAUGBwg=", "Living room"))
        store.accountSaved("AQIDBAUGBwg=", "Player")
        assertEquals(listOf(PsnAccount("AQIDBAUGBwg=", "Living room")), accounts.all())
    }
}
