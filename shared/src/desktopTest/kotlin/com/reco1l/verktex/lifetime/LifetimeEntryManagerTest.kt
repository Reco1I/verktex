package com.reco1l.verktex.lifetime

import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.lifetime.ComponentPool
import com.reco1l.verktex.ui.lifetime.LifetimeEntry
import com.reco1l.verktex.ui.lifetime.LifetimeEntryManager
import com.reco1l.verktex.ui.lifetime.LifetimeEntryState
import com.reco1l.verktex.ui.lifetime.PoolableContainerWithLifetime
import com.reco1l.verktex.ui.lifetime.PooledContainerWithLifetime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LifetimeEntryManagerTest {

    private class Entry(val name: String, start: Double, end: Double) : LifetimeEntry() {
        init {
            setLifetime(start, end)
        }

        override fun toString() = name
    }

    private val events = mutableListOf<String>()

    private val manager = LifetimeEntryManager<Entry>().apply {
        onEntryBecameAlive = { events += "+$it" }
        onEntryBecameDead = { events += "-$it" }
        onEntryCrossedBoundary = { entry, kind, direction -> events += "$entry $kind $direction" }
    }

    private fun take() = events.toList().also { events.clear() }

    @Test
    fun entriesLiveFromTheirStartToBeforeTheirEnd() {
        val a = Entry("a", 1.0, 2.0)
        manager.addEntry(a)

        manager.update(0.0)
        assertEquals(LifetimeEntryState.Future, a.state)
        assertEquals(emptyList<String>(), take())

        assertTrue(manager.update(1.0))
        assertEquals(LifetimeEntryState.Current, a.state)
        assertEquals(listOf("+a", "a Start Forward"), take())

        assertFalse(manager.update(1.5))
        assertEquals(emptyList<String>(), take())

        assertTrue(manager.update(2.0))
        assertEquals(LifetimeEntryState.Past, a.state)
        assertEquals(listOf("-a", "a End Forward"), take())
    }

    @Test
    fun entriesComeBackAsTheTimeGoesBackward() {
        val a = Entry("a", 1.0, 2.0)
        manager.addEntry(a)
        manager.update(3.0)
        assertEquals(LifetimeEntryState.Past, a.state)
        take()

        manager.update(1.5)
        assertEquals(listOf("+a", "a End Backward"), take())

        manager.update(0.0)
        assertEquals(listOf("-a", "a Start Backward"), take())
    }

    @Test
    fun jumpingOverALifetimeCrossesBothBounds() {
        val a = Entry("a", 1.0, 2.0)
        manager.addEntry(a)
        manager.update(0.0)

        manager.update(5.0)
        assertEquals(listOf("a Start Forward", "a End Forward"), take())

        manager.update(0.0)
        assertEquals(listOf("a End Backward", "a Start Backward"), take())
    }

    @Test
    fun entriesStartingTogetherLiveInTheOrderTheyWereAdded() {
        val entries = listOf("c", "a", "b").map { Entry(it, 1.0, 2.0) }
        entries.forEach(manager::addEntry)
        manager.update(0.0)

        manager.update(1.0)
        assertEquals(listOf("+c", "+a", "+b"), take().filter { it.startsWith("+") })
        assertEquals(entries, manager.aliveEntries)
    }

    @Test
    fun aLifetimeChangedWhileWaitingIsFollowed() {
        val a = Entry("a", 5.0, 6.0)
        val b = Entry("b", 3.0, 4.0)
        manager.addEntry(a)
        manager.addEntry(b)
        manager.update(0.0)

        a.lifetimeStart = 1.0
        manager.update(1.0)
        assertEquals(listOf(a), manager.aliveEntries)

        // Alive until the end is known, as a hit object until it's judged.
        a.lifetimeEnd = Double.POSITIVE_INFINITY
        manager.update(10.0)
        assertEquals(listOf(a), manager.aliveEntries)

        a.lifetimeEnd = 10.0
        manager.update(10.0)
        assertEquals(emptyList<Entry>(), manager.aliveEntries)
        assertEquals(LifetimeEntryState.Past, b.state)
    }

    @Test
    fun removingAnAliveEntryKillsIt() {
        val a = Entry("a", 0.0, 2.0)
        val b = Entry("b", 0.0, 2.0)
        manager.addEntry(a)
        manager.addEntry(b)
        manager.update(1.0)
        take()

        assertTrue(manager.removeEntry(a))
        assertFalse(manager.removeEntry(a))
        assertEquals(listOf("-a"), take())

        manager.clearEntries()
        assertEquals(listOf("-b"), take())
        assertEquals(0, manager.entryCount)
        assertEquals(LifetimeEntryState.New, b.state)

        // It can be added again.
        manager.addEntry(b)
        manager.update(1.0)
        assertEquals(listOf("+b"), take())
    }

    @Test
    fun callbacksCanRemoveEntries() {
        val a = Entry("a", 0.0, 1.0)
        val b = Entry("b", 0.0, 1.0)
        manager.addEntry(a)
        manager.addEntry(b)
        manager.onEntryBecameAlive = { if (it === a) manager.removeEntry(b) }
        manager.update(0.5)

        assertEquals(listOf(a), manager.aliveEntries)
        assertEquals(1, manager.entryCount)
    }

    // A component pool, and a container of components showing entries while they're alive.

    private class Piece : PoolableContainerWithLifetime<Entry>() {
        val applied = mutableListOf<String>()
        override fun onApply(entry: Entry) { applied += "apply ${entry.name}" }
        override fun onFree(entry: Entry) { applied += "free ${entry.name}" }
    }

    private class Pieces(val pool: ComponentPool<Piece>) : PooledContainerWithLifetime<Entry, Piece>() {
        init { updatesWithClock = false }
        override fun getComponent(entry: Entry) = pool.get { it.apply(entry) }
    }

    @Test
    fun poolsMakeComponentsOnlyWhenNoneIsLeft() {
        val pool = ComponentPool { Piece() }
        pool.prepare(2)
        assertEquals(2, pool.countConstructed)

        val first = pool.get()
        assertTrue(first.isInUse)
        pool.get()
        assertEquals(0, pool.misses)

        pool.get()
        assertEquals(1, pool.misses)
        assertEquals(3, pool.countConstructed)

        first.free()
        assertFalse(first.isInUse)
        assertEquals(1, pool.countAvailable)
        first.free()
        assertEquals(1, pool.countAvailable)
        assertSame(first, pool.get())
    }

    @Test
    fun componentsShowEntriesWhileTheyLiveAndAreReused() {
        val pool = ComponentPool { Piece() }
        val container = Pieces(pool)
        val a = Entry("a", 0.0, 1.0)
        val b = Entry("b", 2.0, 3.0)
        container.addEntry(a)
        container.addEntry(b)

        container.updateLifetimes(0.5)
        val piece = container.componentOf(a)!!
        assertSame(container, piece.parent)
        assertSame(a, piece.entry)

        container.updateLifetimes(1.5)
        assertNull(piece.parent)
        assertNull(piece.entry)
        assertNull(container.componentOf(a))

        // b is shown by the piece a freed.
        container.updateLifetimes(2.5)
        assertSame(piece, container.componentOf(b))
        assertEquals(listOf("apply a", "free a", "apply b"), piece.applied)
        assertEquals(1, pool.countConstructed)

        // Seeking back shows a again, and b dies.
        container.updateLifetimes(0.5)
        assertSame(a, container.componentOf(a)!!.entry)
        assertNull(container.componentOf(b))
        assertEquals(1, container.childCount)

        container.clearEntries()
        assertEquals(0, container.childCount)
    }

    @Test
    fun aContainerShowsWhatItWasAddedTo() {
        val parent = Container()
        val pool = ComponentPool { Piece() }
        val piece = pool.get()
        parent += piece
        piece.free()
        assertEquals(0, parent.childCount)
    }
}
