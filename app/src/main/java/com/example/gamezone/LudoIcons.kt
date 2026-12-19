package com.example.gamezone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Crisp 100% vector SVG-style icons and illustrations for Game Zone & Ludo.
 */
@Composable
fun VectorGameZoneIcon(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Rounded vibrant arcade badge backdrop
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(Color(0xFF7C3AED), Color(0xFF4F46E5), Color(0xFF0EA5E9))
            ),
            cornerRadius = CornerRadius(w * 0.28f, w * 0.28f)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.28f),
            topLeft = Offset(w * 0.04f, h * 0.04f),
            size = Size(w * 0.92f, h * 0.92f),
            cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
            style = Stroke(width = w * 0.04f)
        )

        // Sleek gamepad silhouette
        val padPath = Path().apply {
            moveTo(w * 0.30f, h * 0.34f)
            lineTo(w * 0.70f, h * 0.34f)
            cubicTo(w * 0.84f, h * 0.34f, w * 0.89f, h * 0.56f, w * 0.82f, h * 0.70f)
            cubicTo(w * 0.77f, h * 0.79f, w * 0.67f, h * 0.76f, w * 0.62f, h * 0.66f)
            lineTo(w * 0.58f, h * 0.59f)
            lineTo(w * 0.42f, h * 0.59f)
            lineTo(w * 0.38f, h * 0.66f)
            cubicTo(w * 0.33f, h * 0.76f, w * 0.23f, h * 0.79f, w * 0.18f, h * 0.70f)
            cubicTo(w * 0.11f, h * 0.56f, w * 0.16f, h * 0.34f, w * 0.30f, h * 0.34f)
            close()
        }
        drawPath(
            path = padPath,
            brush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE2E8F0)))
        )

        // Left D-pad
        val dColor = Color(0xFF1E1B4B)
        drawRoundRect(
            color = dColor,
            topLeft = Offset(w * 0.26f, h * 0.45f),
            size = Size(w * 0.14f, h * 0.055f),
            cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
        )
        drawRoundRect(
            color = dColor,
            topLeft = Offset(w * 0.3025f, h * 0.405f),
            size = Size(w * 0.055f, h * 0.145f),
            cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
        )

        // Right colorful action buttons
        drawCircle(Color(0xFFF59E0B), radius = w * 0.036f, center = Offset(w * 0.67f, h * 0.42f))
        drawCircle(Color(0xFFEF4444), radius = w * 0.036f, center = Offset(w * 0.73f, h * 0.48f))
        drawCircle(Color(0xFF10B981), radius = w * 0.036f, center = Offset(w * 0.67f, h * 0.54f))
        drawCircle(Color(0xFF3B82F6), radius = w * 0.036f, center = Offset(w * 0.61f, h * 0.48f))

        // Tiny top sparkle dot
        drawCircle(Color(0xFFFDE047), radius = w * 0.045f, center = Offset(w * 0.50f, h * 0.22f))
    }
}

@Composable
fun VectorCrownIcon(
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFFACC15)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.78f)
            lineTo(w * 0.18f, h * 0.30f)
            lineTo(w * 0.37f, h * 0.50f)
            lineTo(w * 0.50f, h * 0.16f)
            lineTo(w * 0.63f, h * 0.50f)
            lineTo(w * 0.82f, h * 0.30f)
            lineTo(w * 0.88f, h * 0.78f)
            close()
        }
        drawPath(path, color = color)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.12f, h * 0.80f),
            size = Size(w * 0.76f, h * 0.10f),
            cornerRadius = CornerRadius(h * 0.05f, h * 0.05f)
        )
        drawCircle(Color.White.copy(alpha = 0.85f), radius = w * 0.05f, center = Offset(w * 0.50f, h * 0.64f))
    }
}

@Composable
fun VectorTrophyIcon(
    modifier: Modifier = Modifier,
    goldStart: Color = Color(0xFFFDE047),
    goldEnd: Color = Color(0xFFD97706)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val brush = Brush.verticalGradient(listOf(goldStart, goldEnd))
        // Handles
        drawArc(
            brush = brush,
            startAngle = 90f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.08f, h * 0.20f),
            size = Size(w * 0.26f, h * 0.32f),
            style = Stroke(width = w * 0.07f, cap = StrokeCap.Round)
        )
        drawArc(
            brush = brush,
            startAngle = -90f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.66f, h * 0.20f),
            size = Size(w * 0.26f, h * 0.32f),
            style = Stroke(width = w * 0.07f, cap = StrokeCap.Round)
        )
        // Cup
        val cup = Path().apply {
            moveTo(w * 0.24f, h * 0.12f)
            lineTo(w * 0.76f, h * 0.12f)
            cubicTo(w * 0.76f, h * 0.52f, w * 0.63f, h * 0.66f, w * 0.50f, h * 0.66f)
            cubicTo(w * 0.37f, h * 0.66f, w * 0.24f, h * 0.52f, w * 0.24f, h * 0.12f)
            close()
        }
        drawPath(cup, brush = brush)
        // Highlight sheen
        drawRoundRect(
            color = Color.White.copy(alpha = 0.35f),
            topLeft = Offset(w * 0.33f, h * 0.18f),
            size = Size(w * 0.07f, h * 0.28f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
        )
        // Stem & base
        drawRect(brush, topLeft = Offset(w * 0.44f, h * 0.64f), size = Size(w * 0.12f, h * 0.18f))
        drawRoundRect(
            brush = brush,
            topLeft = Offset(w * 0.28f, h * 0.80f),
            size = Size(w * 0.44f, h * 0.12f),
            cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
        )
    }
}

