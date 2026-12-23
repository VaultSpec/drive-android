package com.vaultspec.drive.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/**
 * The VaultSpec Drive icon (vaultspec-drive web/public/logo.svg): the VaultSpec twelve-bar mark with a folder cut
 * out, white on the teal tile. Drawn on the icon's 108 grid.
 */
@Composable
fun DriveLogo(size: Dp, modifier: Modifier = Modifier, label: String? = null) {
    val bars = listOf(21 to 34, 27 to 42, 33 to 52, 39 to 62, 45 to 72, 51 to 78, 57 to 78, 63 to 72, 69 to 62, 75 to 52, 81 to 42, 87 to 34)
    Canvas(modifier.size(size).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)) {
        val s = this.size.minDimension / 108f
        drawRoundRect(LogoGradient, size = Size(108 * s, 108 * s), cornerRadius = CornerRadius(24.3f * s))
        // The bars go on their own layer so the folder clears only them, not the tile
        drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, 108 * s, 108 * s), androidx.compose.ui.graphics.Paint())
        for ((cx, h) in bars) {
            drawRoundRect(Color.White, topLeft = Offset((cx - 2) * s, (54 - h / 2f) * s), size = Size(4 * s, h * s), cornerRadius = CornerRadius(2 * s))
        }
        val cut = Stroke(width = 4.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // M31 41 a4 4 0 0 1 4 -4 h11 l5 5 h22 a4 4 0 0 1 4 4 v22 a4 4 0 0 1 -4 4 h-38 a4 4 0 0 1 -4 -4 z
        val folder = Path().apply {
            moveTo(31 * s, 41 * s); quadraticTo(31 * s, 37 * s, 35 * s, 37 * s); lineTo(46 * s, 37 * s); lineTo(51 * s, 42 * s)
            lineTo(73 * s, 42 * s); quadraticTo(77 * s, 42 * s, 77 * s, 46 * s); lineTo(77 * s, 68 * s); quadraticTo(77 * s, 72 * s, 73 * s, 72 * s)
            lineTo(35 * s, 72 * s); quadraticTo(31 * s, 72 * s, 31 * s, 68 * s); close()
        }
        drawPath(folder, Color.Black, style = cut, blendMode = BlendMode.Clear)
        drawContext.canvas.restore()
    }
}
