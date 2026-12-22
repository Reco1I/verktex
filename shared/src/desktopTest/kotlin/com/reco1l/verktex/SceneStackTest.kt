package com.reco1l.verktex

import com.reco1l.verktex.ui.Scene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneStackTest {

    private class RecordingScene(private val events: MutableList<String>, private val name: String) : Scene() {
        override fun onEnter() {
            events += "$name enter"
        }

        override fun onLeave() {
            events += "$name leave"
        }
    }

    @Test
    fun `Resetting the scenes leaves only the new one`() {
        val events = mutableListOf<String>()
        val splash = RecordingScene(events, "splash")
        val loading = RecordingScene(events, "loading")
        val menu = RecordingScene(events, "menu")

        Verktex.pushScene(splash)
        Verktex.pushScene(loading)
        events.clear()

        Verktex.resetScenes(menu)

        assertSame(menu, Verktex.scene)
        assertEquals(listOf("loading leave", "menu enter"), events)

        // The scenes it replaced can't be gone back to.
        assertSame(menu, Verktex.popScene())
        assertSame(Scene.EmptyScene, Verktex.scene)
    }

    @Test
    fun `A scene can show the one below it`() {
        val screen = Scene()
        val menu = object : Scene() {
            override val showsSceneBelow = true
        }
        val dialog = object : Scene() {
            override val showsSceneBelow = true
        }
        val covering = Scene()

        Verktex.resetScenes(screen)
        Verktex.pushScene(menu)
        Verktex.pushScene(dialog)
        assertTrue(Verktex.isShown(screen))
        assertTrue(Verktex.isShown(menu))
        assertSame(dialog, Verktex.scene)

        Verktex.pushScene(covering)
        assertFalse(Verktex.isShown(screen))
        assertFalse(Verktex.isShown(dialog))

        Verktex.resetScenes(Scene.EmptyScene)
    }
}
