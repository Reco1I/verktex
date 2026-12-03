package com.reco1l.verktex.ui.lifetime

/**
 * Follows which of its [LifetimeEntry]s are alive at the time it's updated with:
 * an update tells which entries became alive or dead since the last one
 * ([onEntryBecameAlive], [onEntryBecameDead]) and which bounds of their lifetimes the time crossed
 * ([onEntryCrossedBoundary]), whichever way the time moved, so seeking back brings entries back to life.
 *
 * Entries waiting to start are kept sorted by their start and those that ended by their end, so an update only looks
 * at the entries alive and those whose lifetime it reaches. Entries starting at the same time become alive in the
 * order they were added, and [aliveEntries] keeps that order.
 *
 * The callbacks may add and remove entries, and change lifetimes, which the next update follows.
 */
class LifetimeEntryManager<T : LifetimeEntry> {

    /**
     * Called as an entry becomes alive, in the order the entries were added when several start at once.
     */
    var onEntryBecameAlive: ((T) -> Unit)? = null

    /**
     * Called as an entry stops being alive, by the time or by being removed.
     */
    var onEntryBecameDead: ((T) -> Unit)? = null

    /**
     * Called as the time crosses a bound of the lifetime of an entry, in the order the time crossed them.
     */
    var onEntryCrossedBoundary: ((T, LifetimeBoundaryKind, LifetimeBoundaryCrossingDirection) -> Unit)? = null

    // Added and not updated since.
    private val newEntries = ArrayList<T>()

    // Starting after the time, sorted by their start, the next to start last.
    private val futureEntries = ArrayList<T>()

    // Ended by the time, sorted by their end, the last to end last.
    private val pastEntries = ArrayList<T>()

    // Alive, in the order they were added.
    private val activeEntries = ArrayList<T>()

    // What an update iterates over, as the callbacks can change the lists.
    private val buffer = ArrayList<T>()

    private var nextChildId = 0L

    /**
     * The entries alive at the time of the last update, in the order they were added.
     */
    val aliveEntries: List<T>
        get() = activeEntries

    /**
     * How many entries were added and not removed.
     */
    var entryCount = 0
        private set


    /**
     * Adds [entry], whose state is found on the next update.
     */
    fun addEntry(entry: T) {
        check(entry.manager == null) { "The entry was already added to a manager." }

        entry.manager = this
        entry.childId = nextChildId++
        entry.state = LifetimeEntryState.New
        newEntries += entry
        entryCount++
    }

    /**
     * Removes [entry], which dies first if it's alive.
     *
     * @return Whether it was one of this manager's.
     */
    fun removeEntry(entry: T): Boolean {
        if (entry.manager !== this) {
            return false
        }

        val wasAlive = entry.state == LifetimeEntryState.Current
        detach(entry)
        entryCount--

        if (wasAlive) {
            onEntryBecameDead?.invoke(entry)
        }
        return true
    }

    /**
     * Removes every entry, those alive dying first.
     */
    fun clearEntries() {
        buffer.clear()
        buffer.addAll(activeEntries)

        for (list in arrayOf(newEntries, futureEntries, pastEntries, activeEntries)) {
            for (i in list.indices) {
                val entry = list[i]
                entry.manager = null
                entry.state = LifetimeEntryState.New
            }
            list.clear()
        }
        entryCount = 0

        val callback = onEntryBecameDead
        if (callback != null) {
            for (i in buffer.indices) {
                callback(buffer[i])
            }
        }
        buffer.clear()
    }

    /**
     * Updates the entries to [time].
     *
     * @return Whether an entry became alive or dead.
     */
    fun update(time: Double) = update(time, time)

    /**
     * Updates the entries to the span from [startTime] to [endTime]: those whose lifetime meets it are alive.
     *
     * @return Whether an entry became alive or dead.
     */
    fun update(startTime: Double, endTime: Double): Boolean {
        var changed = false

        if (newEntries.isNotEmpty()) {
            buffer.clear()
            buffer.addAll(newEntries)
            newEntries.clear()

            for (i in buffer.indices) {
                val entry = buffer[i]
                if (entry.manager === this && entry.state == LifetimeEntryState.New) {
                    changed = updateEntry(entry, startTime, endTime) || changed
                }
            }
        }

        // Entries starting, as the time goes forward.
        while (futureEntries.isNotEmpty()) {
            val entry = futureEntries.last()
            if (entry.lifetimeStart > endTime) {
                break
            }

            futureEntries.removeAt(futureEntries.size - 1)
            changed = updateEntry(entry, startTime, endTime) || changed
        }

        // Entries that ended coming back, as the time goes backward.
        while (pastEntries.isNotEmpty()) {
            val entry = pastEntries.last()
            if (entry.lifetimeEnd <= startTime) {
                break
            }

            pastEntries.removeAt(pastEntries.size - 1)
            changed = updateEntry(entry, startTime, endTime) || changed
        }

        // Entries alive that ended or that didn't start yet.
        buffer.clear()
        buffer.addAll(activeEntries)

        for (i in buffer.indices) {
            val entry = buffer[i]
            if (entry.manager === this && entry.state == LifetimeEntryState.Current) {
                changed = updateEntry(entry, startTime, endTime) || changed
            }
        }
        buffer.clear()

        return changed
    }

