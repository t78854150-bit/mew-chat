package com.example.gamezone

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class SlidingTokenAnim(
    val seat: Int,
    val tokenIndex: Int,
    val from: GridCoord,
    val to: GridCoord,
    val progress: Float, // 0..1
    val isHop: Boolean = true
)

data class CaptureBurstEffect(
    val id: Long,
    val trackIndex: Int,
    val color: Color
)

data class HomeBurstEffect(
    val id: Long,
    val seat: Int
)

/**
 * High-contrast, bright Ludo King-style 15x15 board with 3D-ish glossy pawns,
 * smooth sliding/hopping animation, glowing legal move rings, safe stars,
 * capture shockwave, and generous tap hitboxes.
 */
@Composable
fun LudoBoardCanvas(
    state: LudoState,
    legalTokens: List<Int>,
    interactiveSeat: Int?,
    slidingAnim: SlidingTokenAnim?,
    captureBurst: CaptureBurstEffect?,
    homeBurst: HomeBurstEffect?,
    onTokenTapped: (tokenIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val pulseTransition = rememberInfiniteTransition(label = "ludo_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_val"
    )
    val rotateSpin by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_spin"
    )

    val captureProgress = remember { Animatable(1f) }
    LaunchedEffect(captureBurst?.id) {
        if (captureBurst != null) {
            captureProgress.snapTo(0f)
            captureProgress.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        }
    }

    val homeProgress = remember { Animatable(1f) }
    LaunchedEffect(homeBurst?.id) {
        if (homeBurst != null) {
            homeProgress.snapTo(0f)
            homeProgress.animateTo(1f, animationSpec = tween(580, easing = FastOutSlowInEasing))
        }
    }

    // Group tokens sharing the same cell so stacked tokens spread cleanly inside their square
    val tokenOffsets = remember(state.tokens, state.activeSeats, slidingAnim) {
        computeTokenDisplayCoords(state, slidingAnim)
    }

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(elevation = 18.dp, shape = RoundedCornerShape(18.dp), ambientColor = Color(0xFF7C3AED), spotColor = Color(0xFF7C3AED))
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF1F1638))
            .border(
                width = 3.dp,
                brush = Brush.linearGradient(
                    listOf(Color(0xFFFDE047), Color(0xFFF59E0B), Color(0xFFFDE047))
                ),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(5.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White)
            .testTag("ludo_board_canvas")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state, legalTokens, interactiveSeat) {
                    detectTapGestures { tapOffset ->
                        if (interactiveSeat == null || legalTokens.isEmpty() || !state.hasRolled) return@detectTapGestures
                        if (state.currentSeat != interactiveSeat) return@detectTapGestures
                        val cellPx = size.width / LudoBoard.GRID_SIZE.toFloat()
                        val hitRadius = cellPx * 1.15f

                        var bestToken: Int? = null
                        var bestDist = Float.MAX_VALUE
                        for (tokIdx in legalTokens) {
                            val coord = tokenOffsets[interactiveSeat to tokIdx] ?: continue
                            val center = Offset((coord.col + 0.5f) * cellPx, (coord.row + 0.5f) * cellPx)
                            val d = hypot(tapOffset.x - center.x, tapOffset.y - center.y)
                            if (d <= hitRadius && d < bestDist) {
                                bestDist = d
                                bestToken = tokIdx
                            }
                        }
                        if (bestToken != null) {
                            onTokenTapped(bestToken)
                        }
                    }
                }
        ) {
            val cell = size.width / LudoBoard.GRID_SIZE.toFloat()

            // 1. Bright crisp white base
            drawRect(color = Color(0xFFFCFCFE))

            // 2. Subtle grid borders across entire 15x15 field
            val gridColor = Color(0xFFCBD5E1)
            for (i in 0..LudoBoard.GRID_SIZE) {
                val p = i * cell
                drawLine(gridColor, Offset(p, 0f), Offset(p, size.height), strokeWidth = 1.2f)
                drawLine(gridColor, Offset(0f, p), Offset(size.width, p), strokeWidth = 1.2f)
            }

            // 3. Draw 4 colored home lanes + colored start squares
            for (seat in 0..3) {
                val sc = LudoSeatColor.bySeat(seat)
                val mainColor = Color(sc.primaryHex)
                val startCoord = LudoBoard.MAIN_TRACK[sc.startTrackIndex]
                drawColoredCell(startCoord, cell, mainColor)
                // Draw subtle white arrow on start tile
                drawStartArrow(seat, startCoord, cell)

                LudoBoard.homeColumnCoords(seat).forEach { hc ->
                    drawColoredCell(hc, cell, mainColor)
                }
            }

            // 4. Safe star tiles (subtle warm tint + crisp star vector icon)
            LudoBoard.STAR_TRACK_INDICES.forEach { trackIdx ->
                val coord = LudoBoard.MAIN_TRACK[trackIdx]
                drawRect(
                    color = Color(0xFFF8FAFC),
                    topLeft = Offset(coord.col * cell + 1f, coord.row * cell + 1f),
                    size = Size(cell - 2f, cell - 2f)
                )
                drawBoardStar(
                    center = Offset((coord.col + 0.5f) * cell, (coord.row + 0.5f) * cell),
                    outerR = cell * 0.34f,
                    innerR = cell * 0.145f,
                    color = Color(0xFF64748B)
                )
            }

            // Extra subtle white star on each start tile corner
            LudoSeatColor.entries.forEach { sc ->
                val coord = LudoBoard.MAIN_TRACK[sc.startTrackIndex]
                drawBoardStar(
                    center = Offset((coord.col + 0.5f) * cell, (coord.row + 0.5f) * cell),
                    outerR = cell * 0.25f,
                    innerR = cell * 0.11f,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }

            // 5. Four Corner Home Yards (6x6 blocks) with Ludo King crisp white trays & glowing active turn frame
            drawHomeYard(0, 0f, 9f, cell, isActive = state.currentSeat == 0 && !state.isGameOver(), pulse = pulse)
            drawHomeYard(1, 0f, 0f, cell, isActive = state.currentSeat == 1 && !state.isGameOver(), pulse = pulse)
            drawHomeYard(2, 9f, 0f, cell, isActive = state.currentSeat == 2 && !state.isGameOver(), pulse = pulse)
            drawHomeYard(3, 9f, 9f, cell, isActive = state.currentSeat == 3 && !state.isGameOver(), pulse = pulse)

            // 6. Center 3x3 Home Triangle Finish
            drawCenterHomeTriangles(cell)

            // 7. Capture shockwave burst animation
            if (captureBurst != null && captureProgress.value < 1f) {
                val coord = LudoBoard.MAIN_TRACK.getOrNull(captureBurst.trackIndex)
                if (coord != null) {
                    val p = captureProgress.value
                    val c = Offset((coord.col + 0.5f) * cell, (coord.row + 0.5f) * cell)
                    drawCircle(
                        color = captureBurst.color.copy(alpha = (1f - p) * 0.85f),
                        radius = cell * (0.35f + p * 1.45f),
                        center = c,
                        style = Stroke(width = (1f - p) * cell * 0.22f)
                    )
                    for (k in 0 until 8) {
                        val a = k * (PI / 4.0)
                        val dist = cell * (0.25f + p * 1.15f)
                        drawCircle(
                            color = Color(0xFFFDE047).copy(alpha = 1f - p),
                            radius = cell * 0.11f * (1f - p * 0.5f),
                            center = Offset(c.x + (cos(a) * dist).toFloat(), c.y + (sin(a) * dist).toFloat())
                        )
                    }
                }
            }

            // 8. Home reached celebration sparkles
            if (homeBurst != null && homeProgress.value < 1f) {
                val p = homeProgress.value
                val sc = Color(LudoSeatColor.bySeat(homeBurst.seat).lightHex)
                val c = Offset(7.5f * cell, 7.5f * cell)
                for (k in 0 until 10) {
                    val a = k * (2.0 * PI / 10.0) + p * 0.8
                    val dist = cell * (0.3f + p * 2.1f)
                    drawBoardStar(
                        center = Offset(c.x + (cos(a) * dist).toFloat(), c.y + (sin(a) * dist).toFloat()),
                        outerR = cell * 0.22f * (1f - p * 0.45f),
                        innerR = cell * 0.09f * (1f - p * 0.45f),
                        color = if (k % 2 == 0) Color(0xFFFDE047).copy(alpha = 1f - p) else sc.copy(alpha = 1f - p)
                    )
                }
            }

            // 9. Draw all 3D-ish glossy tokens (non-legal first, then legal interactive on top, sliding token topmost)
            val drawOrder = mutableListOf<Pair<Int, Int>>()
            for (seat in state.activeSeats) {
                for (tokIdx in 0..3) {
                    val isLegal = seat == interactiveSeat && tokIdx in legalTokens && state.hasRolled
                    val isSliding = slidingAnim?.seat == seat && slidingAnim.tokenIndex == tokIdx
                    if (!isLegal && !isSliding) drawOrder.add(seat to tokIdx)
                }
            }
            if (interactiveSeat != null && state.hasRolled) {
                for (tokIdx in legalTokens) {
                    val isSliding = slidingAnim?.seat == interactiveSeat && slidingAnim.tokenIndex == tokIdx
                    if (!isSliding) drawOrder.add(interactiveSeat to tokIdx)
                }
            }
            if (slidingAnim != null) {
                drawOrder.add(slidingAnim.seat to slidingAnim.tokenIndex)
            }

            for ((seat, tokIdx) in drawOrder) {
                val coord = tokenOffsets[seat to tokIdx] ?: continue
                val isLegal = seat == interactiveSeat && tokIdx in legalTokens && state.hasRolled
                val isSliding = slidingAnim?.seat == seat && slidingAnim.tokenIndex == tokIdx
                val hopLift = if (isSliding && slidingAnim.isHop) {
                    sin(slidingAnim.progress * PI).toFloat() * cell * 0.34f
                } else {
                    0f
                }
                val isFinished = state.tokensForSeat(seat)[tokIdx] >= LudoBoard.HOME_PROGRESS
                val center = Offset((coord.col + 0.5f) * cell, (coord.row + 0.5f) * cell)
                drawGlossyPawn(
                    center = center,
                    cell = cell,
                    seatColor = LudoSeatColor.bySeat(seat),
                    isLegal = isLegal,
                    isFinished = isFinished,
                    hopLift = hopLift,
                    pulse = pulse,
                    rotateSpin = rotateSpin
                )
            }
        }
    }
}

