package com.reco1l.verktex.ui.lifetime

import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container

/**
 * A [PoolableContainer] that shows a [LifetimeEntry]: it's
 * applied to an entry ([apply]), sets itself up from it in [onApply] and takes that down in [onFree], as it's freed or
 * applied to another entry. What a use leaves behind belongs on the entry, so a container used again never carries
 * anything of its last one.
 */
abstract class PoolableContainerWithLifetime<E : LifetimeEntry> : PoolableContainer() {

    /**
     * The entry the container shows, null while it's free.
     */
    var entry: E? = null
        private set

    /**
     * Shows [entry], freeing the entry shown before.
     */
    fun apply(entry: E) {
        this.entry?.let { onFree(it) }

        this.entry = entry
        onApply(entry)
    }

    /**
     * Sets the container up from [entry].
     */
    protected open fun onApply(entry: E) {}

    /**
     * Takes down what the container showed of [entry].
     */
    protected open fun onFree(entry: E) {}

    override fun freeAfterUse() {
        super.freeAfterUse()

        val entry = entry ?: return
        this.entry = null
        onFree(entry)
    }
}

/**
 * A container of the components showing its [LifetimeEntry]s while they're alive:
 * a component is obtained for an entry as it becomes alive ([getComponent],
 * usually from a [ComponentPool]) and added ([addComponent]), and taken out and freed as it dies ([removeComponent]).
 *
 * The lifetimes follow the time of the container's clock ([timing]) each update, or, without [updatesWithClock],
 * the time given to [updateLifetimes].
 */
abstract class PooledContainerWithLifetime<E : LifetimeEntry, C : PoolableContainerWithLifetime<E>> : Container() {

    private val manager = LifetimeEntryManager<E>()

    private val components = HashMap<E, C>()

    /**
     * Whether the lifetimes follow the time of the container's clock each update; otherwise only [updateLifetimes]
     * updates them.
     */
    var updatesWithClock = true

    /**
     * The entries alive, in the order they were added.
     */
    val aliveEntries: List<E>
        get() = manager.aliveEntries

    /**
     * How many entries were added and not removed.
     */
    val entryCount: Int
        get() = manager.entryCount

    init {
        manager.onEntryBecameAlive = ::entryBecameAlive
        manager.onEntryBecameDead = ::entryBecameDead
        manager.onEntryCrossedBoundary = ::onEntryCrossedBoundary
    }

    /**
     * Adds [entry], shown while it's alive.
     */
    fun addEntry(entry: E) = manager.addEntry(entry)

    /**
     * Removes [entry], whose component is freed if it's alive.
     */
    fun removeEntry(entry: E) = manager.removeEntry(entry)

    /**
     * Removes every entry, freeing the components of those alive.
     */
    fun clearEntries() = manager.clearEntries()

    /**
     * The component showing [entry] while it's alive, null otherwise.
     */
    fun componentOf(entry: E): C? = components[entry]

    /**
     * Updates the lifetimes to [time].
     *
     * @return Whether an entry became alive or dead.
     */
    fun updateLifetimes(time: Double) = manager.update(time)

    /**
     * The component showing [entry], applied to it, as it becomes alive.
     */
    protected abstract fun getComponent(entry: E): C

    /**
     * Adds the component of [entry] as it becomes alive, as the last child by default.
     */
    protected open fun addComponent(entry: E, component: C) {
        this += component
    }

    /**
     * Takes out the component of [entry] as it dies, and frees it.
     */
    protected open fun removeComponent(entry: E, component: C) {
        component.free()
    }

    /**
     * Called as the time crosses a bound of the lifetime of [entry].
     */
    protected open fun onEntryCrossedBoundary(entry: E, kind: LifetimeBoundaryKind, direction: LifetimeBoundaryCrossingDirection) {}

    private fun entryBecameAlive(entry: E) {
        val component = getComponent(entry)
        components[entry] = component
        addComponent(entry, component)
    }

    private fun entryBecameDead(entry: E) {
        val component = components.remove(entry) ?: return
        removeComponent(entry, component)
    }

    override fun onUpdate(clock: FrameClock) {
        if (updatesWithClock) {
            manager.update(timing.time.toDouble())
        }
        super.onUpdate(clock)
    }
}
