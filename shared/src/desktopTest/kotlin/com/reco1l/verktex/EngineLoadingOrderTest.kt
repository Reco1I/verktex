package com.reco1l.verktex

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The engine starts with its empty scene whichever is loaded first, a scene or the engine: a [com.reco1l.verktex.ui.Scene]
 * loads [Verktex] as it's made, while its empty scene, a scene too, isn't made yet.
 */
class EngineLoadingOrderTest {

    // Defines the engine's classes again, so they're loaded and initialized anew whatever the other tests loaded.
    private class IsolatingClassLoader(parent: ClassLoader) : ClassLoader(parent) {

        override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(getClassLoadingLock(name)) {
            if (!name.startsWith("com.reco1l.verktex.")) {
                return super.loadClass(name, resolve)
            }

            findLoadedClass(name) ?: run {
                val bytes = parent.getResourceAsStream(name.replace('.', '/') + ".class")?.use { it.readBytes() }
                    ?: return super.loadClass(name, resolve)
                defineClass(name, bytes, 0, bytes.size)
            }
        }
    }

    @Test
    fun aSceneLoadedFirstLeavesTheEmptySceneInTheStack() {
        val loader = IsolatingClassLoader(javaClass.classLoader)

        // Initializing the scene's class makes its empty scene, which loads the engine.
        val sceneClass = Class.forName("com.reco1l.verktex.ui.Scene", true, loader)
        val emptyScene = sceneClass.getField("EmptyScene").get(null)

        val engineClass = Class.forName("com.reco1l.verktex.Verktex", true, loader)
        val scene = engineClass.getMethod("getScene").invoke(null)

        assertNotNull(scene)
        assertSame(emptyScene, scene)
    }
}
