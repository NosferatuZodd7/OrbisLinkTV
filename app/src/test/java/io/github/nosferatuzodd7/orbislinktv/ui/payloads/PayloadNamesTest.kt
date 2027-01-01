// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Test

/** payload_names.tsv is the PC app's too, byte for byte: changed here, it is changed there as well. */
class PayloadNamesTest {
    private val table = javaClass.getResourceAsStream("/payload_names.tsv")!!.readBytes()

    @Test
    fun theTableIsThePcsToTheByte() = assertEquals(
        "4eca1bcdda3f5d144ae80c2d1164dd73955bdb775f8234175e5411cf10354cb7",
        MessageDigest.getInstance("SHA-256").digest(table).joinToString("") { "%02x".format(it) },
    )

    @Test
    fun everyFileIsCalledAsTheTableSays() {
        val cases = table.decodeToString().split('\n').filter { it.isNotEmpty() && !it.startsWith("#") }.drop(1)
        assertEquals(66, cases.size)
        val read = cases.map { it.substringBefore('\t') }.map { file ->
            "$file\t${PayloadLayout.payloadKey(file)}\t${if (accountActivatorNote(file) != null) "yes" else "no"}"
        }
        assertEquals(cases.joinToString("\n"), read.joinToString("\n"))
    }
}
