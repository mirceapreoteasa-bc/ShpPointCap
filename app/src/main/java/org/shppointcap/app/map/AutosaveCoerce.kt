package org.shppointcap.app.map

/**
 * Coerces an autosave interval string into a positive second count, or null
 * when the value is blank, non-numeric, zero, or negative (disabled).
 */
object AutosaveCoerce {
    fun coerce(raw: String?): Int? =
        raw?.trim()?.toIntOrNull()?.takeIf { it > 0 }
}
