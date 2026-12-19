package com.example.gamezone.fps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FpsEngineTest {
    @Test
    fun `map is 96m compound with ramps and spawns`() {
        assertEquals(48f, FpsMap.HALF_SIZE, 0.01f)
        assertTrue(FpsMap.boxes.size >= 30)
        assertTrue(FpsMap.ramps.size >= 4)
        assertEquals(4, FpsMap.alphaSpawns.size)
        assertEquals(4, FpsMap.bravoSpawns.size)
        // Mid north ramp smoothly climbs from 0f to 1.8f
        val midRampH = FpsMap.floorHeightAt(0f, -8.75f, 0.5f)
        assertTrue(midRampH > 0.7f && midRampH < 1.2f)
    }

    @Test
    fun `raycast detects enemy headshot accurately`() {
        val enemy = FpsPlayerState(
            uid = "enemy1",
            name = "Viper",
            team = FpsTeam.BRAVO,
            x = 18f,
            y = 0f,
            z = -12f,
            hp = 100,
            alive = true
        )
        val hit = FpsMap.castShot(
            ox = 18f, oy = 1.62f, oz = -2f,
            dx = 0f, dy = 0f, dz = -1f,
            shooterUid = "me",
            shooterTeam = FpsTeam.ALPHA,
            players = listOf(enemy),
            maxRange = 60f
        )
        assertEquals("enemy1", hit.hitPlayerUid)
        assertTrue(hit.isHeadshot)
    }

    @Test
    fun `player packet and invite codec round trip`() {
        val p = FpsPlayerState(
            uid = "u1",
            name = "Tanjim",
            team = FpsTeam.ALPHA,
            x = -12.5f,
            y = 1.8f,
            z = 22.25f,
            yawDeg = 135.5f,
            pitchDeg = -4.2f,
            hp = 82,
            alive = true,
            weaponId = FpsWeapon.SNIPER.id,
            kills = 5,
            deaths = 1,
            lastShotMs = 123456L
        )
        val decoded = FpsPlayerState.decodePacket("u1", p.encodePacket())
        assertNotNull(decoded)
        assertEquals("Tanjim", decoded!!.name)
        assertEquals(FpsTeam.ALPHA, decoded.team)
        assertEquals(82, decoded.hp)
        assertEquals(FpsWeapon.SNIPER.id, decoded.weaponId)
        assertEquals(5, decoded.kills)

        val invite = FpsInviteCodec.parse(FpsInviteCodec.encode("ZX94KP", "Tanjim", 4))
        assertNotNull(invite)
        assertEquals("ZX94KP", invite!!.roomId)
        assertEquals(4, invite.teamSize)
        assertEquals("Tanjim", invite.hostName)
        assertEquals(15L * 60L * 1000L, FPS_ROOM_AUTO_EXPIRE_MS)
    }
}