private fun computeTokenDisplayCoords(
    state: LudoState,
    slidingAnim: SlidingTokenAnim?
): Map<Pair<Int, Int>, GridCoord> {
    val result = mutableMapOf<Pair<Int, Int>, GridCoord>()
    val staticByCell = mutableMapOf<Pair<Int, Int>, MutableList<Pair<Int, Int>>>()

    for (seat in state.activeSeats) {
        val toks = state.tokensForSeat(seat)
        for (tokIdx in 0..3) {
            if (slidingAnim != null && slidingAnim.seat == seat && slidingAnim.tokenIndex == tokIdx) {
                val t = slidingAnim.progress.coerceIn(0f, 1f)
                val eased = FastOutSlowInEasing.transform(t)
                result[seat to tokIdx] = GridCoord(
                    col = slidingAnim.from.col + (slidingAnim.to.col - slidingAnim.from.col) * eased,
                    row = slidingAnim.from.row + (slidingAnim.to.row - slidingAnim.from.row) * eased
                )
                continue
            }
            val prog = toks[tokIdx]
            val raw = LudoBoard.cellCenterCoord(seat, tokIdx, prog)
            if (prog < 0) {
                result[seat to tokIdx] = raw
            } else {
                val bucketKey = (raw.col * 2f).toInt() to (raw.row * 2f).toInt()
                staticByCell.getOrPut(bucketKey) { mutableListOf() }.add(seat to tokIdx)
            }
        }
    }

    for ((_, group) in staticByCell) {
        val count = group.size
        group.forEachIndexed { idx, key ->
            val (seat, tokIdx) = key
            val raw = LudoBoard.cellCenterCoord(seat, tokIdx, state.tokensForSeat(seat)[tokIdx])
            if (count == 1) {
                result[key] = raw
            } else {
                val spread = if (count == 2) 0.17f else 0.21f
                val angle = (2.0 * PI * idx / count) - (PI / 4.0)
                result[key] = GridCoord(
                    col = raw.col + (cos(angle) * spread).toFloat(),
                    row = raw.row + (sin(angle) * spread).toFloat()
                )
            }
        }
    }
    return result
}