    // Moves entry to the list of its new state, which it was taken out of when it's the future or the past one, and
    // tells of the change. Returns whether it became alive or dead.
    private fun updateEntry(entry: T, startTime: Double, endTime: Double): Boolean {
        val oldState = entry.state
        val newState = when {
            endTime < entry.lifetimeStart -> LifetimeEntryState.Future
            startTime >= entry.lifetimeEnd -> LifetimeEntryState.Past
            else -> LifetimeEntryState.Current
        }

        if (oldState == newState && oldState == LifetimeEntryState.Current) {
            return false
        }

        if (oldState == LifetimeEntryState.Current) {
            removeSorted(activeEntries, entry, ::compareByChildId)
        }

        entry.state = newState

        when (newState) {
            LifetimeEntryState.Future -> insertSorted(futureEntries, entry, ::compareFuture)
            LifetimeEntryState.Past -> insertSorted(pastEntries, entry, ::comparePast)
            LifetimeEntryState.Current -> insertSorted(activeEntries, entry, ::compareByChildId)
            LifetimeEntryState.New -> Unit
        }

        if (oldState == newState) {
            return false
        }

        if (oldState == LifetimeEntryState.Current) {
            onEntryBecameDead?.invoke(entry)
        } else if (newState == LifetimeEntryState.Current) {
            onEntryBecameAlive?.invoke(entry)
        }

        if (oldState != LifetimeEntryState.New) {
            notifyCrossings(entry, oldState, newState)
        }

        return oldState == LifetimeEntryState.Current || newState == LifetimeEntryState.Current
    }

    private fun notifyCrossings(entry: T, oldState: LifetimeEntryState, newState: LifetimeEntryState) {
        val callback = onEntryCrossedBoundary ?: return

        val forward = newState.ordinal > oldState.ordinal
        val direction = if (forward) LifetimeBoundaryCrossingDirection.Forward else LifetimeBoundaryCrossingDirection.Backward

        if (forward) {
            if (oldState == LifetimeEntryState.Future) {
                callback(entry, LifetimeBoundaryKind.Start, direction)
            }
            if (newState == LifetimeEntryState.Past) {
                callback(entry, LifetimeBoundaryKind.End, direction)
            }
        } else {
            if (oldState == LifetimeEntryState.Past) {
                callback(entry, LifetimeBoundaryKind.End, direction)
            }
            if (newState == LifetimeEntryState.Future) {
                callback(entry, LifetimeBoundaryKind.Start, direction)
            }
        }
    }

    // Changes the lifetime of one of the entries, keeping the sorted lists sorted.
    internal fun updateLifetime(entry: LifetimeEntry, start: Double, end: Double) {
        @Suppress("UNCHECKED_CAST")
        entry as T

        when (entry.state) {
            LifetimeEntryState.Future -> {
                removeSorted(futureEntries, entry, ::compareFuture)
                entry.setLifetimeDirectly(start, end)
                insertSorted(futureEntries, entry, ::compareFuture)
            }
            LifetimeEntryState.Past -> {
                removeSorted(pastEntries, entry, ::comparePast)
                entry.setLifetimeDirectly(start, end)
                insertSorted(pastEntries, entry, ::comparePast)
            }
            else -> entry.setLifetimeDirectly(start, end)
        }
    }

    private fun detach(entry: T) {
        when (entry.state) {
            LifetimeEntryState.New -> newEntries.remove(entry)
            LifetimeEntryState.Future -> removeSorted(futureEntries, entry, ::compareFuture)
            LifetimeEntryState.Past -> removeSorted(pastEntries, entry, ::comparePast)
            LifetimeEntryState.Current -> removeSorted(activeEntries, entry, ::compareByChildId)
        }

        entry.manager = null
        entry.state = LifetimeEntryState.New
    }

    private companion object {

        // The next to start last.
        fun compareFuture(a: LifetimeEntry, b: LifetimeEntry): Int {
            val c = b.lifetimeStart.compareTo(a.lifetimeStart)
            return if (c != 0) c else b.childId.compareTo(a.childId)
        }

        // The last to end last.
        fun comparePast(a: LifetimeEntry, b: LifetimeEntry): Int {
            val c = a.lifetimeEnd.compareTo(b.lifetimeEnd)
            return if (c != 0) c else a.childId.compareTo(b.childId)
        }

        fun compareByChildId(a: LifetimeEntry, b: LifetimeEntry) = a.childId.compareTo(b.childId)

        fun <T : LifetimeEntry> insertSorted(list: ArrayList<T>, entry: T, comparator: (LifetimeEntry, LifetimeEntry) -> Int) {
            // Most entries go last: added in order, starting in order.
            if (list.isEmpty() || comparator(list.last(), entry) <= 0) {
                list.add(entry)
                return
            }

            var low = 0
            var high = list.size
            while (low < high) {
                val mid = (low + high) ushr 1
                if (comparator(list[mid], entry) <= 0) low = mid + 1 else high = mid
            }
            list.add(low, entry)
        }

        fun <T : LifetimeEntry> removeSorted(list: ArrayList<T>, entry: T, comparator: (LifetimeEntry, LifetimeEntry) -> Int) {
            var low = 0
            var high = list.size - 1
            while (low <= high) {
                val mid = (low + high) ushr 1
                val c = comparator(list[mid], entry)
                when {
                    c < 0 -> low = mid + 1
                    c > 0 -> high = mid - 1
                    else -> {
                        list.removeAt(mid)
                        return
                    }
                }
            }
            // Not where its order puts it: its lifetime changed without the manager knowing.
            list.remove(entry)
        }
    }
}
