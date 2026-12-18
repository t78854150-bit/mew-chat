package com.example.world

import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.random.Random

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvatarCustomizerScreen(
    initialConfig: WorldAvatarConfig,
    onSave: (WorldAvatarConfig) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var draft by remember(initialConfig) { mutableStateOf(initialConfig) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var previewYaw by remember { mutableFloatStateOf(20f) }

    val previewRenderer = remember { WorldGlRenderer(previewOnly = true) }
    val glSurfaceView = remember(context) {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(WorldEglConfigChooser())
            preserveEGLContextOnPause = true
            setRenderer(previewRenderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    LaunchedEffect(draft, previewYaw) {
        previewRenderer.updatePreviewAvatar(draft)
        previewRenderer.previewYawDeg = previewYaw
    }

    DisposableEffect(lifecycleOwner, glSurfaceView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glSurfaceView.onResume()
                Lifecycle.Event.ON_PAUSE -> glSurfaceView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glSurfaceView.onPause()
        }
    }

    BackHandler(onBack = onBack)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .displayCutoutPadding()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val isLandscape = maxWidth > maxHeight

        val previewPane: @Composable (Modifier) -> Unit = { paneMod ->
            Box(
                modifier = paneMod
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            previewYaw = (previewYaw + dragAmount * 0.7f) % 360f
                        }
                    }
                    .testTag("avatar_studio_gl_preview")
            ) {
                AndroidView(
                    factory = { glSurfaceView },
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                ) {
                    Text(
                        text = "⟷ Swipe to turn 360°",
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        val headerBar: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("avatar_studio_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "3D Character Studio",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Drag 3D preview to rotate • Customize face to shoes",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }
                IconButton(
                    onClick = {
                        draft = WorldAvatarConfig(
                            skinToneIndex = Random.nextInt(WorldAvatarPalette.skinTones.size),
                            headShape = HeadShape.entries.random(),
                            eyeStyle = EyeStyle.entries.random(),
                            eyeColorHex = WorldAvatarPalette.eyeColors.random(),
                            browStyle = BrowStyle.entries.random(),
                            mouthStyle = MouthStyle.entries.random(),
                            blushEnabled = Random.nextBoolean(),
                            hairStyle = HairStyle.entries.random(),
                            hairColorHex = WorldAvatarPalette.hairColors.random(),
                            hatStyle = HatStyle.entries.random(),
                            hatColorHex = WorldAvatarPalette.outfitColors.random(),
                            glassesStyle = GlassesStyle.entries.random(),
                            outfitStyle = OutfitStyle.entries.random(),
                            shirtColorHex = WorldAvatarPalette.outfitColors.random(),
                            pantsColorHex = WorldAvatarPalette.pantsColors.random(),
                            shoesColorHex = WorldAvatarPalette.shoeColors.random(),
                            bodyScale = 0.94f + Random.nextFloat() * 0.16f
                        )
                    },
                    modifier = Modifier.testTag("avatar_studio_random_button")
                ) {
                    Icon(Icons.Default.Casino, contentDescription = "Randomize avatar", tint = Color(0xFFFDE047))
                }
            }
        }

        val tabs = listOf("Face", "Hair & Hat", "Outfit & Body")
        val controlsBody: @Composable (Modifier) -> Unit = { colMod ->
            Column(
                modifier = colMod
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            when (selectedTab) {
                0 -> {
                    ColorPaletteSection(
                        title = "Skin Tone",
                        colors = WorldAvatarPalette.skinTones,
                        selectedColor = draft.skinHex(),
                        onSelectIndex = { idx -> draft = draft.copy(skinToneIndex = idx) }
                    )
                    EnumChipSection(
                        title = "Head Shape",
                        entries = HeadShape.entries,
                        selected = draft.headShape,
                        labelOf = { it.labelEn },
                        onSelect = { draft = draft.copy(headShape = it) }
                    )
                    EnumChipSection(
                        title = "Eye Style",
                        entries = EyeStyle.entries,
                        selected = draft.eyeStyle,
                        labelOf = { it.labelEn },
                        onSelect = { draft = draft.copy(eyeStyle = it) }
                    )
                    ColorPaletteSection(
                        title = "Eye Color",
                        colors = WorldAvatarPalette.eyeColors,
                        selectedColor = draft.eyeColorHex,
                        onSelectColor = { hex -> draft = draft.copy(eyeColorHex = hex) }
                    )
                    EnumChipSection(
                        title = "Eyebrows",
                        entries = BrowStyle.entries,
                        selected = draft.browStyle,
                        labelOf = { it.labelEn },
                        onSelect = { draft = draft.copy(browStyle = it) }
                    )
                    EnumChipSection(
                        title = "Mouth / Expression",
                        entries = MouthStyle.entries,
                        selected = draft.mouthStyle,
                        labelOf = { it.labelEn },
                        onSelect = { draft = draft.copy(mouthStyle = it) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Rosy Cheeks / Blush", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Switch(
                            checked = draft.blushEnabled,
                            onCheckedChange = { draft = draft.copy(blushEnabled = it) },
                            modifier = Modifier.testTag("avatar_blush_switch")
                        )
                    }
                }
                1 -> {
                    EnumChipSection(
                        title = "Hairstyle",
                        entries = HairStyle.entries,
                        selected = draft.hairStyle,
                        labelOf = { it.labelEn },
                        onSelect = { draft = draft.copy(hairStyle = it) }
                    )
                    ColorPaletteSection(
                        title = "Hair Color",
                        colors = WorldAvatarPalette.hairColors,
                        selectedColor = draft.hairColorHex,
                        onSelectColor = { hex -> draft = draft.copy(hairColorHex = hex) }
                    )
                    EnumChipSection(
                        title = "Hat / Headgear",
                        entries = HatStyle.entries,
                        selected = draft.hatStyle,
                        labelOf = { it.labelEn },
                        onSelect = { draft = draft.copy(hatStyle = it) }
                    )
                    if (draft.hatStyle != HatStyle.NONE && draft.hatStyle != HatStyle.CROWN) {
                        ColorPaletteSection(
                            title = "Hat Color",
                            colors = WorldAvatarPalette.outfitColors,
                            selectedColor = draft.hatColorHex,
                            onSelectColor = { hex -> draft = draft.copy(hatColorHex = hex) }
                        )
                    }
                    EnumChipSection(
                        title = "Glasses",
                        entries = GlassesStyle.entries,
                        selected = draft.glassesStyle,
                        labelOf = { it.labelEn },
                        onSelect = { draft = draft.copy(glassesStyle = it) }
                    )
                }
                else -> {
                    EnumChipSection(
                        title = "Outfit Style",
                        entries = OutfitStyle.entries,
                        selected = draft.outfitStyle,
                        labelOf = { it.labelEn },
                        onSelect = { draft = draft.copy(outfitStyle = it) }
                    )
                    ColorPaletteSection(
                        title = "Top / Shirt Color",
                        colors = WorldAvatarPalette.outfitColors,
                        selectedColor = draft.shirtColorHex,
                        onSelectColor = { hex -> draft = draft.copy(shirtColorHex = hex) }
                    )
                    ColorPaletteSection(
                        title = "Pants Color",
                        colors = WorldAvatarPalette.pantsColors,
                        selectedColor = draft.pantsColorHex,
                        onSelectColor = { hex -> draft = draft.copy(pantsColorHex = hex) }
                    )
                    ColorPaletteSection(
                        title = "Shoes Color",
                        colors = WorldAvatarPalette.shoeColors,
                        selectedColor = draft.shoesColorHex,
                        onSelectColor = { hex -> draft = draft.copy(shoesColorHex = hex) }
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Character Height / Size (${(draft.bodyScale * 100).toInt()}%)",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Slider(
                            value = draft.bodyScale,
                            onValueChange = { draft = draft.copy(bodyScale = it) },
                            valueRange = 0.86f..1.16f,
                            modifier = Modifier.testTag("avatar_scale_slider")
                        )
                    }
                }
            }
        }
        }

        val saveFooter: @Composable () -> Unit = {
            Surface(
                color = Color(0xFF1E293B),
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = { onSave(draft) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp)
                            .height(50.dp)
                            .testTag("avatar_studio_save_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save & Update 3D Avatar", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        val tabBar: @Composable () -> Unit = {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF1E293B),
                contentColor = Color.White
            ) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, fontWeight = FontWeight.SemiBold) },
                        modifier = Modifier.testTag("avatar_tab_$idx")
                    )
                }
            }
        }

        if (isLandscape) {
            Column(modifier = Modifier.fillMaxSize()) {
                headerBar()
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    previewPane(Modifier.weight(0.40f).fillMaxHeight())
                    Column(modifier = Modifier.weight(0.60f).fillMaxHeight()) {
                        tabBar()
                        controlsBody(Modifier.weight(1f).fillMaxWidth())
                        saveFooter()
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                headerBar()
                previewPane(Modifier.fillMaxWidth().height(250.dp))
                tabBar()
                controlsBody(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                )
                saveFooter()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> EnumChipSection(
    title: String,
    entries: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Color(0xFFE2E8F0), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            entries.forEach { item ->
                val isSelected = item == selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(item) },
                    label = {
                        Text(
                            text = labelOf(item),
                            color = if (isSelected) Color.White else Color(0xFFCBD5E1),
                            fontSize = 12.sp
                        )
                    },
                    modifier = Modifier.height(48.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPaletteSection(
    title: String,
    colors: List<Int>,
    selectedColor: Int,
    onSelectColor: ((Int) -> Unit)? = null,
    onSelectIndex: ((Int) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Color(0xFFE2E8F0), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            colors.forEachIndexed { idx, hex ->
                val isSelected = hex == selectedColor
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            onSelectIndex?.invoke(idx)
                            onSelectColor?.invoke(hex)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) Color(0xFFFDE047) else Color.White.copy(alpha = 0.4f),
                                shape = CircleShape
                            )
                    )
                }
            }
        }
    }
}
