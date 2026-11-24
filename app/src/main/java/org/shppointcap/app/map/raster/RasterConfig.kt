package org.shppointcap.app.map.raster

import org.json.JSONObject

/**
 * Feature-flagged raster section in project.json (D-02). Defaults to disabled.
 */
data class RasterConfig(
    val enabled: Boolean = false,
    val file: String? = null,
    val crs: String? = null,
) {
    companion object {
        fun parse(json: String): RasterConfig {
            return try {
                val root = JSONObject(json)
                val r = root.optJSONObject("raster") ?: return RasterConfig()
                RasterConfig(
                    enabled = r.optBoolean("enabled", false),
                    file = optStr(r, "file"),
                    crs = optStr(r, "crs"),
                )
            } catch (e: Exception) {
                RasterConfig()
            }
        }

        fun toJson(config: RasterConfig, existingText: String?): String {
            val root = try {
                if (existingText != null && existingText.isNotBlank()) JSONObject(existingText)
                else JSONObject()
            } catch (e: Exception) {
                JSONObject()
            }
            val r = JSONObject()
            r.put("enabled", config.enabled)
            if (config.file != null) r.put("file", config.file) else r.put("file", JSONObject.NULL)
            if (config.crs != null) r.put("crs", config.crs) else r.put("crs", JSONObject.NULL)
            root.put("raster", r)
            return root.toString(2)
        }

        private fun optStr(o: JSONObject, key: String): String? {
            if (o.isNull(key)) return null
            return o.optString(key, "").takeIf { it.isNotBlank() && it != "null" }
        }
    }
}
