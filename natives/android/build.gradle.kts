import java.util.Properties

// What the Android platform needs from the NDK, which the Kotlin Multiplatform Android plugin of
// :shared can't build: the native library of the Vulkan backend (see docs/vulkan-backend.md), the one
// of the Oboe audio backend (see docs/audio-backends.md), FFmpeg's prebuilt libraries (ffmpeg/), and the Vulkan validation layer of debug
// builds. The Vulkan library compiles the shaders to SPIR-V at runtime, with glslang. It has no code of its own, the androidMain of :shared depends on it.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.reco1l.verktex.natives"
    compileSdk {
        version = release(36) { minorApiLevel = 1 }
    }

    ndkVersion = "22.1.7171670"

    defaultConfig {
        minSdk = 24

        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_static"
                // Oboe is fetched at this tag and built from source, with the same static STL.
                arguments += "-DOBOE_VERSION=${libs.versions.oboe.get()}"
                // glslang, which compiles the shaders at runtime, likewise.
                arguments += "-DGLSLANG_VERSION=${libs.versions.glslang.get()}"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // FFmpeg's libraries, prebuilt for each ABI (see ffmpeg/README.md), for the videos ExoPlayer can't play.
    sourceSets.getByName("main").jniLibs.srcDir("ffmpeg")
}


// Debug builds can package the Vulkan validation layer, which the backend enables when it's present.
// The NDK's own (1.2.158) crashes in vkCreateInstance on recent Android versions, so a current build
// from https://github.com/KhronosGroup/Vulkan-ValidationLayers/releases (android-binaries-*.zip) is
// used instead: pass its extracted folder, with one folder per ABI, as -Pverktex.validationLayers=<dir>
// or set verktex.validationLayers in the local.properties of Verktex's root.
abstract class CopyValidationLayers : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val layersDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        files.sync {
            from(layersDirectory)
            include("**/libVkLayer_khronos_validation.so")
            into(outputDirectory)
        }
    }
}

val validationLayers: String? = providers.gradleProperty("verktex.validationLayers").orNull
    ?: rootProject.file("local.properties").takeIf { it.isFile }?.let { file ->
        Properties().apply { file.inputStream().use(::load) }.getProperty("verktex.validationLayers")
    }

if (validationLayers != null) {
    val copyValidationLayers = tasks.register<CopyValidationLayers>("copyValidationLayers") {
        layersDirectory.set(file(validationLayers))
        outputDirectory.set(layout.buildDirectory.dir("generated/validationLayers"))
    }

    androidComponents {
        onVariants(selector().withBuildType("debug")) { variant ->
            variant.sources.jniLibs?.addGeneratedSourceDirectory(copyValidationLayers, CopyValidationLayers::outputDirectory)
        }
    }
}
