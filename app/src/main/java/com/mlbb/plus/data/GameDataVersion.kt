package com.mlbb.plus.data

/**
 * Patch and version helpers.
 *
 * Freshness is decided on the values the files really carry — the patch number inside
 * `version`, the `patchDate` of the catalogue and `meta.patch` of a guide — and never
 * on the `latest` flag alone. A file can claim `latest: true` and still describe an
 * older patch than the rest of the catalogue (the bundled roam guide does), so the
 * flag is never the answer on its own.
 */
object GameDataVersion {

    /** "2.2.23-tier-2026-12-03" -> "2.2.23". */
    fun bareVersion(version: String): String = version.trim().substringBefore('-').trim()

    /**
     * Compares two dotted versions.
     *
     * Negative when [left] is older, zero when both describe the same version and
     * positive when [left] is newer. A trailing letter counts as a later revision of
     * the same number, so "2.2.16a" is newer than "2.2.16" and older than "2.2.23".
     */
    fun compare(left: String, right: String): Int {
        val l = left.trim().split('.')
        val r = right.trim().split('.')
        val size = maxOf(l.size, r.size)
        for (index in 0 until size) {
            val compared = comparePart(l.getOrNull(index).orEmpty(), r.getOrNull(index).orEmpty())
            if (compared != 0) return compared
        }
        return 0
    }

    /** True when [candidate] describes a newer patch than [current]. */
    fun isNewer(candidate: String, current: String): Boolean =
        candidate.isNotBlank() && current.isNotBlank() && compare(candidate, current) > 0

    /** True when [candidate] describes the same patch as [current]. */
    fun isSame(candidate: String, current: String): Boolean =
        candidate.isNotBlank() && current.isNotBlank() && compare(candidate, current) == 0

    private fun comparePart(left: String, right: String): Int {
        val leftNumber = left.takeWhile { it.isDigit() }.toIntOrNull()
        val rightNumber = right.takeWhile { it.isDigit() }.toIntOrNull()
        if (leftNumber != null && rightNumber != null) {
            val byNumber = leftNumber.compareTo(rightNumber)
            if (byNumber != 0) return byNumber
        } else if (leftNumber != null) {
            return 1
        } else if (rightNumber != null) {
            return -1
        }
        // Same number on both sides: the suffix decides ("16" is older than "16a").
        return left.compareTo(right, ignoreCase = true)
    }
}
