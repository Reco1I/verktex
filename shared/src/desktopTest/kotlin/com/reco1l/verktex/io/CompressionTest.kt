package com.reco1l.verktex.io

import com.reco1l.verktex.io.compression.Crc32
import com.reco1l.verktex.io.compression.Inflate
import com.reco1l.verktex.io.compression.StoredGzipSink
import com.reco1l.verktex.io.compression.ZipArchiveFileSystem
import com.reco1l.verktex.io.compression.gunzip
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import okio.buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// The common decoders the web uses, against the JVM's zlib.
class CompressionTest {

    private fun samples(): List<ByteArray> {
        val random = Random(42)
        val text = buildString { repeat(5000) { append("osu! hit circle ${random.nextInt(100)} slider ") } }.encodeToByteArray()
        return listOf(
            ByteArray(0),
            byteArrayOf(7),
            ByteArray(100_000),
            random.nextBytes(200_000),
            text,
            ByteArray(150_000) { (it % 251 + random.nextInt(3)).toByte() },
        )
    }

    private fun deflate(data: ByteArray, level: Int, strategy: Int = Deflater.DEFAULT_STRATEGY): ByteArray {
        val deflater = Deflater(level, true).apply { setStrategy(strategy); setInput(data); finish() }
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (!deflater.finished()) out.write(chunk, 0, deflater.deflate(chunk))
        deflater.end()
        return out.toByteArray()
    }

    @Test
    fun inflatesWhatZlibDeflates() {
        for (data in samples()) {
            for (level in listOf(0, 1, 6, 9)) {
                assertArrayEquals(data, Inflate.inflate(deflate(data, level)))
            }
            assertArrayEquals(data, Inflate.inflate(deflate(data, 6, Deflater.HUFFMAN_ONLY)))
            assertArrayEquals(data, Inflate.inflate(deflate(data, 6, Deflater.FILTERED), expectedSize = data.size))
        }
    }

    @Test
    fun computesTheCrc32OfZlib() {
        for (data in samples()) {
            val expected = CRC32().apply { update(data) }.value
            assertEquals(expected, Crc32().apply { update(data) }.value)
        }
    }

    @Test
    fun gzipStreamsGoBothWays() {
        for (data in samples()) {
            val zipped = ByteArrayOutputStream().also { GZIPOutputStream(it).use { gz -> gz.write(data) } }.toByteArray()
            assertArrayEquals(data, gunzip(Buffer().write(zipped)).readByteArray())

            val written = Buffer()
            StoredGzipSink(written).buffer().use { it.write(data) }
            assertArrayEquals(data, GZIPInputStream(written.inputStream()).readBytes())
        }
    }

    @Test
    fun readsZipArchives() {
        val file = Files.createTempFile("archive", ".zip")
        try {
            val samples = samples()
            ZipOutputStream(Files.newOutputStream(file)).use { zip ->
                samples.forEachIndexed { i, data ->
                    zip.putNextEntry(ZipEntry(if (i % 2 == 0) "folder/sub/file$i.bin" else "file$i.bin").apply {
                        if (i == 1) {
                            method = ZipEntry.STORED
                            size = data.size.toLong()
                            crc = CRC32().apply { update(data) }.value
                        }
                    })
                    zip.write(data)
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry("empty/"))
                zip.closeEntry()
            }

            val zip = ZipArchiveFileSystem(FileSystem.SYSTEM, file.toOkioPath())
            val okioZip = FileSystem.SYSTEM.openZipArchive(file.toOkioPath())
            val root = "/".toPath()

            assertEquals(okioZip.listRecursively(root).toList().sorted(), zip.listRecursively(root).toList().sorted())
            samples.forEachIndexed { i, data ->
                val path = root / (if (i % 2 == 0) "folder/sub/file$i.bin" else "file$i.bin")
                assertArrayEquals(data, zip.read(path) { readByteArray() })
                assertEquals(data.size.toLong(), zip.metadata(path).size)
            }
            assertEquals(true, zip.metadata(root / "empty").isDirectory)
            assertEquals(true, zip.metadata(root / "folder").isDirectory)
            assertNull(zip.metadataOrNull(root / "missing"))
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun writesZipArchives() {
        val folder = Files.createTempDirectory("archive")
        try {
            val samples = samples()
            val files = samples.withIndex().associate { (i, data) ->
                val file = folder.resolve("$i.bin").also { Files.write(it, data) }
                (if (i % 2 == 0) "sub/★ $i.bin" else "$i.bin") to file.toOkioPath()
            }
            val archive = folder.resolve("archive.zip")
            FileSystem.SYSTEM.writeZipArchive(archive.toOkioPath(), files)

            // The JVM's own readers, which check the sizes and the checksums.
            java.util.zip.ZipInputStream(Files.newInputStream(archive)).use { zip ->
                files.keys.forEachIndexed { i, name ->
                    assertEquals(name, zip.nextEntry.name)
                    assertArrayEquals(samples[i], zip.readBytes())
                }
                assertNull(zip.nextEntry)
            }
            java.util.zip.ZipFile(archive.toFile()).use { assertEquals(files.size, it.size()) }

            for (zip in listOf(ZipArchiveFileSystem(FileSystem.SYSTEM, archive.toOkioPath()), FileSystem.SYSTEM.openZipArchive(archive.toOkioPath()))) {
                files.keys.forEachIndexed { i, name -> assertArrayEquals(samples[i], zip.read("/".toPath() / name) { readByteArray() }) }
            }

            // One that can't be written whole isn't left there.
            runCatching { FileSystem.SYSTEM.writeZipArchive(archive.toOkioPath(), files + ("missing" to folder.resolve("missing").toOkioPath())) }
                .let { assertEquals(true, it.isFailure) }
            assertEquals(false, Files.exists(archive))
        } finally {
            folder.toFile().deleteRecursively()
        }
    }
}
