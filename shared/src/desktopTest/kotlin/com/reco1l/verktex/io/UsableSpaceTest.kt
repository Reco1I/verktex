package com.reco1l.verktex.io

import com.reco1l.verktex.Platform
import java.nio.file.Files
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertTrue
import org.junit.Test

class UsableSpaceTest {

    @Test
    fun `a path that doesn't exist yet has the space of the folder it'd be in`() {
        val folder = Files.createTempDirectory("usable-space").toFile()

        try {
            assertTrue(Platform.getFreeSpace(folder.toOkioPath())!! > 0)
            assertTrue(Platform.getFreeSpace(folder.toOkioPath() / "missing" / "file")!! > 0)
        } finally {
            folder.deleteRecursively()
        }
    }
}
