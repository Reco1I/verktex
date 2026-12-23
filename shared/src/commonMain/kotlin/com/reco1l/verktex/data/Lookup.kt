package com.reco1l.verktex.data

import kotlin.concurrent.Volatile

/**
 * A value looked up only when it may have changed, so it can be read every frame: [lookup] runs again once [revision]
 * isn't what it was the last time, e.g. a counter going up with each change of what the value depends on.
 *
 * @param revision Changes whenever [lookup] may return something else.
 * @param lookup Looks the value up.
 */
class Lookup<T>(private val revision: () -> Int, private val lookup: () -> T) {

    private class Result<T>(val revision: Int, val value: T)

    // Read while drawing as well as while updating.
    @Volatile
    private var result: Result<T>? = null

    /**
     * What was looked up last. The same instance is returned as long as it's equal.
     */
    val value: T
        get() {
            val current = result
            // Taken before the lookup: something changing meanwhile is looked up again the next time.
            val revision = revision()

            if (current != null && current.revision == revision) {
                return current.value
            }

            val found = lookup()
            val value = if (current != null && current.value == found) current.value else found

            result = Result(revision, value)
            return value
        }
}
