@file:OptIn(UnsafeWasmMemoryApi::class)

package com.reco1l.verktex.web

import kotlin.wasm.unsafe.Pointer
import kotlin.wasm.unsafe.UnsafeWasmMemoryApi
import kotlin.wasm.unsafe.withScopedMemoryAllocator
import org.khronos.webgl.Uint8Array

/*
 * Kotlin's arrays live in the garbage collected heap of WebAssembly, which JavaScript can't see. To hand
 * many values to a browser API (vertex data, pixels) at once, they're copied into the module's linear
 * memory, which JavaScript views as an ArrayBuffer, instead of being passed one call per value.
 */

/**
 * Calls [block] with the address in linear memory of a copy of the first [count] values of [words],
 * valid only during the call.
 */
internal inline fun <T> withIntsInMemory(words: IntArray, count: Int, block: (address: Int) -> T): T =
    withScopedMemoryAllocator { allocator ->
        val pointer = allocator.allocate(count * 4)
        var address = pointer
        for (i in 0 until count) {
            address.storeInt(words[i])
            address += 4
        }
        block(pointer.address.toInt())
    }

/**
 * Calls [block] with the address in linear memory of a copy of [bytes] from [offset], [length] of
 * them, valid only during the call.
 */
internal inline fun <T> withBytesInMemory(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size, block: (address: Int) -> T): T =
    withScopedMemoryAllocator { allocator ->
        val pointer = allocator.allocate(length.coerceAtLeast(1))
        writeBytes(pointer, bytes, offset, length)
        block(pointer.address.toInt())
    }

@PublishedApi
internal fun writeBytes(pointer: Pointer, bytes: ByteArray, offset: Int, length: Int) {
    var address = pointer
    var i = offset
    val end = offset + length
    // Whole ints first, a quarter of the stores.
    while (i + 4 <= end) {
        val word = (bytes[i].toInt() and 0xFF) or
            ((bytes[i + 1].toInt() and 0xFF) shl 8) or
            ((bytes[i + 2].toInt() and 0xFF) shl 16) or
            ((bytes[i + 3].toInt() and 0xFF) shl 24)
        address.storeInt(word)
        address += 4
        i += 4
    }
    while (i < end) {
        address.storeByte(bytes[i])
        address += 1
        i++
    }
}

/**
 * A JavaScript copy of [bytes] from [offset], [length] of them.
 */
fun ByteArray.toUint8Array(offset: Int = 0, length: Int = size - offset): Uint8Array =
    withBytesInMemory(this, offset, length) { address -> copyUint8ArrayFromMemory(address, length) }

/**
 * A Kotlin copy of [array].
 */
fun Uint8Array.toByteArray(): ByteArray {
    val length = length
    if (length == 0) return ByteArray(0)
    return withScopedMemoryAllocator { allocator ->
        val pointer = allocator.allocate(length)
        copyUint8ArrayToMemory(this, pointer.address.toInt())
        val bytes = ByteArray(length)
        var address = pointer
        var i = 0
        while (i + 4 <= length) {
            val word = address.loadInt()
            bytes[i] = word.toByte()
            bytes[i + 1] = (word shr 8).toByte()
            bytes[i + 2] = (word shr 16).toByte()
            bytes[i + 3] = (word shr 24).toByte()
            address += 4
            i += 4
        }
        while (i < length) {
            bytes[i] = address.loadByte()
            address += 1
            i++
        }
        bytes
    }
}

/**
 * A view of [length] bytes of linear memory at [address], only valid until memory grows or is freed.
 */
internal fun memoryView(address: Int, length: Int): Uint8Array =
    js("new Uint8Array(wasmExports.memory.buffer, address, length)")

private fun copyUint8ArrayFromMemory(address: Int, length: Int): Uint8Array =
    js("new Uint8Array(wasmExports.memory.buffer.slice(address, address + length))")

private fun copyUint8ArrayToMemory(array: Uint8Array, address: Int): Unit =
    js("new Uint8Array(wasmExports.memory.buffer, address, array.length).set(array)")


/**
 * A Kotlin copy of [array].
 */
fun org.khronos.webgl.Float32Array.toFloatArray(): FloatArray {
    val length = length
    if (length == 0) return FloatArray(0)
    return withScopedMemoryAllocator { allocator ->
        val pointer = allocator.allocate(length * 4)
        copyFloat32ArrayToMemory(this, pointer.address.toInt())
        val floats = FloatArray(length)
        var address = pointer
        for (i in 0 until length) {
            floats[i] = Float.fromBits(address.loadInt())
            address += 4
        }
        floats
    }
}

private fun copyFloat32ArrayToMemory(array: org.khronos.webgl.Float32Array, address: Int): Unit =
    js("new Float32Array(wasmExports.memory.buffer, address, array.length).set(array)")
