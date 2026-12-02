package com.reco1l.verktex.bindables

import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.container.Container
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BindableTest {

    private class TestComponent : Component() {
        override fun onDraw(renderer: Renderer) = Unit
    }

    @Test
    fun `Listeners are told each change, not a value set again`() {
        val bindable = Bindable(1)
        val changes = mutableListOf<Pair<Int, Int>>()
        bindable.bindValueChanged { changes += it.oldValue to it.newValue }

        bindable.value = 2
        bindable.value = 2
        bindable.value = 3

        assertEquals(listOf(1 to 2, 2 to 3), changes)
    }

    @Test
    fun `Running once immediately tells the current value`() {
        val bindable = Bindable("a")
        var told: String? = null
        bindable.bindValueChanged(runOnceImmediately = true) { told = it.newValue }

        assertEquals("a", told)
    }

    @Test
    fun `A removed listener is no longer told`() {
        val bindable = Bindable(0)
        var count = 0
        val remove = bindable.bindValueChanged { count++ }

        bindable.value = 1
        remove()
        bindable.value = 2

        assertEquals(1, count)
    }

    @Test
    fun `Bound bindables share their value both ways`() {
        val source = Bindable(5)
        val copy = source.getBoundCopy()
        assertEquals(5, copy.value)

        var told = 0
        copy.bindValueChanged { told = it.newValue }

        source.value = 7
        assertEquals(7, copy.value)
        assertEquals(7, told)

        copy.value = 9
        assertEquals(9, source.value)
    }

    @Test
    fun `An unbound copy no longer follows`() {
        val source = Bindable(0)
        val copy = source.getBoundCopy()

        copy.unbindAll()
        source.value = 3

        assertEquals(0, copy.value)
    }

    @Test(expected = IllegalStateException::class)
    fun `A disabled bindable can't be set`() {
        val bindable = Bindable(0)
        bindable.disabled = true
        bindable.value = 1
    }

    @Test
    fun `Numbers are kept within their range, bound copies included`() {
        val number = BindableFloat(0.5f, minValue = 0f, maxValue = 1f)
        val copy = number.getBoundCopy()

        number.value = 2f
        assertEquals(1f, number.value)
        assertEquals(1f, copy.value)

        copy.value = -1f
        assertEquals(0f, number.value)
    }

    @Test
    fun `Lists tell the items added and removed`() {
        val list = BindableList<String>()
        val events = mutableListOf<String>()
        list.bindCollectionChanged { e -> events += "+${e.added} -${e.removed} @${e.index}" }

        list.add("a")
        list.add("b")
        list.removeAt(0)
        list.clear()

        assertEquals(listOf("+[a] -[] @0", "+[b] -[] @1", "+[] -[a] @0", "+[] -[b] @0"), events)
        assertTrue(list.isEmpty())
    }

    @Test
    fun `A component's bindings are released as it's detached`() {
        val bindable = BindableInt(0)
        val parent = Container()
        val component = TestComponent()
        parent += component

        var told = -1
        component.bindings.bind(bindable) { told = it.newValue }
        assertEquals(0, told)

        bindable.value = 1
        assertEquals(1, told)

        parent -= component
        bindable.value = 2
        assertEquals(1, told)
    }
}