private fun DrawScope.drawColoredCell(coord: GridCoord, cell: Float, color: Color) {
    drawRect(
        color = color,
        topLeft = Offset(coord.col * cell + 1f, coord.row * cell + 1f),
        size = Size(cell - 2f, cell - 2f)
    )
}

private fun DrawScope.drawStartArrow(seat: Int, coord: GridCoord, cell: Float) {
    val cx = (coord.col + 0.5f) * cell
    val cy = (coord.row + 0.5f) * cell
    val r = cell * 0.28f
    val path = Path().apply {
        when (seat) {
            0 -> { // up
                moveTo(cx, cy - r); lineTo(cx - r * 0.7f, cy + r * 0.45f); lineTo(cx + r * 0.7f, cy + r * 0.45f); close()
            }
            1 -> { // right
                moveTo(cx + r, cy); lineTo(cx - r * 0.45f, cy - r * 0.7f); lineTo(cx - r * 0.45f, cy + r * 0.7f); close()
            }
            2 -> { // down
                moveTo(cx, cy + r); lineTo(cx - r * 0.7f, cy - r * 0.45f); lineTo(cx + r * 0.7f, cy - r * 0.45f); close()
            }
            else -> { // left
                moveTo(cx - r, cy); lineTo(cx + r * 0.45f, cy - r * 0.7f); lineTo(cx + r * 0.45f, cy + r * 0.7f); close()
            }
        }
    }
    drawPath(path, color = Color.White.copy(alpha = 0.26f))
}

