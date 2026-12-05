package com.neddy.nnotes.core.infinite

import com.neddy.nnotes.core.geometry.Pt
import org.junit.Assert.assertEquals
import org.junit.Test

class MinimapScaleTest {

    @Test
    fun aBiggerMinimapStillSitsInItsCornerAndLandsWhereItIs() {
        val p = Minimap.panel(1000, 800, at = Minimap.CORNER, scale = 1.5)
        assertEquals(Minimap.WIDTH_PX * 1.5, p.w, 1e-9)
        assertEquals(1000 - Minimap.MARGIN_PX, p.right, 1e-9)
        assertEquals(800 - Minimap.MARGIN_PX, p.bottom, 1e-9)
        assertEquals(Pt(1.0, 1.0), Minimap.placeAt(p.left, p.top, 1000, 800, scale = 1.5))
    }
}
