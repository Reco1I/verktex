// The runtime shader compiler of the Vulkan backend, see vk_shader_compiler.h. It does what glslc did
// at build time before (--target-env=vulkan1.0), without the optimizer: the built-in shaders are small.

#include "vk_shader_compiler.h"

#include <glslang/build_info.h>
#include <glslang/Public/ResourceLimits.h>
#include <glslang/Public/ShaderLang.h>
#include <SPIRV/GlslangToSpv.h>

#include <mutex>

namespace verktex {

namespace {

// glslang's process-wide state, made once and kept while the library is loaded.
std::once_flag initialized;

} // namespace

bool compileShader(const std::string &source, ShaderStage stage, std::vector<uint32_t> &spirv, std::string &error) {
    std::call_once(initialized, [] { glslang::InitializeProcess(); });

    EShLanguage language = stage == ShaderStage::Vertex ? EShLangVertex : EShLangFragment;
    auto messages = static_cast<EShMessages>(EShMsgSpvRules | EShMsgVulkanRules);

    glslang::TShader shader(language);
    const char *text = source.c_str();
    shader.setStrings(&text, 1);
    shader.setEnvInput(glslang::EShSourceGlsl, language, glslang::EShClientVulkan, 100);
    shader.setEnvClient(glslang::EShClientVulkan, glslang::EShTargetVulkan_1_0);
    shader.setEnvTarget(glslang::EShTargetSpv, glslang::EShTargetSpv_1_0);

    if (!shader.parse(GetDefaultResources(), 450, false, messages)) {
        error = shader.getInfoLog();
        return false;
    }

    glslang::TProgram program;
    program.addShader(&shader);

    if (!program.link(messages)) {
        error = program.getInfoLog();
        return false;
    }

    spirv.clear();
    glslang::GlslangToSpv(*program.getIntermediate(language), spirv);
    return true;
}

std::string compilerVersion() {
    return std::to_string(GLSLANG_VERSION_MAJOR) + "." + std::to_string(GLSLANG_VERSION_MINOR) + "." +
           std::to_string(GLSLANG_VERSION_PATCH) + GLSLANG_VERSION_FLAVOR;
}

} // namespace verktex
