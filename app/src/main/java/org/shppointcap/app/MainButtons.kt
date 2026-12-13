package org.shppointcap.app

/**
 * How each main-page button looks: its words or its picture, and its colours.
 *
 * Start MAP / Close MAP, Start EDIT / Stop EDIT and Record track / Stop track recording each share one
 * cell: only the command that can be used now is on screen. The "stop" half is light yellow on dark
 * red with a thin light-blue border, the same as Forest Navigator's.
 *
 * Several buttons are pictures instead of words (a layer with a plus, a floppy disk, …); their
 * [Look.description] is what TalkBack reads and what a long press would name.
 */
object MainButtons {
    /**
     * Ids in the 5 x 4 grid, row by row (null would be an empty cell). Record track and Save edits sit
     * under Start MAP and Start EDIT; the editable layer is chosen from Start EDIT (KEEP / REPLACE).
     */
    val GRID: Array<Array<String?>> = arrayOf(
        arrayOf("start_map", "layer_settings", "select", "start_edit"),
        arrayOf("record_track", "add_layer", "unselect", "save_edits"),
        arrayOf("settings", "remove_layer", "add_point", "undo"),
        arrayOf("exit", "go_to", "delete_point", "mob"),
        arrayOf("centre", "zoom_in", "zoom_out", "pan"),
    )

    /** The buttons that are a start in one state and a stop in the other. */
    val TOGGLES = setOf("start_map", "start_edit", "record_track")

    /**
     * Buttons whose picture turns red while their mode is on: Center at your location (red dot while the
     * map follows the GPS), Pan (red hand while Pan mode is on) and Select feature (darker face, red
     * border while the select tool is on), and Delete point (violet X with a thin yellow contour while
     * something selected can be deleted: points selected while editing).
     */
    val MODE_BUTTONS = setOf("centre", "pan", "select", "delete_point")

    data class Look(
        /** Text on the button; empty when [icon] carries the meaning. */
        val label: String,
        /** What the button does, in words (TalkBack, and the text when there is no icon). */
        val description: String,
        val icon: Int?,
        val fill: Int,
        val border: Int,
        val text: Int,
        /** A thin border (1 dp) instead of the usual 2 dp. */
        val thinBorder: Boolean = false,
        /** Share of the cell's shorter side the picture fills. */
        val iconFraction: Float = 0.8f,
        /** Larger text for the few buttons used in a hurry. */
        val bigText: Boolean = false,
    )

    // The "on" (stop) half of a shared cell.
    const val STOP_FILL = 0xFF8B0000.toInt()
    const val STOP_BORDER = 0xFF81D4FA.toInt()
    const val STOP_TEXT = 0xFFFFF59D.toInt()

    const val LAYER_ADD_FILL = 0xFFFFEE58.toInt()
    const val LAYER_ADD_BORDER = 0xFF1565C0.toInt()
    const val LAYER_REMOVE_FILL = 0xFFFFCC80.toInt()
    const val LAYER_REMOVE_BORDER = 0xFF4A148C.toInt()
    const val PINK_FILL = 0xFFF8BBD0.toInt()
    const val DARK_RED_BORDER = 0xFF8B0000.toInt()
    const val SAVE_FILL = 0xFFB2FF59.toInt()
    const val SAVE_BORDER = 0xFF0D2B6B.toInt()
    /** Select / Unselect feature: light lavender, so their yellow features stand out (not yellow on yellow). */
    const val SELECT_FILL = 0xFFF3E5F5.toInt()
    const val SELECT_BORDER = 0xFF6A1B9A.toInt()
    /** Select feature while the select tool is on. */
    const val SELECT_ON_FILL = 0xFFCE93D8.toInt()
    const val SELECT_ON_BORDER = 0xFFD50000.toInt()
    const val NAV_ICON_FILL = 0xFFE3F2FD.toInt()
    const val NAV_ICON_BORDER = 0xFF1565C0.toInt()

    private fun stop(label: String, description: String = label.replace('\n', ' ')) =
        Look(label, description, null, STOP_FILL, STOP_BORDER, STOP_TEXT, thinBorder = true)

    private fun start(label: String) =
        Look(label, label, null, Palette.START_FILL, Palette.START_BORDER, Palette.START_TEXT)

    private fun action(label: String, big: Boolean = false) =
        Look(label, label, null, Palette.ACTION_FILL, Palette.ACTION_BORDER, Palette.ACTION_TEXT, bigText = big)

    private fun command(label: String, big: Boolean = false) =
        Look(label, label, null, Palette.COMMAND_FILL, Palette.COMMAND_BORDER, Palette.ACTION_TEXT, bigText = big)

