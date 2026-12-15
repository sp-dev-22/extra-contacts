package com.spdev22.extracontacts.util

/**
 * Groups contacts that look like duplicates of one another.
 *
 * Number matching is country-code aware (see [PhoneUtils.matchKey]): an
 * Indian number and a US number sharing their last 10 digits are different
 * contacts. Name matching catches variants like "Rahul" vs "Rahul Kumar":
 * when one name's words are all contained in the other's, they are treated
 * as the same person.
 *
 * Generic on purpose: the same logic powers duplicate detection for the Extra
 * Contacts list and for the Device Contacts list, so the merge filter behaves
 * identically on both tabs.
 */
object DuplicateDetector {

    /** Full normalised number — delegates to [PhoneUtils.matchKey]. */
    fun normalizePhone(number: String?): String = PhoneUtils.matchKey(number)

    fun normalizeName(name: String?): String =
        (name ?: "").trim().replace(Regex("\\s+"), " ").lowercase()

    private fun nameTokens(name: String?): Set<String> =
        normalizeName(name).split(" ").filter { it.isNotEmpty() }.toSet()

    /**
     * True when the two names look like the same person: identical, or one
     * name's words are a subset of the other's ("Rahul" vs "Rahul Kumar").
     * Single-letter tokens never match on their own.
     */
    fun similarNames(a: String?, b: String?): Boolean {
        val ta = nameTokens(a)
        val tb = nameTokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return false
        if (ta == tb) return true
        val (small, big) = if (ta.size <= tb.size) ta to tb else tb to ta
        if (small.any { it.length < 2 }) return false
        return big.containsAll(small)
    }

    /** Groups items sharing a non-blank key; keeps only groups of two or more. */
    fun <T> group(items: List<T>, keyOf: (T) -> String): List<List<T>> =
        items.groupBy(keyOf)
            .filter { it.key.isNotBlank() && it.value.size > 1 }
            .values
            .sortedByDescending { it.size }
            .toList()

    /**
     * Groups items whose names are similar ([similarNames]). Items are first
     * bucketed by their first name word, so this stays fast even on a large
     * address book; inside a bucket, items join a group when they are similar
     * to any member already in it.
     */
    fun <T> groupByNameSimilarity(items: List<T>, nameOf: (T) -> String): List<List<T>> {
        val buckets = LinkedHashMap<String, MutableList<T>>()
        for (item in items) {
            val first = nameTokens(nameOf(item)).firstOrNull() ?: continue
            buckets.getOrPut(first) { ArrayList() }.add(item)
        }
        val out = ArrayList<List<T>>()
        for (bucket in buckets.values) {
            val groups = ArrayList<MutableList<T>>()
            for (item in bucket) {
                val target = groups.firstOrNull { g ->
                    g.any { similarNames(nameOf(it), nameOf(item)) }
                }
                if (target != null) target.add(item) else groups.add(mutableListOf(item))
            }
            out.addAll(groups.filter { it.size > 1 })
        }
        return out.sortedByDescending { it.size }
    }
}
