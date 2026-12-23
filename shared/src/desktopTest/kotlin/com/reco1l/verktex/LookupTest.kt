package com.reco1l.verktex

import com.reco1l.verktex.data.Lookup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LookupTest {

    private var revision = 0
    private var lookups = 0

    @Test
    fun looksUpAgainOnlyAsTheRevisionChanges() {
        var source = "a"
        val lookup = Lookup({ revision }) { lookups++; source }

        assertEquals("a", lookup.value)
        source = "b"
        assertEquals("a", lookup.value)
        assertEquals(1, lookups)

        revision++
        assertEquals("b", lookup.value)
        assertEquals(2, lookups)
    }

    @Test
    fun anEqualValueKeepsTheSameInstance() {
        val lookup = Lookup({ revision }) { listOf("a") + "b" }
        val first = lookup.value

        revision++
        assertSame(first, lookup.value)
    }
}