    /** The look of button [id]; [on] = its map / editing / track is running, or its mode is on (Center, Pan). */
    fun look(id: String, on: Boolean = false): Look = when (id) {
        "start_map" -> if (on) stop("Close MAP") else start("Start MAP")
        "start_edit" -> if (on) stop("Stop EDIT") else start("Start EDIT")
        "record_track" -> if (on) stop("Stop track\nrecording") else start("Record track")
        "layer_settings" -> Look("", "Layer settings", R.drawable.ic_layer_settings,
            Palette.SETTINGS_FILL, Palette.SETTINGS_BORDER, Palette.SETTINGS_TEXT)
        "settings" -> Look("Settings", "Settings", null,
            Palette.SETTINGS_FILL, Palette.SETTINGS_BORDER, Palette.SETTINGS_TEXT)
        "add_layer" -> Look("", "Add layer", R.drawable.ic_layer_add,
            LAYER_ADD_FILL, LAYER_ADD_BORDER, Palette.ACTION_TEXT)
        "remove_layer" -> Look("", "Remove layer", R.drawable.ic_layer_remove,
            LAYER_REMOVE_FILL, LAYER_REMOVE_BORDER, Palette.ACTION_TEXT)
        "add_point" -> Look("", "Add point", R.drawable.ic_add_point,
            Palette.ADD_POINT_FILL, Palette.ADD_POINT_BORDER, Palette.ADD_POINT_TEXT, iconFraction = 0.85f)
        "delete_point" -> Look("", if (on) "Delete point (selected point can be deleted)" else "Delete point",
            if (on) R.drawable.ic_delete_x_on else R.drawable.ic_delete_x,
            PINK_FILL, DARK_RED_BORDER, Palette.ACTION_TEXT, thinBorder = true)
        "undo" -> Look("", "Undo last edit", R.drawable.ic_undo_arrow,
            PINK_FILL, DARK_RED_BORDER, Palette.ACTION_TEXT)
        "save_edits" -> Look("", "Save edits", R.drawable.ic_save_floppy,
            SAVE_FILL, SAVE_BORDER, Palette.ACTION_TEXT)
        "pan" -> Look("", if (on) "Pan (on)" else "Pan",
            if (on) R.drawable.ic_pan_hand_on else R.drawable.ic_pan_hand,
            NAV_ICON_FILL, NAV_ICON_BORDER, Palette.ACTION_TEXT)
        "centre" -> Look("", if (on) "Center at your location (following)" else "Center at your location",
            if (on) R.drawable.ic_locate_me_on else R.drawable.ic_locate_me,
            NAV_ICON_FILL, NAV_ICON_BORDER, Palette.ACTION_TEXT)
        "select" -> Look("", if (on) "Select feature (on)" else "Select feature", R.drawable.ic_select_feature,
            if (on) SELECT_ON_FILL else SELECT_FILL, if (on) SELECT_ON_BORDER else SELECT_BORDER, Palette.ACTION_TEXT)
        "unselect" -> Look("", "Unselect feature", R.drawable.ic_unselect_feature,
            SELECT_FILL, SELECT_BORDER, Palette.ACTION_TEXT)
        "go_to" -> action("Go to…")
        "zoom_in" -> action("Zoom_IN")
        "zoom_out" -> action("Zoom_OUT")
        "mob" -> action("MOB", big = true)
        "exit" -> command("EXIT", big = true)
        else -> action(id)
    }
}

/**
 * A button face with a picture on it: [face] fills the button, [icon] is centred, [fraction] of the
 * button's height tall (and kept inside its width), at the picture's own width : height, so it grows
 * with the cell on every phone and a wide picture uses the wide cell.
 */
class IconFace(
    private val face: android.graphics.drawable.Drawable,
    private val icon: android.graphics.drawable.Drawable,
    private val fraction: Float,
) : android.graphics.drawable.Drawable() {
    override fun onBoundsChange(bounds: android.graphics.Rect) {
        face.bounds = bounds
        val iw = icon.intrinsicWidth.coerceAtLeast(1)
        val ih = icon.intrinsicHeight.coerceAtLeast(1)
        var h = bounds.height() * fraction
        var w = h * iw / ih
        val maxW = bounds.width() * fraction
        if (w > maxW) { h *= maxW / w; w = maxW }
        val l = bounds.centerX() - (w / 2).toInt()
        val t = bounds.centerY() - (h / 2).toInt()
        icon.setBounds(l, t, l + w.toInt(), t + h.toInt())
    }

    override fun draw(canvas: android.graphics.Canvas) { face.draw(canvas); icon.draw(canvas) }
    override fun setAlpha(alpha: Int) { face.alpha = alpha; icon.alpha = alpha }
    override fun setColorFilter(cf: android.graphics.ColorFilter?) { face.colorFilter = cf; icon.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
