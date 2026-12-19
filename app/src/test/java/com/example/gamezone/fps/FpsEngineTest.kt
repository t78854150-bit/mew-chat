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

    @Test
    fun `bot difficulties pickups cover waypoints and stats math behave properly`() {
        assertTrue(BotDifficulty.HARD.moveSpeed > BotDifficulty.NORMAL.moveSpeed)
        assertTrue(BotDifficulty.NORMAL.moveSpeed > BotDifficulty.EASY.moveSpeed)
        assertTrue(BotDifficulty.HARD.accuracyScale > BotDifficulty.EASY.accuracyScale)
        assertEquals(8, FpsMap.pickupSpots.size)
        assertTrue(FpsMap.pickupSpots.any { it.type == FpsPickupType.HEALTH })
        assertTrue(FpsMap.pickupSpots.any { it.type == FpsPickupType.AMMO })

        val retreat = FpsMap.nearestCoverWaypointAwayFrom(0f, 0f, 20f, 20f)
        // Retreat waypoint should be away from threat (smaller or negative coords relative to threat)
        val distFromThreat = kotlin.math.hypot((retreat.first - 20f).toDouble(), (retreat.second - 20f).toDouble())
        val startDist = kotlin.math.hypot(20.0, 20.0)
        assertTrue(distFromThreat >= startDist * 0.8)

        val stats = FpsStats(
            userId = "u1",
            xp = 1250,
            level = FpsStats.computeLevel(1250),
            kills = 10,
            deaths = 4,
            headshots = 5,
            matchesPlayed = 4,
            matchesWon = 3
        )
        assertEquals(3, stats.level)
        assertEquals(2.5f, stats.kdRatio, 0.01f)
        assertEquals(50, stats.headshotPercent)
        assertEquals(75, stats.winRatePercent)
        assertEquals(0.5f, stats.xpProgress, 0.01f)
    }

    @Test
    fun `modes new weapons loadout daily missions and ffa raycast behave properly`() {
        assertEquals(FpsGameMode.FFA, FpsGameMode.fromKey("FFA"))
        assertEquals(FpsGameMode.GUN_GAME, FpsGameMode.fromKey("gun_game"))
        assertTrue(FpsGameMode.FFA.isFreeForAll)
        assertTrue(FpsGameMode.GUN_GAME.isFreeForAll)
        assertTrue(!FpsGameMode.TDM.isFreeForAll)

        // All 6 weapons exist with balanced stats and Gun Game ends on Knife
        assertEquals(6, FpsWeapon.entries.size)
        assertEquals(FpsWeapon.KNIFE, FpsWeapon.gunGameLadder.last())
        assertTrue(FpsWeapon.SMG.fireIntervalMs < FpsWeapon.RIFLE.fireIntervalMs)
        assertTrue(FpsWeapon.KNIFE.isMelee)
        assertTrue(FpsWeapon.KNIFE.moveSpeedBonus > FpsWeapon.RIFLE.moveSpeedBonus)
        assertTrue(FpsWeapon.PISTOL.slot == FpsWeaponSlot.SECONDARY)

        val loadout = FpsLoadout(FpsWeapon.SMG, FpsWeapon.PISTOL, FpsCrosshairColor.CYAN)
        assertEquals(listOf(FpsWeapon.SMG, FpsWeapon.PISTOL, FpsWeapon.KNIFE), loadout.slotWeapons())

        // Daily missions progress & completion
        val missionDoc = FpsDailyMissionsDoc(
            userId = "u1",
            dateKey = "2026-12-19",
            matchesPlayed = 2,
            kills = 12,
            headshots = 10,
            wins = 1,
            claimedIds = listOf(FpsMissionCatalog.ID_PLAY_2)
        )
        val playDef = FpsMissionCatalog.byId(FpsMissionCatalog.ID_PLAY_2)!!
        val hsDef = FpsMissionCatalog.byId(FpsMissionCatalog.ID_HEADSHOTS_10)!!
        val killsDef = FpsMissionCatalog.byId(FpsMissionCatalog.ID_KILLS_15)!!
        assertTrue(missionDoc.isComplete(playDef) && missionDoc.isClaimed(playDef))
        assertTrue(missionDoc.isComplete(hsDef) && !missionDoc.isClaimed(hsDef))
        assertTrue(!missionDoc.isComplete(killsDef))

        // In FFA mode, castShot(allowAllTargets = true) hits same-team players
        val sameTeamTarget = FpsPlayerState(
            uid = "ally_in_ffa",
            name = "Ghost",
            team = FpsTeam.ALPHA,
            x = 10f, y = 0f, z = -10f,
            hp = 100, alive = true
        )
        val ffaHit = FpsMap.castShot(
            ox = 10f, oy = 1.62f, oz = 0f,
            dx = 0f, dy = 0f, dz = -1f,
            shooterUid = "me",
            shooterTeam = FpsTeam.ALPHA,
            players = listOf(sameTeamTarget),
            maxRange = 40f,
            allowAllTargets = true
        )
        assertEquals("ally_in_ffa", ffaHit.hitPlayerUid)
    }

    @Test
    fun `three data driven maps ctf codec map voting and level attachments work`() {
        // Verify all 3 data-driven maps load cleanly with spawns, pickups, cover and flags
        for (mapId in FpsMapId.entries) {
            val data = FpsMap.mapData(mapId)
            assertEquals(mapId, data.id)
            assertTrue(data.halfSize >= 24f)
            assertTrue(data.boxes.isNotEmpty())
            assertEquals(4, data.alphaSpawns.size)
            assertEquals(4, data.bravoSpawns.size)
            assertTrue(data.pickupSpots.isNotEmpty())
            assertTrue(data.botWaypoints.isNotEmpty())
        }
        // CQB Warehouse is tighter than Sandstone, and Ridge Outpost is wider for sniping
        assertTrue(FpsMap.mapData(FpsMapId.WAREHOUSE).halfSize < FpsMap.mapData(FpsMapId.SANDSTONE).halfSize)
        assertTrue(FpsMap.mapData(FpsMapId.RIDGE_OUTPOST).halfSize > FpsMap.mapData(FpsMapId.SANDSTONE).halfSize)

        // CTF mode & flag state pair encoding round trip
        assertEquals(FpsGameMode.CTF, FpsGameMode.fromKey("CTF"))
        assertTrue(!FpsGameMode.CTF.isFreeForAll)
        val alphaFlag = FpsFlagState(FpsTeam.ALPHA, FpsFlagStatus.CARRIED, 12.2f, -4.5f, "bob_1")
        val bravoFlag = FpsFlagState(FpsTeam.BRAVO, FpsFlagStatus.DROPPED, -3.8f, 8.0f, "")
        val decodedPair = FpsFlagState.decodePair(FpsFlagState.encodePair(alphaFlag, bravoFlag))
        assertNotNull(decodedPair)
        assertEquals(FpsFlagStatus.CARRIED, decodedPair!!.first.status)
        assertEquals("bob_1", decodedPair.first.carrierUid)
        assertEquals(12.2f, decodedPair.first.x, 0.05f)
        assertEquals(FpsFlagStatus.DROPPED, decodedPair.second.status)
        assertEquals(-3.8f, decodedPair.second.x, 0.05f)

        // Map voting winner resolution
        val room = FpsRoomDoc(
            roomId = "RM1",
            hostUid = "u1",
            mapId = FpsMapId.SANDSTONE.key,
            mapVotes = mapOf(
                "u1" to FpsMapId.SANDSTONE.key,
                "u2" to FpsMapId.WAREHOUSE.key,
                "u3" to FpsMapId.WAREHOUSE.key
            )
        )
        assertEquals(FpsMapId.WAREHOUSE, room.winningMapId())
        assertEquals(2, room.voteCountsByMap()[FpsMapId.WAREHOUSE])

        // Attachments unlock by level and modify effective weapon stats
        val fullLoadout = FpsLoadout(
            primaryWeapon = FpsWeapon.RIFLE,
            secondaryWeapon = FpsWeapon.PISTOL,
            crosshairColor = FpsCrosshairColor.CYAN,
            extendedMagEnabled = true,
            silencerEnabled = true,
            scopeEnabled = true
        )
        // At level 1 nothing is active
        assertTrue(!fullLoadout.hasActiveExtMag(1))
        assertTrue(!fullLoadout.hasActiveSilencer(1))
        assertTrue(!fullLoadout.hasActiveScope(1))
        assertEquals(FpsWeapon.RIFLE.magSize, fullLoadout.effectiveMagSize(FpsWeapon.RIFLE, 1))
        // At level 4 all 3 attachments are active and boost stats
        assertTrue(fullLoadout.hasActiveExtMag(4))
        assertTrue(fullLoadout.hasActiveSilencer(4))
        assertTrue(fullLoadout.hasActiveScope(4))
        assertTrue(fullLoadout.effectiveMagSize(FpsWeapon.RIFLE, 4) > FpsWeapon.RIFLE.magSize)
        assertTrue(fullLoadout.effectiveAdsFov(FpsWeapon.RIFLE, 4) < FpsWeapon.RIFLE.adsFov)
        assertTrue(fullLoadout.effectiveRecoilPitch(FpsWeapon.RIFLE, 4) < FpsWeapon.RIFLE.recoilKickPitch)
        assertTrue(fullLoadout.effectiveAdsSpread(FpsWeapon.RIFLE, 4) < FpsWeapon.RIFLE.adsSpreadDeg)
    }
}