@Composable
fun VectorMiniLudoBoardBadge(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(w * 0.18f, w * 0.18f)
        drawRoundRect(Color.White, cornerRadius = r)
        val q = w * 0.40f
        val m = w * 0.05f
        val qr = CornerRadius(w * 0.10f, w * 0.10f)
        // Top-left Green
        drawRoundRect(Color(0xFF16A34A), Offset(m, m), Size(q, q), qr)
        // Top-right Yellow
        drawRoundRect(Color(0xFFF59E0B), Offset(w - m - q, m), Size(q, q), qr)
        // Bottom-left Red
        drawRoundRect(Color(0xFFEF233C), Offset(m, h - m - q), Size(q, q), qr)
        // Bottom-right Blue
        drawRoundRect(Color(0xFF2563EB), Offset(w - m - q, h - m - q), Size(q, q), qr)
        // Center diamond triangles
        val c = Offset(w / 2f, h / 2f)
        val d = w * 0.16f
        val tl = Offset(c.x - d, c.y - d)
        val tr = Offset(c.x + d, c.y - d)
        val bl = Offset(c.x - d, c.y + d)
        val br = Offset(c.x + d, c.y + d)
        drawPath(Path().apply { moveTo(c.x, c.y); lineTo(bl.x, bl.y); lineTo(br.x, br.y); close() }, Color(0xFFEF233C))
        drawPath(Path().apply { moveTo(c.x, c.y); lineTo(tl.x, tl.y); lineTo(bl.x, bl.y); close() }, Color(0xFF16A34A))
        drawPath(Path().apply { moveTo(c.x, c.y); lineTo(tl.x, tl.y); lineTo(tr.x, tr.y); close() }, Color(0xFFF59E0B))
        drawPath(Path().apply { moveTo(c.x, c.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); close() }, Color(0xFF2563EB))
        drawCircle(Color.White, radius = w * 0.055f, center = c)
    }
}

@Composable
fun LudoDiceFace(
    value: Int,
    accentColor: Color,
    isActive: Boolean,
    sizeDp: Dp = 64.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(sizeDp)) {
        val w = size.width
        val h = size.height
        val corner = CornerRadius(w * 0.24f, w * 0.24f)

        // Subtle shadow bevel underneath
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.35f),
            topLeft = Offset(0f, h * 0.07f),
            size = Size(w, h * 0.94f),
            cornerRadius = corner
        )

        // Dice body with 3D vertical sheen
        val bodyBrush = Brush.verticalGradient(
            listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9), Color(0xFFE2E8F0))
        )
        drawRoundRect(
            brush = bodyBrush,
            topLeft = Offset(0f, 0f),
            size = Size(w, h * 0.93f),
            cornerRadius = corner
        )
        drawRoundRect(
            color = if (isActive) accentColor else Color(0xFFCBD5E1),
            topLeft = Offset(w * 0.03f, h * 0.03f),
            size = Size(w * 0.94f, h * 0.87f),
            cornerRadius = CornerRadius(w * 0.21f, w * 0.21f),
            style = Stroke(width = if (isActive) w * 0.06f else w * 0.035f)
        )

        // Specular gloss pill
        drawRoundRect(
            color = Color.White.copy(alpha = 0.8f),
            topLeft = Offset(w * 0.16f, h * 0.09f),
            size = Size(w * 0.68f, h * 0.12f),
            cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
        )

        val dotColor = if (value == 1) Color(0xFFEF233C) else if (value == 6) Color(0xFF7C3AED) else Color(0xFF0F172A)
        val dotR = w * 0.095f
        val cy = h * 0.465f
        val lx = w * 0.27f
        val mx = w * 0.50f
        val rx = w * 0.73f
        val ty = h * 0.255f
        val by = h * 0.675f

        val pips = when (value.coerceIn(1, 6)) {
            1 -> listOf(Offset(mx, cy))
            2 -> listOf(Offset(lx, ty), Offset(rx, by))
            3 -> listOf(Offset(lx, ty), Offset(mx, cy), Offset(rx, by))
            4 -> listOf(Offset(lx, ty), Offset(rx, ty), Offset(lx, by), Offset(rx, by))
            5 -> listOf(Offset(lx, ty), Offset(rx, ty), Offset(mx, cy), Offset(lx, by), Offset(rx, by))
            else -> listOf(Offset(lx, ty), Offset(rx, ty), Offset(lx, cy), Offset(rx, cy), Offset(lx, by), Offset(rx, by))
        }
        pips.forEach { pt ->
            drawCircle(Color.Black.copy(alpha = 0.15f), radius = dotR * 1.05f, center = Offset(pt.x, pt.y + w * 0.02f))
            drawCircle(dotColor, radius = dotR, center = pt)
        }
    }
}

