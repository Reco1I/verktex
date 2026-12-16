#pragma once

// Compiles the GLSL 450 GLSL450VulkanTranslator makes of a shader to SPIR-V, with glslang, at runtime.

#include <cstdint>
#include <string>
#include <vector>

namespace verktex {

enum class ShaderStage {
    Vertex,
    Fragment,
};

// Compiles source to SPIR-V for Vulkan 1.0 into spirv. Returns false with the compiler's log in error
// when it fails. Any thread can call it.
bool compileShader(const std::string &source, ShaderStage stage, std::vector<uint32_t> &spirv, std::string &error);

// The version of glslang, e.g. "16.6.0": SPIR-V compiled by another version may differ.
std::string compilerVersion();

} // namespace verktex
