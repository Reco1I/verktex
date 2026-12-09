package com.reco1l.verktex.ui

import com.reco1l.verktex.ui.container.Container
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusManagerTest {

    private val root = Container()
    private val manager = FocusManager { it === root }
    private val events = mutableListOf<String>()

    private inner class Field(private val name: String) : Container(), IFocusable {
        var focusable = true
        var focusedOnLoss: IFocusable? = null
        var onLost: (() -> Unit)? = null

        override val canFocus get() = focusable

        override fun onFocusGained(reason: FocusReason) {
            events += "$name gained"
        }

        override fun onFocusLost() {
            focusedOnLoss = manager.focused
            events += "$name lost"
            onLost?.invoke()
        }
    }

    private fun field(name: String, parent: Container = root) = Field(name).also { parent += it }

    @Test
    fun `A component losing the focus no longer holds it`() {
        val a = field("a")
        manager.requestFocus(a, FocusReason.Pointer)

        manager.clearFocus()

        assertNull(a.focusedOnLoss)
        assertNull(manager.focused)
    }

    @Test
    fun `Moving the focus tells the previous component and then the next once each`() {
        val a = field("a")
        val b = field("b")
        manager.requestFocus(a, FocusReason.Pointer)
        events.clear()

        assertTrue(manager.requestFocus(b, FocusReason.Pointer))
        assertTrue(manager.requestFocus(b, FocusReason.Pointer))

        assertEquals(listOf("a lost", "b gained"), events)
        assertSame(b, a.focusedOnLoss)
        assertSame(b, manager.focused)
    }

    @Test
    fun `A component that can't be focused doesn't take the focus`() {
        val a = field("a").apply { focusable = false }

        assertFalse(manager.requestFocus(a, FocusReason.Programmatic))
        assertNull(manager.focused)
    }

    @Test
    fun `Moving the focus while losing it wins`() {
        val a = field("a")
        val b = field("b")
        val c = field("c")
        manager.requestFocus(a, FocusReason.Pointer)
        a.onLost = { manager.requestFocus(c, FocusReason.Programmatic) }

        manager.requestFocus(b, FocusReason.Pointer)

        assertSame(c, manager.focused)
        assertFalse(events.contains("b gained"))
    }

    @Test
    fun `Detaching an ancestor of the focused component takes its focus away`() {
        val dialog = Container().also { root += it }
        val a = field("a", dialog)
        manager.requestFocus(a, FocusReason.Pointer)

        manager.validate()
        assertSame(a, manager.focused)

        root -= dialog
        manager.validate()

        assertNull(manager.focused)
        assertTrue(events.contains("a lost"))
    }

    @Test
    fun `Hiding the focused component or an ancestor takes its focus away`() {
        val dialog = Container().also { root += it }
        val a = field("a", dialog)
        manager.requestFocus(a, FocusReason.Pointer)

        dialog.isVisible = false
        manager.validate()

        assertNull(manager.focused)
    }

    @Test
    fun `A component that stops being focusable loses the focus`() {
        val a = field("a")
        manager.requestFocus(a, FocusReason.Pointer)

        a.focusable = false
        manager.validate()

        assertNull(manager.focused)
    }

    @Test
    fun `A press outside of the focused component takes its focus away`() {
        val a = field("a")
        manager.requestFocus(a, FocusReason.Pointer)

        // The field has no size, every point is outside of it.
        manager.beforePointerDown(500f, 500f)
        manager.afterPointerDown()

        assertNull(manager.focused)
    }

    @Test
    fun `A press on another focusable component keeps the focus until it's released`() {
        val a = field("a")
        val b = field("b")
        manager.requestFocus(a, FocusReason.Pointer)

        manager.beforePointerDown(500f, 500f)
        manager.onFocusablePressed(b)
        manager.afterPointerDown()
        assertSame(a, manager.focused)

        // Released on it.
        manager.requestFocus(b, FocusReason.Pointer)
        assertSame(b, manager.focused)
    }

    @Test
    fun `A press on another focusable component that ends without focusing it takes the focus away`() {
        val a = field("a")
        val b = field("b")
        manager.requestFocus(a, FocusReason.Pointer)

        manager.beforePointerDown(500f, 500f)
        manager.onFocusablePressed(b)
        manager.afterPointerDown()
        manager.onFocusablePressEnded(b)

        assertNull(manager.focused)
    }
}
