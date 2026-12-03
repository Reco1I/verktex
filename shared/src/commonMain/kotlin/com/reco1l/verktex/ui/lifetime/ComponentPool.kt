package com.reco1l.verktex.ui.lifetime

import com.reco1l.verktex.ui.container.Container

/**
 * A container that's used again and again rather than made for each use:
 * taken from a [ComponentPool] ([ComponentPool.get]) and given back once it's not needed anymore ([free]).
 *
 * What it shows for a use is set up in [prepareForUse] and taken down in [freeAfterUse], so nothing of a use is left
 * for the next one.
 */
abstract class PoolableContainer : Container() {

    /**
     * Whether the container is in use: taken from its pool and not freed since. One made without a pool is in use until
     * it's freed.
     */
    var isInUse = true
        private set

    // The pool it goes back to as it's freed.
    internal var pool: ComponentPool<*>? = null

    /**
     * Called as the container is taken from its pool.
     */
    protected open fun prepareForUse() {}

    /**
     * Called as the container is freed, before it goes back to its pool.
     */
    protected open fun freeAfterUse() {}

    /**
     * Ends this use of the container: it's taken out of its parent, takes down what it showed and goes back to its
     * pool, if it has one. Freeing it again does nothing.
     */
    fun free() {
        if (!isInUse) {
            return
        }

        isInUse = false
        removeSelf()
        freeAfterUse()
        pool?.giveBack(this)
    }

    internal fun setFree() {
        isInUse = false
    }

    internal fun take() {
        isInUse = true
        prepareForUse()
    }
}

/**
 * The [PoolableContainer]s of one kind: [get] gives one, made by [factory] when
 * none is left, and [PoolableContainer.free] gives it back. Made ahead of time with [prepare], so that none has to be
 * made while it would stall a frame.
 *
 * @param maximumSize The most containers kept: one given back beyond is dropped.
 */
class ComponentPool<T : PoolableContainer>(
    private val maximumSize: Int = Int.MAX_VALUE,
    private val factory: () -> T
) {

    private val available = ArrayDeque<T>()

    /**
     * How many containers are kept, ready for use.
     */
    val countAvailable: Int
        get() = available.size

    /**
     * How many containers were made since the pool was last prepared, as it had none left.
     */
    var misses = 0
        private set

    /**
     * How many containers the pool made.
     */
    var countConstructed = 0
        private set


    /**
     * Makes containers until [count] are ready for use.
     */
    fun prepare(count: Int) {
        misses = 0

        val target = minOf(count, maximumSize)
        while (available.size < target) {
            val container = create()
            container.setFree()
            available.addLast(container)
        }
    }

    /**
     * A container ready for use, made if none is left, set up by [setup] after its [PoolableContainer.prepareForUse].
     */
    fun get(setup: ((T) -> Unit)? = null): T {
        val container = available.removeLastOrNull() ?: create().also { misses++; it.setFree() }

        container.take()
        setup?.invoke(container)
        return container
    }

    internal fun giveBack(container: PoolableContainer) {
        @Suppress("UNCHECKED_CAST")
        if (available.size < maximumSize) {
            available.addLast(container as T)
        }
    }

    private fun create(): T {
        countConstructed++
        return factory().also { it.pool = this }
    }
}
