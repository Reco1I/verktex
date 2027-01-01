package com.reco1l.verktex.io

import java.io.File
import okio.Path

/**
 * How many bytes can be written where [path] is, null if none of its folders exist. A file that doesn't exist has no
 * usable space for Java, so it's that of the closest folder that does.
 */
internal fun usableSpaceOf(path: Path): Long? =
    generateSequence(path.toFile().absoluteFile, File::getParentFile).firstOrNull(File::exists)?.usableSpace
