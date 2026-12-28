package com.reco1l.verktex.desktop.testing

import com.reco1l.verktex.graphics.AntiAliasing
import com.reco1l.verktex.testing.SimulatedSafeArea
import com.reco1l.verktex.testing.VerktexUITests
import java.io.File
import kotlin.system.exitProcess

/**
 * Runs Verktex's own UI tests on desktop:
 *
 * ```
 * ./gradlew :desktopApp:run --args="--test 'Verktex/<test>' --screenshot build/test.png"
 * ```
 *
 * `--test` opens a test first (`suite/test` or the test name), `--screenshot` saves a frame after a
 * moment and exits, `--vsync` caps the frame rate to the display's refresh rate, `--backend` opens with
 * a graphics backend (e.g. `Vulkan`), `--safe-area` simulates a phone's safe area (a
 * `SimulatedSafeArea`, e.g. `CutoutLeft`), `--anti-aliasing` smooths edges (an `AntiAliasing`, e.g. `MSAA4x`), and `--run` runs the test's steps in sequence once it's shown,
 * printing their log, and exits once they ran (after the screenshot, if one is asked); `--rate 4` plays them four
 * times faster.
 */
fun main(args: Array<String>) {
    var test: String? = null
    var screenshot: File? = null
    var vsync = false
    var backend: String? = null
    var safeArea: SimulatedSafeArea? = null
    var runsSteps = false
    var rate = 1f
    var antiAliasing: AntiAliasing? = null

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--test" -> test = args.getOrNull(++i)
            "--screenshot" -> screenshot = args.getOrNull(++i)?.let(::File)
            "--vsync" -> vsync = true
            "--backend" -> backend = args.getOrNull(++i)
            "--safe-area" -> safeArea = UITestApplication.parseSafeArea(args.getOrNull(++i))
            "--run" -> runsSteps = true
            "--rate" -> rate = UITestApplication.parseRate(args.getOrNull(++i))
            "--anti-aliasing" -> antiAliasing = UITestApplication.parseAntiAliasing(args.getOrNull(++i))
            else -> {
                System.err.println("Unknown argument: ${args[i]}. Usage: [--test <suite/test>] [--screenshot <file.png>] [--vsync] [--backend <name>] [--safe-area <name>] [--anti-aliasing <name>] [--run [--rate <x>]]")
                exitProcess(2)
            }
        }
        i++
    }

    object : UITestApplication(test, screenshot, vsync, backend = backend, safeArea = safeArea, runsSteps = runsSteps, rate = rate, antiAliasing = antiAliasing) {
        override fun createSuites() = listOf(VerktexUITests)
    }.run()
}
