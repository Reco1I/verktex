package com.reco1l.verktex.io

import okio.FileSystem
import okio.Inflater
import okio.Path
import okio.Sink
import okio.Source
import okio.gzip
import okio.inflate
import okio.openZip

actual fun FileSystem.openZipArchive(archive: Path): FileSystem = openZip(archive)

actual fun Source.gunzipped(): Source = gzip()

actual fun Sink.gzipped(): Sink = gzip()

actual fun Source.inflatedRaw(): Source = inflate(Inflater(true))
