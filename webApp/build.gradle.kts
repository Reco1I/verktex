import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// Verktex's own web application, the browser of its UI tests alone, see docs/web-platform.md.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// The built-in shaders and fonts, served next to the page with the list WebAssets fetches them by.
val webAssets = tasks.register("webAssets") {
    val source = rootProject.layout.projectDirectory.dir("shared/assets")
    val output = layout.buildDirectory.dir("generated/webAssets")
    inputs.dir(source)
    outputs.dir(output)

    doLast {
        val root = output.get().asFile.resolve("assets")
        root.deleteRecursively()
        source.asFile.copyRecursively(root)
        val paths = root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
        root.resolve("assets.txt").writeText(paths.joinToString("\n", postfix = "\n"))
    }
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("webApp")
        browser {
            commonWebpackConfig {
                outputFileName = "webApp.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        getByName("wasmJsMain") {
            resources.srcDir(webAssets)

            dependencies {
                implementation(project(":shared"))
            }
        }
    }
}
