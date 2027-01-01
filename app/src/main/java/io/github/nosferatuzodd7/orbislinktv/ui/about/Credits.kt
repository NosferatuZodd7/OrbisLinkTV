// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.about

import androidx.annotation.StringRes
import io.github.nosferatuzodd7.orbislinktv.R

/**
 * What the APK carries besides its own code, for the About cards and the third-party notices alike.
 *
 * @param version what this build pins (CMake, a submodule commit, the version catalog); empty when nothing proves one.
 * @param notices the licence texts, as asset paths (app/build.gradle.kts copies them in).
 * @param pin the submodule whose commit [version] ends with, for CreditsTest.
 */
data class Credit(
    val name: String,
    @StringRes val what: Int,
    val license: String,
    val version: String = "",
    val notices: List<String> = emptyList(),
    val pin: String? = null,
)

// Only what is in the APK: GoldHEN and etaHEN are what the payloads screen talks to, not code the app carries.
val credits = listOf(
    Credit(
        "chiaki-ng", R.string.credit_chiaki, "AGPL-3.0-only + OpenSSL exception", "1.10.0 · a9a2805",
        listOf("notices/chiaki-ng.txt"), pin = "third-party/chiaki-ng",
    ),
    Credit("OpenSSL", R.string.credit_openssl, "Apache-2.0", "3.5.10", listOf("notices/apache-2.0.txt")),
    Credit(
        "libcurl", R.string.credit_curl, "curl", "8.11.0-DEV · b1ef0e1", listOf("notices/curl.txt"),
        pin = "third-party/chiaki-ng/third-party/curl",
    ),
    Credit(
        "nanopb", R.string.credit_nanopb, "Zlib", "0.4.9.1 · cad3c18", listOf("notices/nanopb.txt"),
        pin = "third-party/chiaki-ng/third-party/nanopb",
    ),
    Credit(
        "Jerasure", R.string.credit_jerasure, "BSD-3-Clause", "505ccb4", listOf("notices/jerasure.txt"),
        pin = "third-party/chiaki-ng/third-party/jerasure",
    ),
    Credit(
        "GF-Complete", R.string.credit_gf_complete, "BSD-3-Clause", "fa54a46", listOf("notices/gf-complete.txt"),
        pin = "third-party/chiaki-ng/third-party/gf-complete",
    ),
    Credit("json-c", R.string.credit_json_c, "MIT", "0.17 · b4c371f", listOf("notices/json-c.txt"), pin = "third-party/json-c"),
    Credit(
        "miniupnpc", R.string.credit_miniupnpc, "BSD-3-Clause", "2.2.8 · b55145e", listOf("notices/miniupnpc.txt"),
        pin = "third-party/miniupnp",
    ),
    Credit("Opus", R.string.credit_opus, "BSD-3-Clause", "1.5.2", listOf("notices/opus.txt")),
    Credit("Jetpack Compose for TV", R.string.credit_compose, "Apache-2.0", "1.1.0 · BOM 2026.12.00", listOf("notices/apache-2.0.txt")),
    Credit(
        "AndroidX Activity · Navigation · Lifecycle", R.string.credit_androidx, "Apache-2.0", "1.13.0 · 2.10.2 · 2.11.1",
        listOf("notices/apache-2.0.txt"),
    ),
    Credit("Kotlin · kotlinx.coroutines", R.string.credit_kotlin, "Apache-2.0", "2.5.0 · 1.11.0", listOf("notices/apache-2.0.txt")),
    Credit("OkHttp · Okio", R.string.credit_okhttp, "Apache-2.0", "4.12.0 · 3.6.0", listOf("notices/apache-2.0.txt")),
    Credit(
        "Archivo · Figtree · JetBrains Mono", R.string.credit_fonts, "OFL-1.1",
        notices = listOf("notices/archivo.txt", "notices/figtree.txt", "notices/jetbrains-mono.txt"),
    ),
    Credit(
        "Barlow Condensed · EB Garamond · Share Tech Mono · Shippori Mincho B1", R.string.credit_theme_fonts, "OFL-1.1",
        notices = listOf("notices/barlow-condensed.txt", "notices/eb-garamond.txt", "notices/share-tech-mono.txt", "notices/shippori-mincho.txt"),
    ),
    Credit("Lucide", R.string.credit_lucide, "ISC", notices = listOf("notices/lucide.txt")),
    Credit("OrbisLink", R.string.credit_orbislink, "AGPL-3.0-or-later", notices = listOf("LICENSE")),
)

/** The third-party notices screen: each credit, then each licence text the first time one names it. */
fun noticesText(credits: List<Credit>, string: (Int) -> String, read: (String) -> String): String {
    val shown = mutableSetOf<String>()
    return credits.joinToString("\n\n") { credit ->
        val head = listOf(credit.name, "${string(credit.what)} · ${credit.license}", credit.version).filter { it.isNotEmpty() }
        val texts = credit.notices.filter(shown::add).map { read(it).trim() }
        (head + texts).joinToString("\n\n")
    } + "\n"
}
