package com.example.gamezone.fps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

// In-game live settings modal opened from the pause menu; every change persists via DataStore
@Composable
fun FpsSettingsOverlay(
    settings: FpsSettings,
    onUpdate: (FpsSettings) -> Unit,
    onResetDefaults: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0F172A),
            modifier = Modifier
                .widthIn(min = 340.dp, max = 560.dp)
                .padding(horizontal = 18.dp, vertical = 12.dp)
                .border(1.5.dp, Color(0xFF38BDF8), RoundedCornerShape(22.dp))
                .testTag("fps_settings_modal")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "FPS Settings",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black
                    )
                    TextButton(
                        onClick = onResetDefaults,
                        modifier = Modifier.height(48.dp).testTag("fps_settings_reset")
                    ) {
                        Text("Reset", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                }

                // Look sensitivity
                SettingsSliderRow(
                    label = "Look Sensitivity",
                    valueText = String.format(Locale.US, "%.2f", settings.lookSensitivity),
                    value = settings.lookSensitivity,
                    range = 0.08f..0.50f,
                    testTag = "fps_slider_look_sens",
                    onValueChange = { onUpdate(settings.copy(lookSensitivity = it)) }
                )

                // ADS sensitivity
                SettingsSliderRow(
                    label = "ADS / Scope Sensitivity",
                    valueText = String.format(Locale.US, "%.2f", settings.adsSensitivity),
                    value = settings.adsSensitivity,
                    range = 0.04f..0.35f,
                    testTag = "fps_slider_ads_sens",
                    onValueChange = { onUpdate(settings.copy(adsSensitivity = it)) }
                )

                // Field of View
                SettingsSliderRow(
                    label = "Field of View (FOV)",
                    valueText = "${settings.baseFovDeg.toInt()}°",
                    value = settings.baseFovDeg,
                    range = 58f..92f,
                    testTag = "fps_slider_fov",
                    onValueChange = { onUpdate(settings.copy(baseFovDeg = it)) }
                )

                // Graphics quality selector
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Graphics Quality (Shadows & Particles)",
                        color = Color(0xFFE2E8F0),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GraphicsQuality.entries.forEach { q ->
                            val selected = settings.graphicsQuality == q
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) Color(0xFFF59E0B) else Color(0xFF1E293B),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onUpdate(settings.copy(graphicsQuality = q)) }
                                    .testTag("fps_gfx_${q.key.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = q.label,
                                        color = if (selected) Color(0xFF0F172A) else Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Toggles grid (two columns in landscape for compact access)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SettingsToggleRow(
                            label = "Invert Y-Axis",
                            checked = settings.invertY,
                            testTag = "fps_toggle_invert_y",
                            onCheckedChange = { onUpdate(settings.copy(invertY = it)) }
                        )
                        SettingsToggleRow(
                            label = "Left-Handed HUD",
                            checked = settings.leftHanded,
                            testTag = "fps_toggle_left_handed",
                            onCheckedChange = { onUpdate(settings.copy(leftHanded = it)) }
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        SettingsToggleRow(
                            label = "Show FPS Counter",
                            checked = settings.showFps,
                            testTag = "fps_toggle_show_fps",
                            onCheckedChange = { onUpdate(settings.copy(showFps = it)) }
                        )
                        SettingsToggleRow(
                            label = "Haptic Vibration",
                            checked = settings.vibrationEnabled,
                            testTag = "fps_toggle_vibration",
                            onCheckedChange = { onUpdate(settings.copy(vibrationEnabled = it)) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF10B981),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("fps_settings_done")
                ) {
                    Text("Done", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

@Composable
private fun SettingsSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = Color(0xFFE2E8F0), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(valueText, color = Color(0xFFFDE047), fontSize = 12.sp, fontWeight = FontWeight.Black)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFFFDE047),
                activeTrackColor = Color(0xFF38BDF8),
                inactiveTrackColor = Color(0xFF334155)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color(0xFFE2E8F0),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF0F172A),
                checkedTrackColor = Color(0xFF38BDF8),
                uncheckedThumbColor = Color(0xFFCBD5E1),
                uncheckedTrackColor = Color(0xFF334155)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
