package com.fitzy.apexcleaner.net

/** One app asking for one website name, and how often the shield turned it away. */
data class AppDomainStat(val pkg: String, val domain: String, val blocked: Int, val last: Long)

/** Which app was blocked from which website. Memory only (nothing written to disk), capped, newest kept. */
class AppDnsLog(private val max: Int = 400) {
    private val map = HashMap<String, AppDomainStat>()

    @Synchronized fun recordBlocked(pkg: String, domain: String, now: Long) {
        val d = domain.lowercase()
        val k = "$pkg\t$d"
        map[k] = AppDomainStat(pkg, d, (map[k]?.blocked ?: 0) + 1, now)
        if (map.size > max) map.values.minByOrNull { it.last }?.let { map.remove("${it.pkg}\t${it.domain}") }
    }

    @Synchronized fun snapshot(): List<AppDomainStat> = map.values.toList()

    @Synchronized fun forget() = map.clear()

    companion object {
        /** Apps with the most recent block first; inside each app, newest name first. Search matches app name, package or website. */
        fun group(items: List<AppDomainStat>, query: String, labelOf: (String) -> String): List<Pair<String, List<AppDomainStat>>> {
            val q = query.trim().lowercase()
            return items.filter { q.isEmpty() || q in it.domain || q in it.pkg.lowercase() || q in labelOf(it.pkg).lowercase() }
                .groupBy { it.pkg }
                .map { (pkg, l) -> pkg to l.sortedByDescending { it.last } }
                .sortedByDescending { it.second.first().last }
        }
    }
}
