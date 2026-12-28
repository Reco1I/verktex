package com.reco1l.verktex.web.testing

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.settings.VerktexSettings
import com.reco1l.verktex.testing.SimulatedSafeArea
import com.reco1l.verktex.testing.UITestScene
import com.reco1l.verktex.testing.UITestSuite
import com.reco1l.verktex.web.WebGameHost

/**
 * A page to browse and try UI components in isolation, the counterpart of the desktop's
 * UITestApplication. The test opened first is the page's `test` query parameter (`?test=Verktex/Text`),
 * or the last one opened, which the browser keeps. `anti-aliasing` smooths edges (an `AntiAliasing`, e.g.
 * `?anti-aliasing=MSAA4x`).
 *
 * Projects extend it and return their suites from [createSuites].
 */
abstract class WebUITestApplication(canvasId: String = "verktex", assetsUrl: String = "assets") : WebGameHost(canvasId, assetsUrl) {

    init {
        // What's changed while trying components isn't kept, as on the other platforms.
        Settings.isReadOnly = true
    }

    /**
     * Creates the suites shown in the browser, once the engine is initialized.
     */
    abstract fun createSuites(): List<UITestSuite>

    override fun onPlatformAttached() {
        queryParameter("anti-aliasing")?.let { Settings[VerktexSettings.AntiAliasing] = it }
    }

    override fun onEngineInitialized() {}

    override fun onEngineStarted() {
        Settings[VerktexSettings.ShowPerformanceOverlay] = true

        val test = queryParameter("test") ?: storageGet(KEY_LAST_TEST)
        val safeArea = (queryParameter("safe-area") ?: storageGet(KEY_SAFE_AREA))?.let(SimulatedSafeArea::find) ?: SimulatedSafeArea.None

        Verktex.withTreeLock {
            Verktex.pushScene(UITestScene(
                suites = createSuites(),
                initialTest = test,
                onTestSelected = { id -> storageSet(KEY_LAST_TEST, id) },
                initialSafeArea = safeArea,
                onSafeAreaSelected = { storageSet(KEY_SAFE_AREA, it.name) },
            ))
        }
    }

    private companion object {
        const val KEY_LAST_TEST = "verktex.uitests.last_test"
        const val KEY_SAFE_AREA = "verktex.uitests.safe_area"
    }
}

private fun queryParameter(name: String): String? = js("new URLSearchParams(location.search).get(name)")

// Unavailable in some private windows, where nothing is remembered.
private fun storageGet(key: String): String? = js("{ try { return localStorage.getItem(key); } catch (e) { return null; } }")

private fun storageSet(key: String, value: String): Unit = js("{ try { localStorage.setItem(key, value); } catch (e) {} }")
