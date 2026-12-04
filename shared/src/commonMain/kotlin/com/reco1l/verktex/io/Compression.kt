package com.reco1l.verktex.io

import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Sink
import okio.Source

// Compressed files and streams on every platform. Okio's (openZip, gzip, inflate) need zlib, which
// the JVM has and the web doesn't: there, they're decoded in common code (io/compression/).

/**
 * The files of the zip archive at [archive], read only, its root being `/`.
 *
 * @throws IOException If it isn't a zip archive.
 */
expect fun FileSystem.openZipArchive(archive: Path): FileSystem

/**
 * The content of the gzip stream this source holds.
 */
expect fun Source.gunzipped(): Source

/**
 * A sink writing what it's given into this one as a gzip stream.
 */
expect fun Sink.gzipped(): Sink

/**
 * The content of the raw DEFLATE stream (without zlib's header) this source holds.
 */
expect fun Source.inflatedRaw(): Source
