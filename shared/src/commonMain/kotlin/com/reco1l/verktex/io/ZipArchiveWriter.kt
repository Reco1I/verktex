package com.reco1l.verktex.io

import com.reco1l.verktex.io.compression.Crc32
import okio.BufferedSink
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer
import okio.use

private const val LocalHeaderSignature = 0x04034B50
private const val CentralHeaderSignature = 0x02014B50
private const val EndSignature = 0x06054B50

// The version that reads folders, the first any reader has.
private const val ZipVersion = 20
private const val Utf8NamesFlag = 0x0800
// 1980-01-01, the first date of the format: the archive of the same files is always the same.
private const val ZipEpochDate = 0x21

private const val MaxSize = 0xFFFFFFFFL
private const val MaxEntries = 0xFFFE
private const val CopyBufferSize = 64 * 1024

private class WrittenEntry(val name: ByteArray, val crc: Int, val size: Int, val offset: Int)

/**
 * Writes the zip archive at [archive], replacing the one there, with [files]: the file each entry has the content of, by
 * the entry's name, with `/` between folders. It's in common code, for every platform, and the files are stored without
 * compressing them, which those already compressed (audio, images, videos) hardly gain anything from.
 *
 * @throws IOException If a file can't be read or the archive can't be written, which is then deleted, or if it'd be
 * larger than the format takes without ZIP64 (4 GB).
 */
fun FileSystem.writeZipArchive(archive: Path, files: Map<String, Path>) {
    if (files.size > MaxEntries) throw IOException("Too many files for a zip archive")

    try {
        sink(archive).buffer().use { sink ->
            val entries = ArrayList<WrittenEntry>(files.size)
            var offset = 0L

            for ((name, file) in files) {
                // The checksum goes before the content: each file is read twice, rather than kept in memory.
                val (crc, size) = checksum(file)
                val entry = WrittenEntry(name.encodeToByteArray(), crc, size.toInt(), offset.toInt())
                offset += 30 + entry.name.size + size
                if (size > MaxSize || offset > MaxSize) throw IOException("The files don't fit in a zip archive")

                sink.writeIntLe(LocalHeaderSignature)
                sink.writeShortLe(ZipVersion)
                sink.writeEntryFields(entry)
                sink.write(entry.name)

                val written = source(file).use { sink.writeAll(it) }
                if (written != size) throw IOException("$file changed as it was archived")
                entries += entry
            }

            var directorySize = 0L
            for (entry in entries) {
                sink.writeIntLe(CentralHeaderSignature)
                sink.writeShortLe(ZipVersion)
                sink.writeShortLe(ZipVersion)
                sink.writeEntryFields(entry)
                sink.writeShortLe(0) // The comment's length.
                sink.writeShortLe(0) // The disk.
                sink.writeShortLe(0) // The attributes, internal and external.
                sink.writeIntLe(0)
                sink.writeIntLe(entry.offset)
                sink.write(entry.name)
                directorySize += 46 + entry.name.size
            }
            if (offset + directorySize > MaxSize) throw IOException("The files don't fit in a zip archive")

            sink.writeIntLe(EndSignature)
            sink.writeShortLe(0) // The disks.
            sink.writeShortLe(0)
            sink.writeShortLe(entries.size)
            sink.writeShortLe(entries.size)
            sink.writeIntLe(directorySize.toInt())
            sink.writeIntLe(offset.toInt())
            sink.writeShortLe(0) // The comment's length.
        }
    } catch (e: IOException) {
        try {
            delete(archive, mustExist = false)
        } catch (_: IOException) {
            // What failed first is what matters.
        }
        throw e
    }
}

// What the local and the central header share, from the flags to the extra field's length.
private fun BufferedSink.writeEntryFields(entry: WrittenEntry) {
    writeShortLe(Utf8NamesFlag)
    writeShortLe(0) // Stored.
    writeShortLe(0) // The time.
    writeShortLe(ZipEpochDate)
    writeIntLe(entry.crc)
    writeIntLe(entry.size) // Compressed, and not.
    writeIntLe(entry.size)
    writeShortLe(entry.name.size)
    writeShortLe(0)
}

private fun FileSystem.checksum(file: Path): Pair<Int, Long> = source(file).buffer().use { source ->
    val crc = Crc32()
    val chunk = ByteArray(CopyBufferSize)
    var size = 0L
    while (true) {
        val read = source.read(chunk)
        if (read < 0) break
        crc.update(chunk, 0, read)
        size += read
    }
    crc.value.toInt() to size
}
