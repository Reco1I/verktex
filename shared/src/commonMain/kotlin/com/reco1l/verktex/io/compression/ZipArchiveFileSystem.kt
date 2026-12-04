package com.reco1l.verktex.io.compression

import okio.Buffer
import okio.FileHandle
import okio.FileMetadata
import okio.FileNotFoundException
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.Sink
import okio.Source
import okio.use

/**
 * The files of the zip archive at [archive] in [fileSystem], read only, in common code, for the
 * platforms without zlib (the web), where Okio has no `openZip`. Its root is `/`. Entries stored or
 * deflated are read, at once when they're opened; ZIP64 archives aren't.
 *
 * @throws IOException If it isn't a zip archive.
 */
class ZipArchiveFileSystem(private val fileSystem: FileSystem, private val archive: Path) : FileSystem() {

    private class Entry(
        val path: Path,
        val isDirectory: Boolean,
        val method: Int = 0,
        val compressedSize: Long = 0,
        val size: Long = 0,
        val localHeaderOffset: Long = 0,
    ) {
        val children = mutableListOf<Path>()
    }

    private val root = "/".toPath()

    private val entries: Map<Path, Entry> = fileSystem.openReadOnly(archive).use { readEntries(it) }

    private fun readEntries(handle: FileHandle): Map<Path, Entry> {
        val fileSize = handle.size()
        if (fileSize < 22) throw IOException("Not a zip file")

        // The end of central directory record, in the last 22 bytes and the comment that follows.
        val tailSize = minOf(fileSize, 22L + 0xFFFF).toInt()
        val tail = ByteArray(tailSize)
        handle.read(fileSize - tailSize, tail, 0, tailSize)
        var record = -1
        for (i in tailSize - 22 downTo 0) {
            if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4B.toByte() && tail[i + 2] == 5.toByte() && tail[i + 3] == 6.toByte()) {
                record = i
                break
            }
        }
        if (record < 0) throw IOException("Not a zip file")

        val end = Buffer().write(tail, record, 22)
        end.skip(4 + 2 + 2 + 2) // The signature, the disks, the disk's entries.
        val count = end.readShortLe().toInt() and 0xFFFF
        val directorySize = end.readIntLe().toLong() and 0xFFFFFFFFL
        val directoryOffset = end.readIntLe().toLong() and 0xFFFFFFFFL
        if (directoryOffset == 0xFFFFFFFFL || count == 0xFFFF) throw IOException("ZIP64 archives aren't supported")

        val directory = Buffer()
        handle.source(directoryOffset).use { it.read(directory, directorySize) }

        val result = mutableMapOf(root to Entry(root, isDirectory = true))
        repeat(count) {
            if (directory.readIntLe() != 0x02014B50) throw IOException("Invalid zip central directory")
            directory.skip(2 + 2 + 2) // The versions, the flags.
            val method = directory.readShortLe().toInt() and 0xFFFF
            directory.skip(2 + 2 + 4) // The time, the date, the CRC-32.
            val compressedSize = directory.readIntLe().toLong() and 0xFFFFFFFFL
            val size = directory.readIntLe().toLong() and 0xFFFFFFFFL
            val nameLength = directory.readShortLe().toInt() and 0xFFFF
            val extraLength = directory.readShortLe().toInt() and 0xFFFF
            val commentLength = directory.readShortLe().toInt() and 0xFFFF
            directory.skip(2 + 2 + 4) // The disk, the attributes.
            val offset = directory.readIntLe().toLong() and 0xFFFFFFFFL
            val name = directory.readUtf8(nameLength.toLong())
            directory.skip((extraLength + commentLength).toLong())

            val path = root.resolve(name, normalize = true)
            if (path == root) return@repeat
            val entry = Entry(path, name.endsWith("/"), method, compressedSize, size, offset)
            if (result[path]?.isDirectory != false) result[path] = entry
        }

        // The folders the entries are in, which archives don't always list.
        for (path in result.keys.toList()) {
            var child = path
            var parent = child.parent
            while (parent != null) {
                val folder = result.getOrPut(parent) { Entry(parent, isDirectory = true) }
                if (child !in folder.children) folder.children += child
                child = parent
                parent = child.parent
            }
        }
        return result
    }

    private fun entry(path: Path) = entries[root.resolve(path, normalize = true)]

    override fun canonicalize(path: Path): Path {
        val canonical = root.resolve(path, normalize = true)
        if (canonical !in entries) throw FileNotFoundException("$path")
        return canonical
    }

    override fun metadataOrNull(path: Path): FileMetadata? {
        val entry = entry(path) ?: return null
        return FileMetadata(
            isRegularFile = !entry.isDirectory,
            isDirectory = entry.isDirectory,
            size = if (entry.isDirectory) null else entry.size,
        )
    }

    override fun list(dir: Path): List<Path> = listOrNull(dir) ?: throw IOException("Not a directory: $dir")

    override fun listOrNull(dir: Path): List<Path>? {
        val entry = entry(dir) ?: return null
        if (!entry.isDirectory) return null
        return entry.children.sorted()
    }

    override fun source(file: Path): Source {
        val entry = entry(file) ?: throw FileNotFoundException("$file")
        if (entry.isDirectory) throw FileNotFoundException("Not a file: $file")

        val content = fileSystem.openReadOnly(archive).use { handle ->
            val header = Buffer()
            handle.source(entry.localHeaderOffset).use { it.read(header, 30) }
            if (header.size < 30 || header.readIntLe() != 0x04034B50) throw IOException("Invalid zip entry")
            header.skip(2 + 2 + 2 + 2 + 2 + 4 + 4 + 4) // Up to the lengths: the sizes are the central directory's.
            val nameLength = header.readShortLe().toInt() and 0xFFFF
            val extraLength = header.readShortLe().toInt() and 0xFFFF

            val data = ByteArray(entry.compressedSize.toInt())
            var read = 0
            val start = entry.localHeaderOffset + 30 + nameLength + extraLength
            while (read < data.size) {
                val n = handle.read(start + read, data, read, data.size - read)
                if (n <= 0) throw IOException("Truncated zip entry")
                read += n
            }
            data
        }

        return when (entry.method) {
            0 -> Buffer().write(content)
            8 -> Buffer().write(Inflate.inflate(content, expectedSize = entry.size.toInt()))
            else -> throw IOException("Unsupported zip compression method ${entry.method}")
        }
    }

    override fun openReadOnly(file: Path): FileHandle = throw UnsupportedOperationException("not implemented yet!")

    override fun openReadWrite(file: Path, mustCreate: Boolean, mustExist: Boolean): FileHandle = throw IOException("zip file systems are read-only")

    override fun sink(file: Path, mustCreate: Boolean): Sink = throw IOException("zip file systems are read-only")

    override fun appendingSink(file: Path, mustExist: Boolean): Sink = throw IOException("zip file systems are read-only")

    override fun createDirectory(dir: Path, mustCreate: Boolean) = throw IOException("zip file systems are read-only")

    override fun atomicMove(source: Path, target: Path) = throw IOException("zip file systems are read-only")

    override fun delete(path: Path, mustExist: Boolean) = throw IOException("zip file systems are read-only")

    override fun createSymlink(source: Path, target: Path) = throw IOException("zip file systems are read-only")
}
