package com.reco1l.verktex.ui.lifetime

/**
 * Something that lives over a span of time: it's alive from [lifetimeStart],
 * included, to [lifetimeEnd], excluded, on the time a [LifetimeEntryManager] it's added to is updated with. The
 * manager tells when it becomes alive or dead, which is when what shows it is made and taken out, see
 * [PooledContainerWithLifetime].
 *
 * Its lifetime can change at any time, including while it's alive: the manager follows it on its next update.
 */
open class LifetimeEntry {

    private var start = Double.NEGATIVE_INFINITY
    private var end = Double.POSITIVE_INFINITY

    /**
     * The time the entry becomes alive at, included.
     */
    var lifetimeStart: Double
        get() = start
        set(value) = setLifetime(value, end)

    /**
     * The time the entry is dead from, excluded from its lifetime.
     */
    var lifetimeEnd: Double
        get() = end
        set(value) = setLifetime(start, value)

    /**
     * Where the entry is relative to the time its manager was last updated with.
     */
    var state = LifetimeEntryState.New
        internal set

    // The manager it was added to, which keeps it sorted by its lifetime, and its order among the entries added there.
    internal var manager: LifetimeEntryManager<*>? = null
    internal var childId = 0L


    /**
     * Sets both bounds of the lifetime at once.
     */
    fun setLifetime(start: Double, end: Double) {
        if (start == this.start && end == this.end) {
            return
        }

        val manager = manager

        if (manager == null) {
            setLifetimeDirectly(start, end)
        } else {
            manager.updateLifetime(this, start, end)
        }
    }

    internal fun setLifetimeDirectly(start: Double, end: Double) {
        this.start = start
        this.end = end
    }
}

/**
 * Where a [LifetimeEntry] is relative to the time of its manager.
 */
enum class LifetimeEntryState {
    /**
     * Not added to a manager, or not updated since.
     */
    New,

    /**
     * Its lifetime starts after the time.
     */
    Future,

    /**
     * Alive: the time is in its lifetime.
     */
    Current,

    /**
     * Its lifetime ended by the time.
     */
    Past
}

/**
 * A bound of the lifetime of an entry, see [LifetimeEntryManager.onEntryCrossedBoundary].
 */
enum class LifetimeBoundaryKind { Start, End }

/**
 * The way the time crossed a bound of the lifetime of an entry.
 */
enum class LifetimeBoundaryCrossingDirection { Forward, Backward }
