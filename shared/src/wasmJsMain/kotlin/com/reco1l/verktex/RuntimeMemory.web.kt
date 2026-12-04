package com.reco1l.verktex

// The browser doesn't count allocations nor collections, -1 is unknown.
internal actual fun processAllocatedBytes(): Long = -1L

internal actual fun garbageCollectionCount(): Long = -1L

internal actual fun threadAllocatedBytes(): Long = -1L
