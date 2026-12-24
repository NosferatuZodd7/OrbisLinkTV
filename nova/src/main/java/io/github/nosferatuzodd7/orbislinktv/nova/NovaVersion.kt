package io.github.nosferatuzodd7.orbislinktv.nova

/** A NOVA release: `X.Y.Z`, or `X.Y.Z-dev.N`, which comes before it (PROTOCOL.md §4.3). */
data class NovaVersion(val major: Int, val minor: Int, val patch: Int, val dev: Int?) : Comparable<NovaVersion> {
    override fun compareTo(other: NovaVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }, { it.dev ?: Int.MAX_VALUE })

    companion object {
        private val FORM = Regex("(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4})(?:-dev\\.([1-9][0-9]{0,8}))?")

        /** Null for anything but exactly that form: no "v", no leading zeros, nothing around it. */
        fun parse(text: String): NovaVersion? {
            val (major, minor, patch, dev) = FORM.matchEntire(text)?.destructured ?: return null
            return NovaVersion(major.toInt(), minor.toInt(), patch.toInt(), dev.toIntOrNull())
        }

        /** The forms of a hello's `bridge_release`: a release, or `X.Y.Z-local`, a build that is none. */
        internal fun isBridgeRelease(text: String) = (parse(text) ?: parse(text.removeSuffix("-local"))?.takeIf { it.dev == null }) != null
    }
}
