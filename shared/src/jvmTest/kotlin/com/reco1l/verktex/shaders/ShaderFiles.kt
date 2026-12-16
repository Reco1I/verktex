package com.reco1l.verktex.shaders

import java.io.File

/**
 * Expands the imports of [shader], a file of [shaderDir], as [ShaderImports] does at runtime: its path
 * is `<shaderDir name>/<file name>` from the assets root, the parent of [shaderDir], so relative and
 * absolute imports resolve to the same files as the engine's.
 */
fun expandShaderImports(shaderDir: File, shader: File): ShaderImports.Expanded {
    val root = shaderDir.absoluteFile.parentFile
    val path = "${shaderDir.name}/${shader.name}"

    return ShaderImports.expand(shader.readText(), path) { importPath ->
        File(root, importPath).takeIf { it.isFile }?.readText()
    }
}
