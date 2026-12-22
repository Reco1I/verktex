package com.reco1l.verktex.ui.container

import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.ui.shape.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class LimitsChildrenTest {

    private fun measured(limits: Boolean): Pair<Box, Box> {
        val large = Box().apply { setSize(500f, 400f) }
        val filling = Box().apply { width = fill(); height = fill() }

        Container().apply {
            setSize(200f, 100f)
            limitsChildren = limits
            plusAssign(large)
            plusAssign(filling)
        }.measure(LayoutConstraints.Unbounded)

        return large to filling
    }

    @Test
    fun `Children are as large as the container at most`() {
        val (large, filling) = measured(limits = true)
        assertEquals(200f, large.measuredSize.x, 0f)
        assertEquals(100f, large.measuredSize.y, 0f)
        assertEquals(200f, filling.measuredSize.x, 0f)
    }

    @Test
    fun `Without limits children keep their size and those filling it still do`() {
        val (large, filling) = measured(limits = false)
        assertEquals(500f, large.measuredSize.x, 0f)
        assertEquals(400f, large.measuredSize.y, 0f)
        assertEquals(200f, filling.measuredSize.x, 0f)
        assertEquals(100f, filling.measuredSize.y, 0f)
    }
}
