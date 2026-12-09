package com.example.ui.media

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.LooksOne
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.media.MediaUtils
import kotlin.math.abs

data class NormPoint(val x: Float, val y: Float)

data class DrawStroke(
    val color: Color,
    val widthRatio: Float,
    val points: List<NormPoint>
)

data class EditedPhotoItem(
    val uri: Uri,
    val bitmap: Bitmap,
    val caption: String = "",
    val isHd: Boolean = false,
    val isViewOnce: Boolean = false,
    val strokes: List<DrawStroke> = emptyList()
)

data class PreparedPhotoSend(
    val bitmap: Bitmap,
    val caption: String,
    val isHd: Boolean,
    val isViewOnce: Boolean = false
)

private enum class EditorTool { NONE, CROP, DRAW }

private enum class CropDragTarget { NONE, MOVE, TL, TR, BL, BR }

private val DRAW_PALETTE = listOf(
    Color(0xFFEF4444),
    Color(0xFFFACC15),
    Color(0xFF22C55E),
    Color(0xFF38BDF8),
    Color(0xFFFFFFFF),
    Color(0xFF111827)
)

@Composable
fun ProfileAvatarCropDialog(
    sourceUri: Uri,
    onDismiss: () -> Unit,
    onCropped: (Bitmap) -> Unit
) {
    val context = LocalContext.current
    var workingBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(sourceUri) { mutableStateOf(true) }

    // Square normalized crop box in image coordinates
    var cropLeft by remember { mutableStateOf(0.1f) }
    var cropTop by remember { mutableStateOf(0.1f) }
    var cropSizeFracX by remember { mutableStateOf(0.8f) }
    var cropSizeFracY by remember { mutableStateOf(0.8f) }

    fun resetSquareCrop(bmp: Bitmap) {
        val w = bmp.width.toFloat().coerceAtLeast(1f)
        val h = bmp.height.toFloat().coerceAtLeast(1f)
        val sidePx = minOf(w, h) * 0.86f
        val fx = (sidePx / w).coerceIn(0.15f, 1f)
        val fy = (sidePx / h).coerceIn(0.15f, 1f)
        cropSizeFracX = fx
        cropSizeFracY = fy
        cropLeft = ((1f - fx) / 2f).coerceIn(0f, 1f - fx)
        cropTop = ((1f - fy) / 2f).coerceIn(0f, 1f - fy)
    }

    LaunchedEffect(sourceUri) {
        loading = true
        val bmp = MediaUtils.loadEditableBitmap(context, sourceUri, maxDimension = 1280)
        workingBitmap = bmp
        if (bmp != null) resetSquareCrop(bmp)
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("avatar_crop_close")) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel", tint = Color.White)
                }
                Text(
                    text = "Crop Profile Photo",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = {
                        val cur = workingBitmap ?: return@IconButton
                        val rotated = MediaUtils.rotateBitmap90(cur)
                        workingBitmap = rotated
                        resetSquareCrop(rotated)
                    },
                    modifier = Modifier.testTag("avatar_crop_rotate")
                ) {
                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate", tint = Color.White)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 64.dp, bottom = 84.dp, start = 16.dp, end = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = workingBitmap
                if (loading) {
                    CircularProgressIndicator(color = Color.White)
                } else if (bmp == null) {
                    Text("Could not load photo", color = Color.White)
                } else {
                    InteractiveCropArea(
                        bitmap = bmp,
                        cropLeft = cropLeft,
                        cropTop = cropTop,
                        cropRight = (cropLeft + cropSizeFracX).coerceAtMost(1f),
                        cropBottom = (cropTop + cropSizeFracY).coerceAtMost(1f),
                        lockSquare = true,
                        circularMask = true,
                        onCropChanged = { l, t, r, b ->
                            cropLeft = l
                            cropTop = t
                            cropSizeFracX = (r - l).coerceAtLeast(0.12f)
                            cropSizeFracY = (b - t).coerceAtLeast(0.12f)
                        }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Cancel", color = Color.White)
                }
                Button(
                    onClick = {
                        val bmp = workingBitmap ?: return@Button
                        val cropped = MediaUtils.cropBitmapNormalized(
                            bmp,
                            cropLeft,
                            cropTop,
                            (cropLeft + cropSizeFracX).coerceAtMost(1f),
                            (cropTop + cropSizeFracY).coerceAtMost(1f)
                        )
                        onCropped(cropped)
                    },
                    enabled = workingBitmap != null,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("avatar_crop_save"),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Photo")
                }
            }
        }
    }
}

