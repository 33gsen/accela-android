package com.tachibanalabs.accela.util

/**
 * `1.6.0`, `v1.6.0`, `1.4.3-prerelease`: numbers compared left to right, missing parts count as 0,
 * and a pre-release sorts before the release it leads to. Build metadata (`+…`) is ignored.
 */
data class SemVer(val numbers: List<Int>, val preRelease: String? = null) : Comparable<SemVer> {

    override fun compareTo(other: SemVer): Int {
        for (i in 0 until maxOf(numbers.size, other.numbers.size)) {
            val diff = numbers.getOrElse(i) { 0 }.compareTo(other.numbers.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return when {
            preRelease == other.preRelease -> 0
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> preRelease.compareTo(other.preRelease)
        }
    }

    companion object {
        private val FORMAT = Regex("""^[vV]?(\d{1,6}(?:\.\d{1,6}){0,3})(?:-([0-9A-Za-z.\-]+))?(?:\+.*)?$""")

        fun parse(text: String?): SemVer? {
            val match = FORMAT.matchEntire(text?.trim().orEmpty()) ?: return null
            return SemVer(
                numbers = match.groupValues[1].split('.').map { it.toInt() },
                preRelease = match.groupValues[2].ifEmpty { null },
            )
        }
    }
}
