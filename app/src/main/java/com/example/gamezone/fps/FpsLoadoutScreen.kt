package com.example.gamezone.fps

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/**
 * DataStore-backed Loadout customization screen for Strike Zone 3D:
 * primary weapon, secondary sidearm, always-equipped melee knife, and live crosshair preview.
 */
@Composable
fun FpsLoadoutScreen(
    currentUid: String = "",
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { FpsSettingsStore(context.applicationContext) }
    val repo = remember(context) { FpsRepository(context.applicationContext) }
    val loadout by store.loadoutFlow.collectAsStateWithLifecycle(initialValue = FpsLoadout())
    val statsFlow = remember(currentUid) {
        if (currentUid.isNotBlank()) repo.observeMyStats(currentUid) else kotlinx.coroutines.flow.flowOf(null)
    }
    val stats by statsFlow.collectAsStateWithLifecycle(initialValue = null)
    val playerLevel = (stats?.level ?: 1).coerceAtLeast(1)

    fun updateLoadout(next: FpsLoadout) {
        scope.launch { store.saveLoadout(next) }
    }

    val bgBrush = Brush.verticalGradient(
        listOf(Color(0xFF070C18), Color(0xFF13223D), Color(0xFF0B1120))
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("fps_loadout_back")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Weapon Loadout", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Level $playerLevel • Saved for TDM, CTF & FFA", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Live Crosshair Preview & Color Picker
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF0F172A),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, loadout.crosshairColor.color.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.ColorLens, contentDescription = null, tint = loadout.crosshairColor.color, modifier = Modifier.size(18.dp))
                                Text("CROSSHAIR COLOR", color = Color(0xFFCBD5E1), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                Spacer(modifier = Modifier.weight(1f))
                                Text(loadout.crosshairColor.label.uppercase(), color = loadout.crosshairColor.color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            // Live preview box simulating sandstone background contrast
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(82.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.linearGradient(listOf(Color(0xFF3A3229), Color(0xFF6B5B4A), Color(0xFF28221B)))
                                    )
                                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(64.dp)) {
                                    val cx = size.width * 0.5f
                                    val cy = size.height * 0.5f
                                    val gap = 8f
                                    val len = 14f
                                    val c = loadout.crosshairColor.color
                                    drawLine(c, Offset(cx - gap - len, cy), Offset(cx - gap, cy), 3.4f, StrokeCap.Round)
                                    drawLine(c, Offset(cx + gap, cy), Offset(cx + gap + len, cy), 3.4f, StrokeCap.Round)
                                    drawLine(c, Offset(cx, cy - gap - len), Offset(cx, cy - gap), 3.4f, StrokeCap.Round)
                                    drawLine(c, Offset(cx, cy + gap), Offset(cx, cy + gap + len), 3.4f, StrokeCap.Round)
                                    drawCircle(c, 2.5f, Offset(cx, cy))
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                FpsCrosshairColor.entries.forEach { preset ->
                                    val selected = loadout.crosshairColor == preset
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable { updateLoadout(loadout.copy(crosshairColor = preset)) }
                                            .testTag("fps_crosshair_${preset.key.lowercase()}")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(preset.color)
                                                .border(
                                                    width = if (selected) 3.dp else 1.dp,
                                                    color = if (selected) Color.White else Color.Black.copy(alpha = 0.45f),
                                                    shape = CircleShape
                                                )
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = "${preset.label} selected",
                                                    tint = if (preset == FpsCrosshairColor.WHITE || preset == FpsCrosshairColor.AMBER) Color(0xFF0F172A) else Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Primary Weapon Selection
                item {
                    SectionLabel("PRIMARY WEAPON")
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FpsWeapon.primaryOptions.forEach { wep ->
                            WeaponStatCard(
                                weapon = wep,
                                selected = loadout.primaryWeapon == wep,
                                badge = if (loadout.primaryWeapon == wep) "EQUIPPED" else wep.shortName,
                                accent = Color(0xFFF59E0B),
                                onClick = { updateLoadout(loadout.copy(primaryWeapon = wep)) },
                                testTag = "fps_loadout_primary_${wep.shortName.lowercase()}"
                            )
                        }
                    }
                }

                // Secondary Weapon Selection
                item {
                    SectionLabel("SECONDARY SIDEARM")
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FpsWeapon.secondaryOptions.forEach { wep ->
                            WeaponStatCard(
                                weapon = wep,
                                selected = loadout.secondaryWeapon == wep,
                                badge = "EQUIPPED",
                                accent = Color(0xFF38BDF8),
                                onClick = { updateLoadout(loadout.copy(secondaryWeapon = wep)) },
                                testTag = "fps_loadout_secondary_${wep.shortName.lowercase()}"
                            )
                        }
                    }
                }

                // Melee Slot (Always Equipped)
                item {
                    SectionLabel("MELEE SLOT")
                }
                item {
                    WeaponStatCard(
                        weapon = FpsWeapon.KNIFE,
                        selected = true,
                        badge = "ALWAYS ON",
                        accent = Color(0xFF10B981),
                        onClick = { },
                        testTag = "fps_loadout_melee_knife"
                    )
                }

                // Level-unlocked Weapon Attachments
                item {
                    SectionLabel("ATTACHMENTS (LEVEL UNLOCKS)")
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FpsAttachmentId.entries.forEach { att ->
                            val unlocked = att.isUnlocked(playerLevel)
                            val active = when (att) {
                                FpsAttachmentId.EXT_MAG -> loadout.extendedMagEnabled
                                FpsAttachmentId.SILENCER -> loadout.silencerEnabled
                                FpsAttachmentId.SCOPE -> loadout.scopeEnabled
                            } && unlocked
                            AttachmentCard(
                                attachment = att,
                                unlocked = unlocked,
                                equipped = active,
                                onToggle = {
                                    if (!unlocked) {
                                        Toast.makeText(
                                            context,
                                            "Reach Level ${att.unlockLevel} to unlock ${att.label}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        val next = when (att) {
                                            FpsAttachmentId.EXT_MAG -> loadout.copy(extendedMagEnabled = !loadout.extendedMagEnabled)
                                            FpsAttachmentId.SILENCER -> loadout.copy(silencerEnabled = !loadout.silencerEnabled)
                                            FpsAttachmentId.SCOPE -> loadout.copy(scopeEnabled = !loadout.scopeEnabled)
                                        }
                                        updateLoadout(next)
                                    }
                                }
                            )
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = {
                            Toast.makeText(context, "Loadout saved!", Toast.LENGTH_SHORT).show()
                            onBack()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF0F172A)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("fps_loadout_done")
                    ) {
                        Text("Save & Return", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = Color(0xFFFDE047),
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
    )
}

@Composable
private fun WeaponStatCard(
    weapon: FpsWeapon,
    selected: Boolean,
    badge: String,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val dmgFrac = ((weapon.damage * weapon.pellets).toFloat() / 120f).coerceIn(0.1f, 1f)
    val rpmFrac = ((1200f - weapon.fireIntervalMs.coerceIn(60L, 1180L)) / 1140f).coerceIn(0.12f, 1f)
    val rangeFrac = (weapon.maxRange / 160f).coerceIn(0.08f, 1f)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else Color(0xFF0F172A),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (selected) 1.6.dp else 1.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(weapon.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    val detail = if (weapon.isMelee) {
                        "Close-range slash • +Speed boost"
                    } else {
                        "Mag ${weapon.magSize} • Reload ${"%.1f".format(weapon.reloadMs / 1000f)}s • HS x${weapon.headshotMultiplier}"
                    }
                    Text(detail, color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Surface(
                    shape = CircleShape,
                    color = if (selected) accent else Color(0xFF1E293B)
                ) {
                    Text(
                        text = badge,
                        color = if (selected) Color(0xFF0F172A) else Color(0xFFCBD5E1),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatMiniBar("DMG", dmgFrac, Color(0xFFEF4444), Modifier.weight(1f))
                StatMiniBar("FIRE", rpmFrac, Color(0xFFF59E0B), Modifier.weight(1f))
                StatMiniBar("RANGE", rangeFrac, Color(0xFF38BDF8), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatMiniBar(label: String, value: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = Color(0xFF94A3B8), fontSize = 9.sp, fontWeight = FontWeight.Bold)
        LinearProgressIndicator(
            progress = { value },
            color = color,
            trackColor = Color(0xFF1E293B),
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
        )
    }
}

@Composable
private fun AttachmentCard(
    attachment: FpsAttachmentId,
    unlocked: Boolean,
    equipped: Boolean,
    onToggle: () -> Unit
) {
    val accent = if (equipped) Color(0xFF38BDF8) else Color(0xFFF59E0B)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = when {
            equipped -> Color(0xFF38BDF8).copy(alpha = 0.16f)
            !unlocked -> Color(0xFF0F172A).copy(alpha = 0.65f)
            else -> Color(0xFF0F172A)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (equipped) 1.5.dp else 1.dp,
                color = when {
                    equipped -> Color(0xFF38BDF8)
                    !unlocked -> Color.White.copy(alpha = 0.08f)
                    else -> Color.White.copy(alpha = 0.14f)
                },
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onToggle)
            .testTag("fps_attachment_${attachment.key.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (unlocked) accent.copy(alpha = 0.18f) else Color(0xFF1E293B))
            ) {
                Icon(
                    imageVector = if (unlocked) Icons.Default.Tune else Icons.Default.Lock,
                    contentDescription = if (unlocked) attachment.label else "Locked until level ${attachment.unlockLevel}",
                    tint = if (unlocked) accent else Color(0xFF64748B),
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attachment.label,
                    color = if (unlocked) Color.White else Color(0xFF94A3B8),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = attachment.description,
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )
            }
            Surface(
                shape = CircleShape,
                color = when {
                    equipped -> Color(0xFF38BDF8)
                    !unlocked -> Color(0xFF1E293B)
                    else -> Color(0xFF334155)
                }
            ) {
                Text(
                    text = when {
                        equipped -> "ON"
                        !unlocked -> "LV ${attachment.unlockLevel}"
                        else -> "OFF"
                    },
                    color = if (equipped) Color(0xFF0F172A) else Color(0xFFE2E8F0),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