private fun DrawScope.drawHomeYard(
    seat: Int,
    startCol: Float,
    startRow: Float,
    cell: Float,
    isActive: Boolean,
    pulse: Float
) {
    val sc = LudoSeatColor.bySeat(seat)
    val x = startCol * cell
    val y = startRow * cell
    val w = 6f * cell
    val h = 6f * cell

    drawRect(
        brush = Brush.linearGradient(
            listOf(Color(sc.lightHex), Color(sc.primaryHex), Color(sc.darkHex)),
            start = Offset(x, y),
            end = Offset(x + w, y + h)
        ),
        topLeft = Offset(x, y),
        size = Size(w, h)
    )

    if (isActive) {
        drawRect(
            color = Color.White.copy(alpha = 0.35f + pulse * 0.55f),
            topLeft = Offset(x + 2.5f, y + 2.5f),
            size = Size(w - 5f, h - 5f),
            style = Stroke(width = cell * 0.14f)
        )
    }

    // Inner rounded white tray
    val pad = cell * 0.78f
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.14f),
        topLeft = Offset(x + pad, y + pad + 3f),
        size = Size(w - pad * 2f, h - pad * 2f),
        cornerRadius = CornerRadius(cell * 0.65f, cell * 0.65f)
    )
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(x + pad, y + pad),
        size = Size(w - pad * 2f, h - pad * 2f),
        cornerRadius = CornerRadius(cell * 0.65f, cell * 0.65f)
    )

    // 4 colored token home base circles
    for (tokIdx in 0..3) {
        val padCoord = LudoBoard.yardPadCoord(seat, tokIdx)
        val c = Offset((padCoord.col + 0.5f) * cell, (padCoord.row + 0.5f) * cell)
        drawCircle(
            color = Color(sc.softHex),
            radius = cell * 0.56f,
            center = c
        )
        drawCircle(
            color = Color(sc.primaryHex),
            radius = cell * 0.56f,
            center = c,
            style = Stroke(width = cell * 0.10f)
        )
    }
}

