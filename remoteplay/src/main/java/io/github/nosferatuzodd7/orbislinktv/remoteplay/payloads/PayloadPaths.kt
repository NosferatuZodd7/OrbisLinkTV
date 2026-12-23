// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

/**
 * Keeps every remote path inside the fixed payload folders. A name a console's FTP server returns is untrusted: it
 * must be a single, plain path segment before it is ever joined to a folder and sent back as RETR/STOR/DELE. Rejects
 * "..", path separators, NUL and control characters (the plan's §FTP safety).
 */
object PayloadPaths {
    /** Whether [name] is a safe single path segment: no separators, no "..", no NUL or control characters. */
    fun safeName(name: String): Boolean = oneSegment(name) && !name.contains("..")

    /** Whether [name] stays in its folder and fits in a command: [safeName], but dots inside a name are a name. */
    fun oneSegment(name: String): Boolean {
        if (name.isEmpty() || name == "." || name == "..") return false
        return name.none { c -> c == '/' || c == '\\' || c.code < 0x20 || c.code == 0x7f }
    }

    /** Collapses repeated and trailing slashes to one absolute path; does not resolve "..", which [safeName] rejects. */
    fun normalize(path: String): String = "/" + path.split('/').filter { it.isNotEmpty() }.joinToString("/")

    /** The absolute path of [name] inside the fixed folder [dir]; throws when the name is unsafe. */
    fun childPath(dir: String, name: String): String {
        require(safeName(name)) { "unsafe file name from the console" }
        return normalize("$dir/$name")
    }
}
