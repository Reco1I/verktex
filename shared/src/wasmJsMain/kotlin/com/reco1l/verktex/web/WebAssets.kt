package com.reco1l.verktex.web

import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Uint8Array

/**
 * The internal assets (the engine's shaders and fonts, the application's own), fetched from the server
 * when the page starts, as the engine reads them synchronously. They're listed in `assets.txt`, one
 * path per line, which the build writes next to them.
 */
object WebAssets {

    private val files = HashMap<String, ByteArray>()
    private val folders = HashMap<String, MutableSet<String>>()


    /**
     * Fetches every asset under [baseUrl] listed in its `assets.txt`, then calls [onLoaded], or
     * [onFailed] when one of them couldn't be fetched.
     */
    fun load(baseUrl: String, onLoaded: () -> Unit, onFailed: (String) -> Unit) {
        val base = baseUrl.trimEnd('/')
        fetchText("$base/assets.txt", onFailed) { manifest ->
            val paths = manifest.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
            if (paths.isEmpty()) {
                onLoaded()
                return@fetchText
            }

            var remaining = paths.size
            var failed = false
            for (path in paths) {
                fetchBytes("$base/$path", { error ->
                    if (!failed) {
                        failed = true
                        onFailed("$path: $error")
                    }
                }) { bytes ->
                    add(path, bytes)
                    if (--remaining == 0 && !failed) onLoaded()
                }
            }
        }
    }

    /**
     * Adds an asset at [path], e.g. one made in code.
     */
    fun add(path: String, bytes: ByteArray) {
        val normalized = normalize(path)
        files[normalized] = bytes

        // Every folder above it lists the next part of its path.
        var child = normalized
        while (true) {
            val slash = child.lastIndexOf('/')
            val parent = if (slash < 0) "" else child.substring(0, slash)
            folders.getOrPut(parent) { linkedSetOf() } += child.substring(slash + 1)
            if (slash < 0) break
            child = parent
        }
    }

    fun read(path: String): ByteArray? = files[normalize(path)]

    fun exists(path: String): Boolean = normalize(path).let { it in files || it in folders }

    fun list(path: String): List<String>? = folders[normalize(path)]?.toList()


    private fun normalize(path: String) = path.trim('/')
}


private fun fetchText(url: String, onFailed: (String) -> Unit, onFetched: (String) -> Unit) =
    fetchJs(url, asText = true, onText = { onFetched(it.toString()) }, onBytes = {}, onFailed = { onFailed(it.toString()) })

private fun fetchBytes(url: String, onFailed: (String) -> Unit, onFetched: (ByteArray) -> Unit) =
    fetchJs(url, asText = false, onText = {}, onBytes = { onFetched(Uint8Array(it).toByteArray()) }, onFailed = { onFailed(it.toString()) })

private fun fetchJs(url: String, asText: Boolean, onText: (JsString) -> Unit, onBytes: (ArrayBuffer) -> Unit, onFailed: (JsString) -> Unit): Unit = js("""{
    fetch(url).then(response => {
        if (!response.ok) throw new Error(response.status + ' ' + response.statusText);
        return asText ? response.text().then(onText) : response.arrayBuffer().then(onBytes);
    }).catch(error => onFailed(String(error)));
}""")
