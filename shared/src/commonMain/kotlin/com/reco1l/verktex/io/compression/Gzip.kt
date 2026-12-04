package com.reco1l.verktex.io.compression

import okio.Buffer
import okio.IOException
import okio.Sink
import okio.Source
import okio.Timeout
import okio.buffer
import okio.use

// gzip (RFC 1952) in common code, for the platforms without zlib (the web).

private const val GzipFlagHeaderCrc = 0x02
private const val GzipFlagExtra = 0x04
private const val GzipFlagName = 0x08
private const val GzipFlagComment = 0x10

/**
 * The content of the gzip stream [source] holds, decoded at once.
 *
 * @throws IOException If it isn't a valid gzip stream, or its checksum doesn't match.
 */
fun gunzip(source: Source): Buffer {
    val bytes = source.buffer().readByteArray()
    if (bytes.size < 18 || bytes[0] != 0x1F.toByte() || bytes[1] != 0x8B.toByte()) throw IOException("Not a gzip stream")
    if (bytes[2].toInt() != 8) throw IOException("Unsupported gzip compression method")

    val flags = bytes[3].toInt() and 0xFF
    var position = 10
    if (flags and GzipFlagExtra != 0) {
        position += 2 + ((bytes[position].toInt() and 0xFF) or ((bytes[position + 1].toInt() and 0xFF) shl 8))
    }
    if (flags and GzipFlagName != 0) {
        while (bytes[position].toInt() != 0) position++
        position++
    }
    if (flags and GzipFlagComment != 0) {
        while (bytes[position].toInt() != 0) position++
        position++
    }
    if (flags and GzipFlagHeaderCrc != 0) position += 2
    if (position > bytes.size - 8) throw IOException("Truncated gzip stream")

    val trailer = bytes.size - 8
    fun readIntLe(at: Int) = (bytes[at].toLong() and 0xFF) or ((bytes[at + 1].toLong() and 0xFF) shl 8) or
        ((bytes[at + 2].toLong() and 0xFF) shl 16) or ((bytes[at + 3].toLong() and 0xFF) shl 24)

    val size = readIntLe(trailer + 4)
    val content = Inflate.inflate(bytes, position, trailer, size.toInt())

    val crc = Crc32().apply { update(content) }
    if (crc.value != readIntLe(trailer) || (content.size.toLong() and 0xFFFFFFFFL) != size) {
        throw IOException("Corrupt gzip stream")
    }
    return Buffer().write(content)
}

/**
 * A sink writing what it's given to [sink] as a gzip stream once it's closed. It isn't compressed:
 * its DEFLATE stream is made of stored blocks, which any gzip reader reads.
 */
class StoredGzipSink(private val sink: Sink) : Sink {

    private val content = Buffer()
    private var closed = false

    override fun write(source: Buffer, byteCount: Long) {
        check(!closed) { "closed" }
        content.write(source, byteCount)
    }

    override fun flush() {}

    override fun timeout(): Timeout = sink.timeout()

    override fun close() {
        if (closed) return
        closed = true

        val bytes = content.readByteArray()
        val out = Buffer()
        out.write(byteArrayOf(0x1F, 0x8B.toByte(), 8, 0, 0, 0, 0, 0, 0, 0xFF.toByte()))

        var offset = 0
        do {
            val length = minOf(0xFFFF, bytes.size - offset)
            val last = offset + length == bytes.size
            out.writeByte(if (last) 1 else 0)
            out.writeShortLe(length)
            out.writeShortLe(length.inv() and 0xFFFF)
            out.write(bytes, offset, length)
            offset += length
        } while (!last)

        val crc = Crc32().apply { update(bytes) }
        out.writeIntLe(crc.value.toInt())
        out.writeIntLe(bytes.size)

        sink.use {
            it.write(out, out.size)
            it.flush()
        }
    }
}