@Composable
fun ImageReviewEditorDialog(
    initialUris: List<Uri>,
    onDismiss: () -> Unit,
    onSend: (List<PreparedPhotoSend>) -> Unit
) {
    val context = LocalContext.current
    val items = remember { mutableStateListOf<EditedPhotoItem>() }
    var activeIndex by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var activeTool by remember { mutableStateOf(EditorTool.NONE) }
    var selectedDrawColor by remember { mutableStateOf(DRAW_PALETTE.first()) }
    var livePoints by remember { mutableStateOf<List<NormPoint>>(emptyList()) }

    // Crop box state for active item when activeTool == CROP
    var cropLeft by remember { mutableStateOf(0.08f) }
    var cropTop by remember { mutableStateOf(0.08f) }
    var cropRight by remember { mutableStateOf(0.92f) }
    var cropBottom by remember { mutableStateOf(0.92f) }

    LaunchedEffect(initialUris) {
        loading = true
        items.clear()
        initialUris.forEach { uri ->
            val bmp = MediaUtils.loadEditableBitmap(context, uri, maxDimension = 1800)
            if (bmp != null) {
                items.add(EditedPhotoItem(uri = uri, bitmap = bmp))
            }
        }
        activeIndex = 0
        loading = false
        if (items.isEmpty()) onDismiss()
    }

    val currentItem = items.getOrNull(activeIndex)

    fun resetCropRect() {
        cropLeft = 0.08f
        cropTop = 0.08f
        cropRight = 0.92f
        cropBottom = 0.92f
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            if (loading || currentItem == null) {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Top WhatsApp-style editor toolbar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("editor_close_button")) {
                            Icon(Icons.Default.Close, contentDescription = "Close editor", tint = Color.White)
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // HD toggle pill
                            Surface(
                                shape = CircleShape,
                                color = if (currentItem.isHd) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        items[activeIndex] = currentItem.copy(isHd = !currentItem.isHd)
                                    }
                                    .testTag("editor_hd_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Hd,
                                        contentDescription = "HD quality",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (currentItem.isHd) "HD ON" else "HD",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // View-Once toggle pill
                            Surface(
                                shape = CircleShape,
                                color = if (currentItem.isViewOnce) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        items[activeIndex] = currentItem.copy(isViewOnce = !currentItem.isViewOnce)
                                    }
                                    .testTag("editor_view_once_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        Icons.Default.LooksOne,
                                        contentDescription = "View once",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (currentItem.isViewOnce) "Once ON" else "Once",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Crop button
                            IconButton(
                                onClick = {
                                    if (activeTool == EditorTool.CROP) {
                                        activeTool = EditorTool.NONE
                                    } else {
                                        resetCropRect()
                                        activeTool = EditorTool.CROP
                                    }
                                },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (activeTool == EditorTool.CROP) MaterialTheme.colorScheme.primary else Color.Transparent)
                                    .testTag("editor_crop_button")
                            ) {
                                Icon(Icons.Default.Crop, contentDescription = "Crop", tint = Color.White)
                            }

                            // Rotate button
                            IconButton(
                                onClick = {
                                    val rotated = MediaUtils.rotateBitmap90(currentItem.bitmap)
                                    val rotatedStrokes = currentItem.strokes.map { stroke ->
                                        stroke.copy(points = stroke.points.map { p -> NormPoint(1f - p.y, p.x) })
                                    }
                                    items[activeIndex] = currentItem.copy(bitmap = rotated, strokes = rotatedStrokes)
                                    resetCropRect()
                                },
                                modifier = Modifier.testTag("editor_rotate_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90°", tint = Color.White)
                            }

                            // Mark / Draw button
                            IconButton(
                                onClick = {
                                    activeTool = if (activeTool == EditorTool.DRAW) EditorTool.NONE else EditorTool.DRAW
                                },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (activeTool == EditorTool.DRAW) MaterialTheme.colorScheme.primary else Color.Transparent)
                                    .testTag("editor_draw_button")
                            ) {
                                Icon(Icons.Default.Draw, contentDescription = "Draw or mark", tint = Color.White)
                            }

                            if (activeTool == EditorTool.DRAW && currentItem.strokes.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        items[activeIndex] = currentItem.copy(strokes = currentItem.strokes.dropLast(1))
                                    },
                                    modifier = Modifier.testTag("editor_undo_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo mark", tint = Color.White)
                                }
                            }
                        }
                    }

                    // Active tool secondary bar (Draw colors or Crop apply)
                    if (activeTool == EditorTool.DRAW) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DRAW_PALETTE.forEach { color ->
                                val selected = selectedDrawColor == color
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp)
                                        .size(if (selected) 30.dp else 24.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = Color.White,
                                            shape = CircleShape
                                        )
                                        .clickable { selectedDrawColor = color }
                                )
                            }
                        }
                    } else if (activeTool == EditorTool.CROP) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val croppedBase = renderStrokesOntoBitmap(currentItem.bitmap, currentItem.strokes)
                                    val cropped = MediaUtils.cropBitmapNormalized(
                                        croppedBase,
                                        cropLeft,
                                        cropTop,
                                        cropRight,
                                        cropBottom
                                    )
                                    items[activeIndex] = currentItem.copy(bitmap = cropped, strokes = emptyList())
                                    activeTool = EditorTool.NONE
                                },
                                label = { Text("Apply Crop", fontWeight = FontWeight.SemiBold) },
                                leadingIcon = { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    labelColor = Color.White,
                                    iconColor = Color.White
                                )
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            TextButton(onClick = { activeTool = EditorTool.NONE }) {
                                Text("Done", color = Color.White)
                            }
                        }
                    }

                    // Center Photo Preview / Crop / Draw Canvas
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (activeTool == EditorTool.CROP) {
                            val bakedForCrop = remember(currentItem.bitmap, currentItem.strokes) {
                                if (currentItem.strokes.isEmpty()) currentItem.bitmap
                                else renderStrokesOntoBitmap(currentItem.bitmap, currentItem.strokes)
                            }
                            InteractiveCropArea(
                                bitmap = bakedForCrop,
                                cropLeft = cropLeft,
                                cropTop = cropTop,
                                cropRight = cropRight,
                                cropBottom = cropBottom,
                                lockSquare = false,
                                circularMask = false,
                                onCropChanged = { l, t, r, b ->
                                    cropLeft = l
                                    cropTop = t
                                    cropRight = r
                                    cropBottom = b
                                }
                            )
                        } else {
                            DrawableImageStage(
                                bitmap = currentItem.bitmap,
                                strokes = currentItem.strokes,
                                livePoints = livePoints,
                                liveColor = selectedDrawColor,
                                drawEnabled = activeTool == EditorTool.DRAW,
                                onStrokeStart = { pt -> livePoints = listOf(pt) },
                                onStrokeMove = { pt -> livePoints = livePoints + pt },
                                onStrokeEnd = {
                                    if (livePoints.size >= 2) {
                                        items[activeIndex] = currentItem.copy(
                                            strokes = currentItem.strokes + DrawStroke(
                                                color = selectedDrawColor,
                                                widthRatio = 0.012f,
                                                points = livePoints
                                            )
                                        )
                                    }
                                    livePoints = emptyList()
                                }
                            )
                        }
                    }

                    // Thumbnail strip if multiple photos
                    if (items.size > 1) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            itemsIndexed(items) { idx, item ->
                                val selected = idx == activeIndex
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            activeTool = EditorTool.NONE
                                            activeIndex = idx
                                        }
                                ) {
                                    Image(
                                        bitmap = item.bitmap.asImageBitmap(),
                                        contentDescription = "Photo ${idx + 1}",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                        }
                    }

                    // Bottom WhatsApp-style caption + Send button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = currentItem.caption,
                            onValueChange = { next ->
                                if (next.length <= 1000) {
                                    items[activeIndex] = currentItem.copy(caption = next)
                                }
                            },
                            placeholder = { Text("Add a caption…", color = Color.White.copy(alpha = 0.65f)) },
                            maxLines = 3,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedContainerColor = Color.White.copy(alpha = 0.14f),
                                unfocusedContainerColor = Color.White.copy(alpha = 0.12f),
                                focusedBorderColor = Color.White.copy(alpha = 0.35f),
                                unfocusedBorderColor = Color.White.copy(alpha = 0.20f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_caption_input")
                        )

                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable {
                                    val prepared = items.map { item ->
                                        val finalBmp = renderStrokesOntoBitmap(item.bitmap, item.strokes)
                                        PreparedPhotoSend(
                                            bitmap = finalBmp,
                                            caption = item.caption.trim(),
                                            isHd = item.isHd,
                                            isViewOnce = item.isViewOnce
                                        )
                                    }
                                    onSend(prepared)
                                }
                                .testTag("editor_send_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send photo",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawableImageStage(
    bitmap: Bitmap,
    strokes: List<DrawStroke>,
    livePoints: List<NormPoint>,
    liveColor: Color,
    drawEnabled: Boolean,
    onStrokeStart: (NormPoint) -> Unit,
    onStrokeMove: (NormPoint) -> Unit,
    onStrokeEnd: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val maxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val maxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val bmpAspect = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)
        val boxAspect = maxW / maxH

        val (renderW, renderH) = if (bmpAspect > boxAspect) {
            maxW to (maxW / bmpAspect)
        } else {
            (maxH * bmpAspect) to maxH
        }
        val wDp = with(density) { renderW.toDp() }
        val hDp = with(density) { renderH.toDp() }

        Box(
            modifier = Modifier
                .size(wDp, hDp)
                .clip(RoundedCornerShape(12.dp))
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Editable photo",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds
            )
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (drawEnabled) {
                            Modifier.pointerInput(bitmap, drawEnabled) {
                                detectDragGestures(
                                    onDragStart = { pos ->
                                        onStrokeStart(
                                            NormPoint(
                                                (pos.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                (pos.y / size.height.toFloat()).coerceIn(0f, 1f)
                                            )
                                        )
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        onStrokeMove(
                                            NormPoint(
                                                (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                            )
                                        )
                                    },
                                    onDragEnd = onStrokeEnd,
                                    onDragCancel = onStrokeEnd
                                )
                            }
                        } else Modifier
                    )
            ) {
                val baseStrokePx = minOf(size.width, size.height) * 0.012f
                strokes.forEach { s ->
                    drawNormalizedPath(s.points, s.color, (minOf(size.width, size.height) * s.widthRatio).coerceAtLeast(4f))
                }
                if (livePoints.isNotEmpty()) {
                    drawNormalizedPath(livePoints, liveColor, baseStrokePx.coerceAtLeast(4f))
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNormalizedPath(
    points: List<NormPoint>,
    color: Color,
    strokeWidthPx: Float
) {
    if (points.isEmpty()) return
    val path = Path()
    points.forEachIndexed { idx, pt ->
        val x = pt.x * size.width
        val y = pt.y * size.height
        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

@Composable
private fun InteractiveCropArea(
    bitmap: Bitmap,
    cropLeft: Float,
    cropTop: Float,
    cropRight: Float,
    cropBottom: Float,
    lockSquare: Boolean,
    circularMask: Boolean,
    onCropChanged: (Float, Float, Float, Float) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val maxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val maxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val bmpAspect = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)
        val boxAspect = maxW / maxH
        val (renderW, renderH) = if (bmpAspect > boxAspect) {
            maxW to (maxW / bmpAspect)
        } else {
            (maxH * bmpAspect) to maxH
        }
        val wDp = with(density) { renderW.toDp() }
        val hDp = with(density) { renderH.toDp() }

        var dragTarget by remember { mutableStateOf(CropDragTarget.NONE) }
        var curL by remember(cropLeft) { mutableStateOf(cropLeft) }
        var curT by remember(cropTop) { mutableStateOf(cropTop) }
        var curR by remember(cropRight) { mutableStateOf(cropRight) }
        var curB by remember(cropBottom) { mutableStateOf(cropBottom) }

        Box(modifier = Modifier.size(wDp, hDp)) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Crop preview",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds
            )
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(bitmap, lockSquare) {
                        val hitRadius = 56f
                        detectDragGestures(
                            onDragStart = { start ->
                                val lPx = curL * size.width
                                val tPx = curT * size.height
                                val rPx = curR * size.width
                                val bPx = curB * size.height
                                dragTarget = when {
                                    abs(start.x - lPx) < hitRadius && abs(start.y - tPx) < hitRadius -> CropDragTarget.TL
                                    abs(start.x - rPx) < hitRadius && abs(start.y - tPx) < hitRadius -> CropDragTarget.TR
                                    abs(start.x - lPx) < hitRadius && abs(start.y - bPx) < hitRadius -> CropDragTarget.BL
                                    abs(start.x - rPx) < hitRadius && abs(start.y - bPx) < hitRadius -> CropDragTarget.BR
                                    start.x in lPx..rPx && start.y in tPx..bPx -> CropDragTarget.MOVE
                                    else -> CropDragTarget.NONE
                                }
                            },
                            onDragEnd = { dragTarget = CropDragTarget.NONE },
                            onDragCancel = { dragTarget = CropDragTarget.NONE },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val dx = dragAmount.x / size.width.toFloat().coerceAtLeast(1f)
                                val dy = dragAmount.y / size.height.toFloat().coerceAtLeast(1f)
                                val minSpan = 0.16f
                                when (dragTarget) {
                                    CropDragTarget.MOVE -> {
                                        val w = curR - curL
                                        val h = curB - curT
                                        val nl = (curL + dx).coerceIn(0f, 1f - w)
                                        val nt = (curT + dy).coerceIn(0f, 1f - h)
                                        curL = nl
                                        curT = nt
                                        curR = nl + w
                                        curB = nt + h
                                    }
                                    CropDragTarget.TL -> {
                                        if (lockSquare) {
                                            val sidePx = minOf(
                                                (curR - (curL + dx)) * size.width,
                                                (curB - (curT + dy)) * size.height
                                            ).coerceAtLeast(minOf(size.width, size.height) * minSpan)
                                                .coerceAtMost(minOf(curR * size.width, curB * size.height))
                                            curL = curR - sidePx / size.width
                                            curT = curB - sidePx / size.height
                                        } else {
                                            curL = (curL + dx).coerceIn(0f, curR - minSpan)
                                            curT = (curT + dy).coerceIn(0f, curB - minSpan)
                                        }
                                    }
                                    CropDragTarget.TR -> {
                                        if (lockSquare) {
                                            val sidePx = minOf(
                                                ((curR + dx) - curL) * size.width,
                                                (curB - (curT + dy)) * size.height
                                            ).coerceAtLeast(minOf(size.width, size.height) * minSpan)
                                                .coerceAtMost(minOf((1f - curL) * size.width, curB * size.height))
                                            curR = curL + sidePx / size.width
                                            curT = curB - sidePx / size.height
                                        } else {
                                            curR = (curR + dx).coerceIn(curL + minSpan, 1f)
                                            curT = (curT + dy).coerceIn(0f, curB - minSpan)
                                        }
                                    }
                                    CropDragTarget.BL -> {
                                        if (lockSquare) {
                                            val sidePx = minOf(
                                                (curR - (curL + dx)) * size.width,
                                                ((curB + dy) - curT) * size.height
                                            ).coerceAtLeast(minOf(size.width, size.height) * minSpan)
                                                .coerceAtMost(minOf(curR * size.width, (1f - curT) * size.height))
                                            curL = curR - sidePx / size.width
                                            curB = curT + sidePx / size.height
                                        } else {
                                            curL = (curL + dx).coerceIn(0f, curR - minSpan)
                                            curB = (curB + dy).coerceIn(curT + minSpan, 1f)
                                        }
                                    }
                                    CropDragTarget.BR -> {
                                        if (lockSquare) {
                                            val sidePx = minOf(
                                                ((curR + dx) - curL) * size.width,
                                                ((curB + dy) - curT) * size.height
                                            ).coerceAtLeast(minOf(size.width, size.height) * minSpan)
                                                .coerceAtMost(minOf((1f - curL) * size.width, (1f - curT) * size.height))
                                            curR = curL + sidePx / size.width
                                            curB = curT + sidePx / size.height
                                        } else {
                                            curR = (curR + dx).coerceIn(curL + minSpan, 1f)
                                            curB = (curB + dy).coerceIn(curT + minSpan, 1f)
                                        }
                                    }
                                    CropDragTarget.NONE -> Unit
                                }
                                onCropChanged(curL, curT, curR, curB)
                            }
                        )
                    }
            ) {
                val l = curL * size.width
                val t = curT * size.height
                val r = curR * size.width
                val b = curB * size.height
                val shade = Color.Black.copy(alpha = 0.56f)

                // Darken outside crop box
                drawRect(shade, Offset.Zero, Size(size.width, t))
                drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
                drawRect(shade, Offset(0f, t), Size(l, b - t))
                drawRect(shade, Offset(r, t), Size(size.width - r, b - t))

                // Border & grid
                drawRect(
                    color = Color.White,
                    topLeft = Offset(l, t),
                    size = Size(r - l, b - t),
                    style = Stroke(width = 3f)
                )
                if (circularMask) {
                    drawOval(
                        color = Color.White.copy(alpha = 0.85f),
                        topLeft = Offset(l, t),
                        size = Size(r - l, b - t),
                        style = Stroke(width = 2.5f)
                    )
                }
                // Corner handles
                val handleRadius = 11f
                listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { pt ->
                    drawCircle(color = Color.White, radius = handleRadius, center = pt)
                }
            }
        }
    }
}

private fun renderStrokesOntoBitmap(base: Bitmap, strokes: List<DrawStroke>): Bitmap {
    if (strokes.isEmpty()) return base
    val out = base.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = AndroidCanvas(out)
    val minSide = minOf(out.width, out.height).toFloat()
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
    }
    strokes.forEach { s ->
        if (s.points.isEmpty()) return@forEach
        paint.color = s.color.toArgb()
        paint.strokeWidth = (minSide * s.widthRatio).coerceAtLeast(6f)
        val path = AndroidPath()
        s.points.forEachIndexed { idx, p ->
            val x = p.x * out.width
            val y = p.y * out.height
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, paint)
    }
    return out
}
