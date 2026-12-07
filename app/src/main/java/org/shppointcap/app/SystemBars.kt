package org.shppointcap.app

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Keeps a page's own content clear of the status bar, navigation bar and camera cutout, and hides the
 * platform title bar (each page draws its own title). From Android 15 apps are drawn edge to edge, and on
 * the Armor 30 Pro the title bar then covered the Settings page's Save and Cancel buttons.
 */
fun AppCompatActivity.fitToSystemBars(root: View) {
    supportActionBar?.hide()
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val l = root.paddingLeft; val t = root.paddingTop; val r = root.paddingRight; val b = root.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
        val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        v.setPadding(sys.left + l, sys.top + t, sys.right + r, sys.bottom + b)
        insets
    }
}
