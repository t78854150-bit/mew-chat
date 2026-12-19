package com.example.gamezone.fps

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Custom SVG-style badge icon for Strike Zone 3D FPS (tactical crosshair + sunlit sandstone emblem).
 */
@Composable
fun VectorStrikeZoneIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val r = w * 0.24f

        // Tactical amber-steel gradient background
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF0F172A), Color(0xFF1E3A5F), Color(0xFFD97706)),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            ),
            cornerRadius = CornerRadius(r, r)
        )

        // Inner crisp bevel border
        drawRoundRect(
            color = Color(0xFFFDE68A).copy(alpha = 0.55f),
            topLeft = Offset(w * 0.04f, h * 0.04f),
            size = Size(w * 0.92f, h * 0.92f),
            cornerRadius = CornerRadius(r * 0.85f, r * 0.85f),
            style = Stroke(width = w * 0.04f)
        )

        val cx = w * 0.5f
        val cy = h * 0.5f
        val outerR = w * 0.30f

        // Tactical crosshair circle
        drawCircle(
            color = Color.White,
            radius = outerR,
            center = Offset(cx, cy),
            style = Stroke(width = w * 0.06f)
        )

        // 4 Reticle ticks
        val tickLen = w * 0.14f
        val strokeW = w * 0.065f
        drawLine(Color(0xFF38BDF8), Offset(cx - outerR - tickLen * 0.55f, cy), Offset(cx - outerR * 0.45f, cy), strokeW, StrokeCap.Round)
        drawLine(Color(0xFF38BDF8), Offset(cx + outerR * 0.45f, cy), Offset(cx + outerR + tickLen * 0.55f, cy), strokeW, StrokeCap.Round)
        drawLine(Color(0xFFFDE047), Offset(cx, cy - outerR - tickLen * 0.55f), Offset(cx, cy - outerR * 0.45f), strokeW, StrokeCap.Round)
        drawLine(Color(0xFFFDE047), Offset(cx, cy + outerR * 0.45f), Offset(cx, cy + outerR + tickLen * 0.55f), strokeW, StrokeCap.Round)

        // Stylized angular tactical wings / chevron bottom
        val chevron = Path().apply {
            moveTo(w * 0.25f, h * 0.78f)
            lineTo(cx, h * 0.67f)
            lineTo(w * 0.75f, h * 0.78f)
        }
        drawPath(chevron, Color(0xFFF59E0B), style = Stroke(width = w * 0.055f, cap = StrokeCap.Round))

        // Hot center red dot
        drawCircle(color = Color(0xFFEF4444), radius = w * 0.075f, center = Offset(cx, cy))
        drawCircle(color = Color(0xFFFFFFFF), radius = w * 0.025f, center = Offset(cx - w * 0.018f, cy - h * 0.018f))
    }
}
