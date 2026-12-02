package com.reco1l.verktex.bindables

/**
 * A change of a [BindableList]: the items [added] at [index], or [removed] from it. A list cleared tells
 * every item removed from 0.
 */
class ListChangedEvent<T>(val index: Int, val added: List<T>, val removed: List<T>)

/**
 * A list others can follow: listeners are told of the items added and
 * removed ([bindCollectionChanged]). Listeners are called on the thread that changes the list.
 */
class BindableList<T> : AbstractList<T>() {

    private val items = mutableListOf<T>()

    private val listeners = mutableListOf<(ListChangedEvent<T>) -> Unit>()

    override val size: Int
        get() = items.size

    override fun get(index: Int): T = items[index]

    /**
     * Adds [item] at the end.
     */
    fun add(item: T) {
        items += item
        notify(ListChangedEvent(items.size - 1, listOf(item), emptyList()))
    }

    /**
     * Removes the item at [index].
     */
    fun removeAt(index: Int): T {
        val item = items.removeAt(index)
        notify(ListChangedEvent(index, emptyList(), listOf(item)))
        return item
    }

    /**
     * Removes every item.
     */
    fun clear() {
        if (items.isEmpty()) {
            return
        }

        val removed = items.toList()
        items.clear()
        notify(ListChangedEvent(0, emptyList(), removed))
    }

    /**
     * Calls [listener] with each change of the list, and right away with its items when [runOnceImmediately]
     * is true.
     *
     * @return What removes the listener.
     */
    fun bindCollectionChanged(runOnceImmediately: Boolean = false, listener: (ListChangedEvent<T>) -> Unit): () -> Unit {
        listeners += listener

        if (runOnceImmediately && items.isNotEmpty()) {
            listener(ListChangedEvent(0, items.toList(), emptyList()))
        }

        return { listeners -= listener }
    }

    /**
     * Removes every listener.
     */
    fun unbindEvents() {
        listeners.clear()
    }

    private fun notify(event: ListChangedEvent<T>) {
        for (listener in listeners.toList()) {
            listener(event)
        }
    }
}
