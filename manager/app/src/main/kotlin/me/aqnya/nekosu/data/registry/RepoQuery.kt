package me.aqnya.nekosu.data.registry

import java.text.Collator
import java.util.Locale

enum class RepoSort {
    UPDATED,
    NAME,
    STARS,
    ;

    fun sort(modules: List<RepoModule>): List<RepoModule> =
        when (this) {
            UPDATED -> {
                modules.sortedByDescending { it.releaseEpochMillis }
            }

            NAME -> {
                val collator = Collator.getInstance(Locale.CHINA)
                modules.sortedWith { a, b -> collator.compare(a.name, b.name) }
            }

            STARS -> {
                modules.sortedWith(
                    compareByDescending<RepoModule> { it.stars ?: -1 }
                        .thenByDescending { it.releaseEpochMillis },
                )
            }
        }
}

/** Filters and orders registry modules for the repository browser. */
fun filterRepoModules(
    catalog: RepoCatalog?,
    query: String,
    sort: RepoSort,
): List<RepoModule> {
    val all = catalog?.modules.orEmpty()
    val filtered = if (query.isBlank()) all else all.filter { it.matches(query.trim()) }
    return sort.sort(filtered)
}
