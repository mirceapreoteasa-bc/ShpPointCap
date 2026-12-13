package org.shppointcap.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MainButtonsTest {

    @Test
    fun eachStartShowsItsStopWhileRunning() {
        assertEquals("Start MAP", MainButtons.look("start_map", on = false).label)
        assertEquals("Close MAP", MainButtons.look("start_map", on = true).label)
        assertEquals("Start EDIT", MainButtons.look("start_edit", on = false).label)
        assertEquals("Stop EDIT", MainButtons.look("start_edit", on = true).label)
        assertEquals("Record track", MainButtons.look("record_track", on = false).label)
        assertEquals("Stop track\nrecording", MainButtons.look("record_track", on = true).label)
    }

    @Test
    fun stopHalvesAreYellowOnDarkRedWithAThinLightBlueBorder() {
        for (id in MainButtons.TOGGLES) {
            val l = MainButtons.look(id, on = true)
            assertEquals(MainButtons.STOP_FILL, l.fill)
            assertEquals(MainButtons.STOP_TEXT, l.text)
            assertEquals(MainButtons.STOP_BORDER, l.border)
            assertTrue(l.thinBorder)
        }
    }

    @Test
    fun fiveFullRowsWithoutAnEditableLayerButton() {
        val cells = MainButtons.GRID.flatten()
        assertEquals(5, MainButtons.GRID.size)
        assertEquals(20, cells.filterNotNull().toSet().size)
        assertTrue(cells.none { it == null || it == "editable_layer" })
        assertEquals("record_track", MainButtons.GRID[1][0])
        assertEquals("save_edits", MainButtons.GRID[1][3])
        assertEquals("undo", MainButtons.GRID[2][3])
        assertEquals("mob", MainButtons.GRID[3][3])
        assertEquals(listOf("centre", "zoom_in", "zoom_out", "pan"), MainButtons.GRID[4].toList())
    }

    @Test
    fun pictureButtonsStillSayWhatTheyDo() {
        for (id in listOf("layer_settings", "add_layer", "remove_layer", "add_point", "delete_point",
                "undo", "save_edits", "pan", "centre", "select", "unselect")) {
            val l = MainButtons.look(id)
            assertNotNull(id, l.icon)
            assertEquals("", l.label)
            assertTrue(id, l.description.isNotBlank())
        }
    }

    @Test
    fun centreAndPanTurnRedWhileOn() {
        assertEquals(R.drawable.ic_locate_me, MainButtons.look("centre", on = false).icon)
        assertEquals(R.drawable.ic_locate_me_on, MainButtons.look("centre", on = true).icon)
        assertEquals(R.drawable.ic_pan_hand, MainButtons.look("pan", on = false).icon)
        assertEquals(R.drawable.ic_pan_hand_on, MainButtons.look("pan", on = true).icon)
    }

    @Test
    fun deletePointTurnsVioletWhenSomethingCanBeDeleted() {
        assertEquals(R.drawable.ic_delete_x, MainButtons.look("delete_point", on = false).icon)
        assertEquals(R.drawable.ic_delete_x_on, MainButtons.look("delete_point", on = true).icon)
    }
}
