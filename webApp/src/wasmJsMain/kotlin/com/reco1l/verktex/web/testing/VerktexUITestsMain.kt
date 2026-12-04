package com.reco1l.verktex.web.testing

import com.reco1l.verktex.testing.VerktexUITests

/**
 * Runs Verktex's own UI tests in a browser:
 *
 * ```
 * ./gradlew :webApp:wasmJsBrowserDevelopmentRun
 * ```
 *
 * The page's `test` parameter opens a test first (`?test=Verktex/Text`), `safe-area` simulates a phone's
 * safe area (a `SimulatedSafeArea`, e.g. `?safe-area=CutoutLeft`).
 */
fun main() {
    object : WebUITestApplication() {
        override fun createSuites() = listOf(VerktexUITests)
    }.run()
}