@Composable
fun VectorReactionBadge(
    badgeKey: String,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val c = Offset(w / 2f, h / 2f)
        val r = minOf(w, h) * 0.44f

        when (badgeKey) {
            "laugh" -> {
                drawCircle(Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFF59E0B))), r, c)
                val smile = Path().apply {
                    moveTo(c.x - r * 0.48f, c.y + r * 0.05f)
                    lineTo(c.x + r * 0.48f, c.y + r * 0.05f)
                    cubicTo(c.x + r * 0.42f, c.y + r * 0.65f, c.x - r * 0.42f, c.y + r * 0.65f, c.x - r * 0.48f, c.y + r * 0.05f)
                    close()
                }
                drawPath(smile, Color(0xFF451A03))
                drawLine(Color(0xFF451A03), Offset(c.x - r * 0.48f, c.y - r * 0.25f), Offset(c.x - r * 0.16f, c.y - r * 0.12f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                drawLine(Color(0xFF451A03), Offset(c.x + r * 0.48f, c.y - r * 0.25f), Offset(c.x + r * 0.16f, c.y - r * 0.12f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
            }
            "fire" -> {
                val outer = Path().apply {
                    moveTo(c.x, h * 0.06f)
                    cubicTo(w * 0.88f, h * 0.42f, w * 0.90f, h * 0.88f, c.x, h * 0.94f)
                    cubicTo(w * 0.10f, h * 0.88f, w * 0.12f, h * 0.42f, c.x, h * 0.06f)
                    close()
                }
                drawPath(outer, Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFF97316), Color(0xFFDC2626))))
                val inner = Path().apply {
                    moveTo(c.x, h * 0.42f)
                    cubicTo(w * 0.68f, h * 0.60f, w * 0.68f, h * 0.86f, c.x, h * 0.90f)
                    cubicTo(w * 0.32f, h * 0.86f, w * 0.32f, h * 0.60f, c.x, h * 0.42f)
                    close()
                }
                drawPath(inner, Color(0xFFFEF08A))
            }
            "clap" -> {
                drawCircle(Brush.verticalGradient(listOf(Color(0xFF34D399), Color(0xFF059669))), r, c)
                drawStarShape(c, r * 0.56f, r * 0.25f, Color.White)
            }
            "wow" -> {
                drawCircle(Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF2563EB))), r, c)
                drawCircle(Color.White, r * 0.16f, Offset(c.x - r * 0.30f, c.y - r * 0.18f))
                drawCircle(Color.White, r * 0.16f, Offset(c.x + r * 0.30f, c.y - r * 0.18f))
                drawOval(Color(0xFF0F172A), topLeft = Offset(c.x - r * 0.22f, c.y + r * 0.12f), size = Size(r * 0.44f, r * 0.48f))
            }
            "luck" -> {
                drawCircle(Brush.verticalGradient(listOf(Color(0xFFA78BFA), Color(0xFF7C3AED))), r, c)
                drawStarShape(c, r * 0.60f, r * 0.24f, Color(0xFFFDE047))
            }
            else -> { // "gg"
                drawCircle(Brush.verticalGradient(listOf(Color(0xFFF472B6), Color(0xFFDB2777))), r, c)
                val check = Path().apply {
                    moveTo(c.x - r * 0.42f, c.y + r * 0.02f)
                    lineTo(c.x - r * 0.12f, c.y + r * 0.34f)
                    lineTo(c.x + r * 0.46f, c.y - r * 0.30f)
                }
                drawPath(check, Color.White, style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStarShape(
    center: Offset,
    outerR: Float,
    innerR: Float,
    color: Color
) {
    val path = Path()
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) outerR else innerR
        val angle = (-PI / 2.0) + (i * PI / 5.0)
        val x = center.x + (cos(angle) * radius).toFloat()
        val y = center.y + (sin(angle) * radius).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color = color)
}
