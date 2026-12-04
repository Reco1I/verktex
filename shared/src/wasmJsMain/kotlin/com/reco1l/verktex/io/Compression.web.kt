package com.reco1l.verktex.io

import com.reco1l.verktex.io.compression.Inflate
import com.reco1l.verktex.io.compression.StoredGzipSink
import com.reco1l.verktex.io.compression.ZipArchiveFileSystem
import com.reco1l.verktex.io.compression.gunzip
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.Sink
import okio.Source
import okio.buffer

actual fun FileSystem.openZipArchive(archive: Path): FileSystem = ZipArchiveFileSystem(this, archive)

actual fun Source.gunzipped(): Source = gunzip(this)

// Written without compression, see StoredGzipSink.
actual fun Sink.gzipped(): Sink = StoredGzipSink(this)

actual fun Source.inflatedRaw(): Source = Buffer().write(Inflate.inflate(buffer().readByteArray()))
