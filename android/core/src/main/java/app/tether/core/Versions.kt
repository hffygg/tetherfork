package app.tether.core

/**
 * The version rules shared by both Android apps (their build scripts and tools/release.sh repeat [code]).
 *
 * Which version is newer comes from the version name ([order]), never from Android's versionCode: from 1.5.0 on every
 * release has the same versionCode ([PINNED_CODE]), so any release from 1.5.0 on installs over any other, an older one
 * too. Android refuses only a LOWER versionCode, so this is what lets a known-good APK go back on a phone over a newer
 * release that went wrong, without uninstalling (which would lose the pairing and every setting).
 */
object Versions {
    /** versionCode of 1.5.0, kept by every later release. */
    const val PINNED_CODE = 1_050_099L

    private val VERSION = Regex("""(\d{1,4})\.(\d{1,2})\.(\d{1,2})(?:-[A-Za-z]+\.?(\d+)?)?""")

    /**
     * The sort key of a version: major*1000000 + minor*10000 + patch*100 + 99, a pre-release (1.2.0-rc.3) taking its
     * number (03, at most 98) in place of 99 so it sorts before its release. Null when [version] is not one.
     */
    fun order(version: String): Long? = VERSION.matchEntire(version.trim().removePrefix("v"))?.let { m ->
        val (ma, mi, pa, pre) = m.destructured
        val tail = if (version.contains('-')) (pre.toLongOrNull() ?: 0L).coerceAtMost(98L) else 99L
        ma.toLong() * 1_000_000 + mi.toLong() * 10_000 + pa.toLong() * 100 + tail
    }

    /** Android's versionCode for [version]: its [order] up to 1.5.0, [PINNED_CODE] from then on. */
    fun code(version: String): Long? = order(version)?.coerceAtMost(PINNED_CODE)

    /** Whether [candidate] is a newer version than [installed] (an installed name that is no version: anything is). */
    fun newer(candidate: String, installed: String?): Boolean {
        val c = order(candidate) ?: return false
        return c > (installed?.let(::order) ?: 0L)
    }
}
