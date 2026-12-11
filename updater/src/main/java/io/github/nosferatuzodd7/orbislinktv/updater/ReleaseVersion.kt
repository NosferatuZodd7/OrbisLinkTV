package io.github.nosferatuzodd7.orbislinktv.updater

/** The update channels of ADR-0003 §1: Stable takes `vX.Y.Z`, Beta takes those and `vX.Y.Z-dev.N`. */
enum class Channel { STABLE, BETA }

/** A release tag of this app: `vX.Y.Z` (stable) or `vX.Y.Z-dev.N` (beta). */
data class ReleaseVersion(val major: Int, val minor: Int, val patch: Int, val dev: Int?) : Comparable<ReleaseVersion> {

    val isStable: Boolean get() = dev == null

    /**
     * ADR-0003 §5: `MAJOR·10^8 + MINOR·10^6 + PATCH·10^4 + S`, S = 9999 for stable and N for `-dev.N`.
     * Null outside the ranges that keep the code unique and inside an Int (MAJOR ≤ 20, MINOR and PATCH ≤ 99, N ≤ 9998).
     */
    val versionCode: Int?
        get() {
            if (major !in 0..20 || minor !in 0..99 || patch !in 0..99) return null
            if (dev != null && dev !in 0..9998) return null
            return major * 100_000_000 + minor * 1_000_000 + patch * 10_000 + (dev ?: 9999)
        }

    // A stable release sorts after every -dev.N of the same X.Y.Z.
    override fun compareTo(other: ReleaseVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }, { it.dev ?: Int.MAX_VALUE })

    override fun toString(): String = "$major.$minor.$patch" + (dev?.let { "-dev.$it" } ?: "")

    companion object {
        private val PATTERN = Regex("""v?(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?:-dev\.(\d{1,5}))?""")

        /** Null for anything that is not exactly one of the two tag shapes. */
        fun parse(text: String): ReleaseVersion? {
            val match = PATTERN.matchEntire(text.trim()) ?: return null
            val (major, minor, patch, dev) = match.destructured
            return ReleaseVersion(major.toInt(), minor.toInt(), patch.toInt(), dev.takeIf { it.isNotEmpty() }?.toInt())
        }
    }
}
