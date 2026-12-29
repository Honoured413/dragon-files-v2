package com.dragon.files

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp

/** Black-and-white dragon emblem drawn in code (wings, body, flame). */
@Composable
fun DragonLogo(size: Dp, color: Color = Color.White) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        fun x(f: Float) = w * f
        fun y(f: Float) = h * f
        // Wings
        val wing = Path().apply {
            moveTo(x(0.5f), y(0.45f))
            quadraticBezierTo(x(0.2f), y(0.05f), x(0.02f), y(0.25f))
            quadraticBezierTo(x(0.18f), y(0.3f), x(0.25f), y(0.5f))
            quadraticBezierTo(x(0.1f), y(0.55f), x(0.05f), y(0.8f))
            quadraticBezierTo(x(0.3f), y(0.7f), x(0.5f), y(0.62f))
            close()
        }
        val wingMirror = Path().apply {
            moveTo(x(0.5f), y(0.45f))
            quadraticBezierTo(x(0.8f), y(0.05f), x(0.98f), y(0.25f))
            quadraticBezierTo(x(0.82f), y(0.3f), x(0.75f), y(0.5f))
            quadraticBezierTo(x(0.9f), y(0.55f), x(0.95f), y(0.8f))
            quadraticBezierTo(x(0.7f), y(0.7f), x(0.5f), y(0.62f))
            close()
        }
        drawPath(wing, color)
        drawPath(wingMirror, color)
        // Body (S-curve)
        drawPath(Path().apply {
            moveTo(x(0.44f), y(0.95f))
            quadraticBezierTo(x(0.25f), y(0.75f), x(0.5f), y(0.6f))
            quadraticBezierTo(x(0.75f), y(0.45f), x(0.5f), y(0.3f))
            quadraticBezierTo(x(0.38f), y(0.22f), x(0.5f), y(0.12f))
        }, color, style = Stroke(width = w * 0.07f))
        // Head + eye
        drawCircle(color, radius = w * 0.09f, center = Offset(x(0.5f), y(0.12f)))
        drawCircle(Color.Black, radius = w * 0.025f, center = Offset(x(0.53f), y(0.1f)))
        // Flame
        drawPath(Path().apply {
            moveTo(x(0.58f), y(0.1f))
            quadraticBezierTo(x(0.72f), y(0.02f), x(0.7f), y(0.12f))
            quadraticBezierTo(x(0.8f), y(0.08f), x(0.76f), y(0.2f))
            quadraticBezierTo(x(0.6f), y(0.18f), x(0.58f), y(0.1f))
            close()
        }, Brush.verticalGradient(listOf(color, color.copy(alpha = 0.4f))))
    }
}
