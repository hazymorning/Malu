package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.ha.EntityIdPattern
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Decides which entities the connection follows: those that running pages ask for, and until then those of the last run. */
class Following(follow: (Set<String>) -> Unit, private val scope: CoroutineScope) {
    private val pages = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    private val cachedIds = MutableStateFlow<Set<String>?>(null)

    init {
        scope.launch {
            combine(pages, cachedIds.filterNotNull()) { running, cached -> running.values.flatMapTo(HashSet(cached)) { it } }
                .distinctUntilChanged().collect(follow)
        }
    }

    /** Starts with the entities of the state cache, [ids], until the pages have asked for their own. */
    fun resume(ids: Set<String>) {
        if (!cachedIds.compareAndSet(null, ids.filterTo(HashSet()) { EntityIdPattern.matches(it) })) return
        releaseCachedIds(CACHED_LIMIT)
    }

    fun pageReady() = releaseCachedIds(CACHED_GRACE)

    private fun releaseCachedIds(after: Long) {
        scope.launch {
            delay(after)
            cachedIds.value = emptySet()
        }
    }

    fun pageUses(key: String, ids: Set<String>, replace: Boolean) {
        val valid = ids.asSequence().filter { EntityIdPattern.matches(it) }.take(MOST_PER_PAGE).toHashSet()
        pages.update { all ->
            val next = if (replace) valid else (all[key].orEmpty() + valid).take(MOST_PER_PAGE).toSet()
            if (next.isEmpty()) all - key else all + (key to next)
        }
    }

    private companion object {
        const val CACHED_GRACE = 5_000L
        const val CACHED_LIMIT = 30_000L
        const val MOST_PER_PAGE = 10_000
    }
}
