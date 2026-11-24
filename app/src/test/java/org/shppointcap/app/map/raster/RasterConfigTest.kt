package org.shppointcap.app.map.raster

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RasterConfigTest {

    @Test
    fun defaultDisabledOnEmpty() {
        val c = RasterConfig.parse("{}")
        assertFalse(c.enabled)
        assertNull(c.file)
        assertNull(c.crs)
    }

    @Test
    fun roundTripEnabled() {
        val c = RasterConfig(enabled = true, file = "basemap.mbtiles", crs = "EPSG:3857")
        val text = RasterConfig.toJson(c, null)
        val parsed = RasterConfig.parse(text)
        assertTrue(parsed.enabled)
        assertEquals("basemap.mbtiles", parsed.file)
        assertEquals("EPSG:3857", parsed.crs)
    }

    @Test
    fun mergePreservesOtherKeys() {
        val existing = "{\"layers\":[{\"name\":\"a\"}],\"settings\":{\"x\":1}}"
        val c = RasterConfig(enabled = true, file = "m.mbtiles", crs = null)
        val text = RasterConfig.toJson(c, existing)
        val root = JSONObject(text)
        assertTrue(root.has("layers"))
        assertTrue(root.has("settings"))
        assertTrue(root.getJSONObject("raster").getBoolean("enabled"))
    }

    @Test
    fun parseNeverThrowsOnMalformed() {
        val c = RasterConfig.parse("not json {{{")
        assertFalse(c.enabled)
    }
}
