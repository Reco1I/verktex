package com.reco1l.verktex.io

import okio.FileSystem
import okio.fakefilesystem.FakeFileSystem

// The browser has no file system an application can read synchronously from the page. Files live in
// memory, see Platform.fileSystem.
internal actual val systemFileSystem: FileSystem = FakeFileSystem().apply {
    // Opening a file for reading doesn't stop it from being deleted, as on Linux.
    allowDeletingOpenFiles = true
}
