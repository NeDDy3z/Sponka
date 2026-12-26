package com.neddy.nnotes.core.tabs

/** How much of the heap the tabs set aside off screen may hold before the least recent are unloaded. */
object TabBudget {
    /** What a user may set it to instead, in MB: from [MIN_MB] in steps of [STEP_MB], up to [maxMb]. */
    const val MIN_MB = 32
    const val STEP_MB = 32

    /** The most tabs a window keeps open; opening one more closes the least recently used. */
    const val MAX_TABS = 20

    /** An automatic budget: a quarter of the heap the app may grow to, [maxHeap] bytes. */
    fun automatic(maxHeap: Long): Long = maxHeap / 4

    /** The most a user may set on a heap of [maxHeap] bytes: half of it, a whole step, never under [MIN_MB]. */
    fun maxMb(maxHeap: Long): Int {
        val half = (maxHeap / 2 shr 20).toInt().coerceAtLeast(MIN_MB)
        return MIN_MB + (half - MIN_MB) / STEP_MB * STEP_MB
    }

    /** Which of the tabs off screen to unload so the rest fit [budget]: [lru] least recently used first, each with its [bytes]. */
    fun <T> unload(lru: List<T>, bytes: (T) -> Long, budget: Long): List<T> {
        var total = lru.sumOf(bytes)
        return lru.takeWhile { id -> (total > budget).also { if (it) total -= bytes(id) } }
    }
}
