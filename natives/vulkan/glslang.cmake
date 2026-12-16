# glslang, which compiles the shaders to SPIR-V at runtime (vk_shader_compiler.cpp), included by the
# CMakeLists of each platform. It's fetched at the tag GLSLANG_VERSION (gradle/libs.versions.toml) and
# built as static libraries without its optimizer, HLSL, tools or tests. GLSLANG_SOURCE_DIR can point to
# a checkout of it instead, to build offline.

set(CMAKE_POSITION_INDEPENDENT_CODE ON)
# Each function and its data in a section of their own, so the library links only what the compiler
# reaches of glslang (-Wl,--gc-sections, VERKTEX_GC_SECTIONS).
add_compile_options(-ffunction-sections -fdata-sections)
set(VERKTEX_GC_SECTIONS -Wl,--gc-sections)
set(BUILD_SHARED_LIBS OFF)
set(BUILD_EXTERNAL OFF)
set(ENABLE_OPT OFF)
set(ENABLE_HLSL OFF)
set(ENABLE_PCH OFF)
set(ENABLE_GLSLANG_BINARIES OFF)
set(GLSLANG_TESTS OFF)
set(GLSLANG_ENABLE_INSTALL OFF)

if (GLSLANG_SOURCE_DIR)
    add_subdirectory(${GLSLANG_SOURCE_DIR} ${CMAKE_CURRENT_BINARY_DIR}/glslang)
else ()
    if (NOT GLSLANG_VERSION)
        message(FATAL_ERROR "GLSLANG_VERSION isn't set, the build passes it from gradle/libs.versions.toml.")
    endif ()
    include(FetchContent)
    FetchContent_Declare(glslang
            GIT_REPOSITORY https://github.com/KhronosGroup/glslang.git
            GIT_TAG ${GLSLANG_VERSION}
            GIT_SHALLOW TRUE)
    FetchContent_MakeAvailable(glslang)
endif ()
