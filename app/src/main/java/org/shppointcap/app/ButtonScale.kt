package org.shppointcap.app

/**
 * How much taller the main page's button rows are on a phone, in portrait. Field testing (2026-12-06) found
 * the buttons a little small to hit on the BV5200 Pro and the Armor 30 Pro; the Active 8 Pro's were right.
 * The title keeps its height and the map gives up the room.
 */
object ButtonScale {
    const val ENLARGED = 1.18f

    fun forModel(model: String?): Float {
        val m = model.orEmpty().lowercase().replace('_', ' ')
        return when {
            "bv5200" in m -> ENLARGED
            "armor 30" in m -> ENLARGED
            else -> 1f
        }
    }

    /** Portrait weights for the button column (title 0.245 + grid [scale]) against the map (1), so the rows
     *  grow by [scale] while the title stays as tall as at scale 1 (column 0.45 : map 1). */
    fun portraitColumnWeight(scale: Float): Float {
        val baseShare = 0.45f / 1.45f
        val share = baseShare * (TITLE_WEIGHT + scale) / (TITLE_WEIGHT + 1f)
        return share / (1f - share)
    }

    const val TITLE_WEIGHT = 0.245f

    /** Rows the button heights were tuned for; a grid with fewer rows keeps the row height and the map grows. */
    const val DESIGN_ROWS = 6f
}
