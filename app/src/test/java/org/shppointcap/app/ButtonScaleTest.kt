package org.shppointcap.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ButtonScaleTest {

    @Test
    fun theTwoPhonesWithSmallButtonsGetTallerRows() {
        assertEquals(ButtonScale.ENLARGED, ButtonScale.forModel("BV5200 Pro"), 0f)
        assertEquals(ButtonScale.ENLARGED, ButtonScale.forModel("Armor 30 Pro"), 0f)
        assertEquals(ButtonScale.ENLARGED, ButtonScale.forModel("Armor_30_Pro"), 0f)
        assertEquals(1f, ButtonScale.forModel("Active 8 Pro"), 0f)
        assertEquals(1f, ButtonScale.forModel("BV9800"), 0f)
        assertEquals(1f, ButtonScale.forModel(null), 0f)
    }

    @Test
    fun atScaleOneTheLayoutIsUnchanged() {
        assertEquals(0.45f, ButtonScale.portraitColumnWeight(1f), 1e-5f)
    }

    @Test
    fun rowsGrowByTheScaleWhileTheTitleKeepsItsHeight() {
        fun heights(scale: Float): Pair<Float, Float> {
            val col = ButtonScale.portraitColumnWeight(scale)
            val colShare = col / (col + 1f)
            val t = ButtonScale.TITLE_WEIGHT
            return colShare * t / (t + scale) to colShare * scale / (t + scale)
        }
        val (title1, rows1) = heights(1f)
        val (title2, rows2) = heights(ButtonScale.ENLARGED)
        assertEquals(title1, title2, 1e-5f)
        assertEquals(rows1 * ButtonScale.ENLARGED, rows2, 1e-5f)
    }
}
