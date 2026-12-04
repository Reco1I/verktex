package com.reco1l.verktex

import kotlinx.atomicfu.locks.ReentrantLock
import kotlinx.atomicfu.locks.reentrantLock

// The web runs everything on one thread, there's nothing to be fair to.
internal actual fun fairReentrantLock(): ReentrantLock = reentrantLock()
