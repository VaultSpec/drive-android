package com.vaultspec.drive.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/*
 * Phones, tablets and foldables: the structure follows the window's width (Material's window size classes), never the
 * device model, so split screen and a phone turned sideways get the layout that fits them.
 *
 *   under 600 dp   bottom bar, one pane, files open full screen
 *   600 – 1199 dp  rail on the left
 *   1200 dp up     sidebar with labels, Trash and storage
 *   840 dp up      the list, and a file opened beside it
 *
 * A foldable's hinge, when it splits the screen (book posture, or a device with two screens), decides where the two
 * panes meet, so nothing sits on the fold.
 */

enum class Nav { Bar, Rail, Sidebar }

/** A hinge or fold, in window pixels. */
data class Hinge(val vertical: Boolean, val halfOpened: Boolean, val separating: Boolean,
                 val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Where the list ends and the side pane begins, in dp from the start of the area right of the navigation. */
data class Split(val listWidth: Float, val gap: Float)

class Layout(val nav: Nav, val twoPane: Boolean, val split: Split?, val tabletop: Hinge?) {
    val navWidth: Float get() = navWidth(nav)
}

const val RAIL_WIDTH = 88f
const val SIDEBAR_WIDTH = 256f

fun navWidth(nav: Nav): Float = when (nav) {
    Nav.Bar -> 0f
    Nav.Rail -> RAIL_WIDTH
    Nav.Sidebar -> SIDEBAR_WIDTH
}

fun navFor(widthDp: Float): Nav = when {
    widthDp < 600 -> Nav.Bar
    widthDp < 1200 -> Nav.Rail
    else -> Nav.Sidebar
}

/**
 * The layout for a window [widthDp] wide with this [hinge] (null when there is none or it doesn't split anything).
 * Two panes from 840 dp, or whenever a vertical hinge splits the screen: then the panes meet at the hinge. Without
 * one, the side pane takes 42% of the width right of the navigation, between 360 and 560 dp.
 */
fun layoutFor(widthDp: Float, hinge: Hinge?, density: Float): Layout {
    val nav = navFor(widthDp)
    val content = widthDp - navWidth(nav)
    val book = hinge?.takeIf { it.vertical && (it.separating || it.halfOpened) }
    val split = if (book != null) {
        val hingeStart = book.left / density - navWidth(nav)
        val hingeWidth = (book.right - book.left) / density
        // A hinge too near either edge (or under the navigation) leaves no room for a list or a preview. 240 dp still
        // holds a row's thumbnail, name and menu, which beats a list lying across the fold.
        if (hingeStart >= 240 && content - hingeStart - hingeWidth >= 240) Split(hingeStart, hingeWidth) else null
    } else null
    val twoPane = split != null || widthDp >= 840
    val sideSplit = split ?: if (twoPane) {
        val pane = (content * 0.42f).coerceIn(360f, 560f)
        Split(content - pane, 0f)
    } else null
    val tabletop = hinge?.takeIf { !it.vertical && it.halfOpened }
    return Layout(nav, twoPane, sideSplit, tabletop)
}

/** The layout for the current window. */
@Composable
fun rememberLayout(): Layout {
    val widthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val density = LocalDensity.current.density
    val hinge = currentHinge()
    return remember(widthDp, hinge, density) { layoutFor(widthDp, hinge, density) }
}

@Composable
private fun currentHinge(): Hinge? {
    val activity = LocalContext.current.findActivity() ?: return null
    val info by remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }.collectAsState(initial = null)
    val f = info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull() ?: return null
    return Hinge(vertical = f.orientation == FoldingFeature.Orientation.VERTICAL,
                 halfOpened = f.state == FoldingFeature.State.HALF_OPENED,
                 separating = f.isSeparating,
                 left = f.bounds.left, top = f.bounds.top, right = f.bounds.right, bottom = f.bounds.bottom)
}

/**
 * Tabletop (half open, hinge across): the photo stays above the fold and the details go below, so it can be looked
 * at with the device standing on a table. [areaTop] is where the preview area starts in the window, in pixels;
 * returns the height above the fold and the fold's own height, or null when the fold doesn't cross the area.
 */
fun tabletopSplit(hinge: Hinge?, areaTop: Float, areaHeight: Float): Pair<Float, Float>? {
    if (hinge == null || hinge.vertical || !hinge.halfOpened) return null
    val above = hinge.top - areaTop
    val fold = (hinge.bottom - hinge.top).toFloat()
    // Both halves need room: the photo above, the name and the button below
    if (above < areaHeight * 0.3f || areaHeight - above - fold < areaHeight * 0.2f) return null
    return above to fold
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