private fun DrawScope.drawCenterHomeTriangles(cell: Float) {
    val left = 6f * cell
    val top = 6f * cell
    val right = 9f * cell
    val bottom = 9f * cell
    val center = Offset(7.5f * cell, 7.5f * cell)

    // Bottom Red triangle
    drawPath(
        Path().apply { moveTo(center.x, center.y); lineTo(left, bottom); lineTo(right, bottom); close() },
        Color(LudoSeatColor.RED.primaryHex)
    )
    // Left Green triangle
    drawPath(
        Path().apply { moveTo(center.x, center.y); lineTo(left, top); lineTo(left, bottom); close() },
        Color(LudoSeatColor.GREEN.primaryHex)
    )
    // Top Yellow triangle
    drawPath(
        Path().apply { moveTo(center.x, center.y); lineTo(left, top); lineTo(right, top); close() },
        Color(LudoSeatColor.YELLOW.primaryHex)
    )
    // Right Blue triangle
    drawPath(
        Path().apply { moveTo(center.x, center.y); lineTo(right, top); lineTo(right, bottom); close() },
        Color(LudoSeatColor.BLUE.primaryHex)
    )

    // Crisp white diagonal dividers
    drawLine(Color.White, Offset(left, top), Offset(right, bottom), strokeWidth = 2.2f)
    drawLine(Color.White, Offset(right, top), Offset(left, bottom), strokeWidth = 2.2f)

    // Center golden star emblem
    drawCircle(Color.White, radius = cell * 0.42f, center = center)
    drawBoardStar(center, cell * 0.31f, cell * 0.13f, Color(0xFFF59E0B))
}

private fun DrawScope.drawGlossyPawn(
    center: Offset,
    cell: Float,
    seatColor: LudoSeatColor,
    isLegal: Boolean,
    isFinished: Boolean,
    hopLift: Float,
    pulse: Float,
    rotateSpin: Float
) {
    val baseR = if (isFinished) cell * 0.32f else cell * 0.40f
    val drawCenter = Offset(center.x, center.y - hopLift - if (isLegal) pulse * cell * 0.08f else 0f)

    // Animated pulsing halo ring underneath legal movable tokens
    if (isLegal) {
        val ringR = baseR * (1.28f + pulse * 0.28f)
        drawCircle(
            color = Color(0xFFFDE047).copy(alpha = 0.82f),
            radius = ringR,
            center = center,
            style = Stroke(width = cell * 0.11f)
        )
        drawArc(
            color = Color.White,
            startAngle = rotateSpin,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(center.x - ringR, center.y - ringR),
            size = Size(ringR * 2f, ringR * 2f),
            style = Stroke(width = cell * 0.08f, cap = StrokeCap.Round)
        )
    }

    // Cast ground shadow
    drawOval(
        color = Color.Black.copy(alpha = (0.34f - (hopLift / (cell * 2f))).coerceAtLeast(0.12f)),
        topLeft = Offset(center.x - baseR * 0.85f, center.y + baseR * 0.22f),
        size = Size(baseR * 1.70f, baseR * 0.82f)
    )

    // 3D base rim (darker underside)
    drawCircle(
        color = Color(seatColor.darkHex),
        radius = baseR,
        center = Offset(drawCenter.x, drawCenter.y + baseR * 0.12f)
    )

    // Glossy sphere body
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(seatColor.lightHex), Color(seatColor.primaryHex), Color(seatColor.darkHex)),
            center = Offset(drawCenter.x - baseR * 0.28f, drawCenter.y - baseR * 0.30f),
            radius = baseR * 1.55f
        ),
        radius = baseR,
        center = drawCenter
    )

    // White crisp outer rim + inner recessed ring (classic Ludo King pawn silhouette)
    drawCircle(
        color = Color.White,
        radius = baseR,
        center = drawCenter,
        style = Stroke(width = baseR * 0.14f)
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.90f),
        radius = baseR * 0.56f,
        center = drawCenter
    )
    drawCircle(
        color = Color(seatColor.primaryHex),
        radius = baseR * 0.39f,
        center = drawCenter
    )

    // Tiny glossy specular highlight dot
    drawCircle(
        color = Color.White.copy(alpha = 0.85f),
        radius = baseR * 0.16f,
        center = Offset(drawCenter.x - baseR * 0.22f, drawCenter.y - baseR * 0.24f)
    )
}

private fun DrawScope.drawBoardStar(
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
