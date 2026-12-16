// Verktex builds on its own, and applications include it as a composite build, e.g. from a git
// submodule: includeBuild("verktex") substitutes com.reco1l.verktex:<module> with these projects.
// See docs/extraction.md.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// Downloads the JDKs the build asks for when the machine lacks them, e.g. the Java 17 the Android host
// tests run on.
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        // Libraries the Android platform uses that are published nowhere, see maven/README.md.
        maven { url = uri(rootDir.resolve("maven")) }
        google()
        mavenCentral()
    }
}

rootProject.name = "verktex"

// The engine, with a target per platform, shared by the applications.
include(":shared")

// The applications: the browsers of the engine's own UI tests on each platform.
include(":androidApp")
include(":desktopApp")
include(":webApp")

// The native code of each platform, built from the C++ sources in natives/.
include(":natives:android")
include(":natives:desktop")

// The shader translator, used by the Vulkan backend and by the build.
include(":shadertools")
