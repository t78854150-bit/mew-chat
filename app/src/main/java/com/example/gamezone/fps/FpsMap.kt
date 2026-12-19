package com.example.gamezone.fps

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class FpsMaterial {
    GROUND,
    CONCRETE,
    SANDSTONE,
    WOOD_CRATE,
    CONTAINER_BLUE,
    CONTAINER_RED,
    METAL_DECK,
    BRICK_WALL,
    BARREL
}

/** Axis-aligned 3D solid block forming the tactical arena. */
data class FpsBox(
    val minX: Float,
    val minY: Float,
    val minZ: Float,
    val maxX: Float,
    val maxY: Float,
    val maxZ: Float,
    val material: FpsMaterial,
    val uvScale: Float = 0.25f,
    val castsShadow: Boolean = true
) {
    val cx: Float get() = (minX + maxX) * 0.5f
    val cz: Float get() = (minZ + maxZ) * 0.5f
    val w: Float get() = maxX - minX
    val h: Float get() = maxY - minY
    val d: Float get() = maxZ - minZ
}

/** Walkable sloped ramp allowing smooth elevation onto decks/platforms. */
data class FpsRamp(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
    val yLow: Float,
    val yHigh: Float,
    /** "+Z", "-Z", "+X", or "-X" direction where height increases. */
    val slopeDir: String,
    val material: FpsMaterial = FpsMaterial.METAL_DECK
) {
    fun heightAt(x: Float, z: Float): Float? {
        if (x < minX || x > maxX || z < minZ || z > maxZ) return null
        val t = when (slopeDir) {
            "+Z" -> ((z - minZ) / (maxZ - minZ)).coerceIn(0f, 1f)
            "-Z" -> ((maxZ - z) / (maxZ - minZ)).coerceIn(0f, 1f)
            "+X" -> ((x - minX) / (maxX - minX)).coerceIn(0f, 1f)
            else -> ((maxX - x) / (maxX - minX)).coerceIn(0f, 1f)
        }
        return yLow + (yHigh - yLow) * t
    }
}

data class FpsSpawnPoint(val x: Float, val y: Float, val z: Float, val yawDeg: Float)

data class FpsRayHit(
    val hitX: Float,
    val hitY: Float,
    val hitZ: Float,
    val distance: Float,
    val hitWorld: Boolean,
    val hitPlayerUid: String? = null,
    val isHeadshot: Boolean = false
)

/**
 * Large 96m x 96m sunlit desert-industrial compound inspired by classic Standoff 2 / CS tactical maps:
 * - Team Alpha (Blue / CT) base at South-West (-X, +Z)
 * - Team Bravo (Amber / T) base at North-East (+X, -Z)
 * - Mid Courtyard with raised monument deck & sniper sightlines
 * - Site A (North-West Warehouse & Shipping Containers)
 * - Site B (South-East Arches, Bunkers & Elevated Sniper Bridge)
 */
object FpsMap {
    const val HALF_SIZE = 48f // 96m x 96m huge open tactical compound
    const val PLAYER_RADIUS = 0.58f
    const val PLAYER_HEIGHT = 1.85f
    const val EYE_HEIGHT_STAND = 1.62f
    const val EYE_HEIGHT_CROUCH = 1.08f
    const val STEP_UP_HEIGHT = 0.55f

    val boxes: List<FpsBox> by lazy { buildBoxes() }
    val ramps: List<FpsRamp> by lazy { buildRamps() }

    // Fixed tactical health & ammo pickup spots across lanes and bomb sites
    val pickupSpots: List<FpsPickupSpot> = listOf(
        FpsPickupSpot(id = 0, type = FpsPickupType.HEALTH, x = -22f, y = 0.55f, z = 25f),   // Alpha flank
        FpsPickupSpot(id = 1, type = FpsPickupType.AMMO, x = -31.5f, y = 0.55f, z = 0f),   // West arch
        FpsPickupSpot(id = 2, type = FpsPickupType.HEALTH, x = -14f, y = 0.55f, z = -22f), // Site A
        FpsPickupSpot(id = 3, type = FpsPickupType.AMMO, x = 0f, y = 2.35f, z = 4.2f),     // Mid platform South
        FpsPickupSpot(id = 4, type = FpsPickupType.HEALTH, x = 14f, y = 0.55f, z = 22f),   // Site B
        FpsPickupSpot(id = 5, type = FpsPickupType.AMMO, x = 31.5f, y = 0.55f, z = 0f),    // East arch
        FpsPickupSpot(id = 6, type = FpsPickupType.HEALTH, x = 22f, y = 0.55f, z = -25f),  // Bravo flank
        FpsPickupSpot(id = 7, type = FpsPickupType.AMMO, x = 0f, y = 2.35f, z = -4.2f)     // Mid platform North
    )

    val alphaSpawns = listOf(
        FpsSpawnPoint(-38f, 0f, 36f, 45f),
        FpsSpawnPoint(-34f, 0f, 39f, 40f),
        FpsSpawnPoint(-41f, 0f, 31f, 50f),
        FpsSpawnPoint(-30f, 0f, 34f, 42f)
    )

    val bravoSpawns = listOf(
        FpsSpawnPoint(38f, 0f, -36f, 225f),
        FpsSpawnPoint(34f, 0f, -39f, 220f),
        FpsSpawnPoint(41f, 0f, -31f, 230f),
        FpsSpawnPoint(30f, 0f, -34f, 222f)
    )

    /** Strategic patrol waypoints for smart AI tactical movement across lanes. */
    val botWaypoints = listOf(
        -22f to 18f,   // Alpha mid push
        -28f to -14f,  // Site A flank
        -12f to -28f,  // Site A back
        0f to 12f,     // Mid South
        0f to -12f,    // Mid North
        12f to 28f,    // Site B lower
        28f to 14f,    // Site B upper
        22f to -18f,   // Bravo mid push
        -16f to 12f,   // West-Mid cover
        16f to -12f,   // East-Mid cover
        -24f to 2f,    // West lane
        24f to -2f     // East lane
    )

    // Selects a cover waypoint near the retreating bot that puts distance from the threat
    fun nearestCoverWaypointAwayFrom(botX: Float, botZ: Float, threatX: Float, threatZ: Float): Pair<Float, Float> {
        var best = botWaypoints[0]
        var bestScore = Float.NEGATIVE_INFINITY
        for (wp in botWaypoints) {
            val dBot = sqrt((wp.first - botX) * (wp.first - botX) + (wp.second - botZ) * (wp.second - botZ))
            val dThreat = sqrt((wp.first - threatX) * (wp.first - threatX) + (wp.second - threatZ) * (wp.second - threatZ))
            val score = dThreat * 1.1f - dBot * 0.65f
            if (score > bestScore) {
                bestScore = score
                best = wp
            }
        }
        return best
    }

    fun spawnFor(team: FpsTeam, slotIdx: Int): FpsSpawnPoint {
        val list = if (team == FpsTeam.ALPHA) alphaSpawns else bravoSpawns
        return list[slotIdx.mod(list.size)]
    }

    private fun box(
        cx: Float,
        cz: Float,
        w: Float,
        d: Float,
        h: Float,
        material: FpsMaterial,
        baseY: Float = 0f,
        uvScale: Float = 0.25f,
        shadow: Boolean = true
    ) = FpsBox(
        minX = cx - w * 0.5f,
        minY = baseY,
        minZ = cz - d * 0.5f,
        maxX = cx + w * 0.5f,
        maxY = baseY + h,
        maxZ = cz + d * 0.5f,
        material = material,
        uvScale = uvScale,
        castsShadow = shadow
    )

    private fun buildBoxes(): List<FpsBox> {
        val list = ArrayList<FpsBox>(64)

        val wallH = 6.5f
        val thick = 2.0f
        list += box(0f, -HALF_SIZE, HALF_SIZE * 2f + thick, thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.14f, shadow = false)
        list += box(0f, HALF_SIZE, HALF_SIZE * 2f + thick, thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.14f, shadow = false)
        list += box(-HALF_SIZE, 0f, thick, HALF_SIZE * 2f + thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.14f, shadow = false)
        list += box(HALF_SIZE, 0f, thick, HALF_SIZE * 2f + thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.14f, shadow = false)

        val towerPositions = listOf(-44f to -44f, 44f to -44f, -44f to 44f, 44f to 44f)
        for ((tx, tz) in towerPositions) {
            list += box(tx, tz, 6.5f, 6.5f, 9.5f, FpsMaterial.BRICK_WALL, uvScale = 0.18f)
            list += box(tx, tz, 7.3f, 7.3f, 0.8f, FpsMaterial.CONCRETE, baseY = 9.5f, uvScale = 0.25f)
        }

        // ALPHA base cover bunkers
        list += box(-29f, 29f, 9f, 1.8f, 3.2f, FpsMaterial.CONCRETE, uvScale = 0.28f)
        list += box(-24f, 36f, 2.8f, 5.2f, 2.6f, FpsMaterial.CONTAINER_BLUE, uvScale = 0.24f)
        list += box(-37f, 22f, 5.4f, 2.6f, 2.6f, FpsMaterial.WOOD_CRATE, uvScale = 0.38f)
        list += box(-32f, 27f, 1.6f, 1.6f, 1.5f, FpsMaterial.WOOD_CRATE, uvScale = 0.55f)

        // BRAVO base cover bunkers
        list += box(29f, -29f, 9f, 1.8f, 3.2f, FpsMaterial.CONCRETE, uvScale = 0.28f)
        list += box(24f, -36f, 2.8f, 5.2f, 2.6f, FpsMaterial.CONTAINER_RED, uvScale = 0.24f)
        list += box(37f, -22f, 5.4f, 2.6f, 2.6f, FpsMaterial.WOOD_CRATE, uvScale = 0.38f)
        list += box(32f, -27f, 1.6f, 1.6f, 1.5f, FpsMaterial.WOOD_CRATE, uvScale = 0.55f)

        // MID COURTYARD
        list += box(0f, 0f, 12f, 12f, 1.8f, FpsMaterial.METAL_DECK, uvScale = 0.22f)
        list += box(0f, 0f, 3.2f, 3.2f, 4.4f, FpsMaterial.SANDSTONE, baseY = 1.8f, uvScale = 0.26f)
        list += box(-11f, 6f, 3.0f, 3.0f, 1.45f, FpsMaterial.WOOD_CRATE, uvScale = 0.45f)
        list += box(11f, -6f, 3.0f, 3.0f, 1.45f, FpsMaterial.WOOD_CRATE, uvScale = 0.45f)
        list += box(-13f, -10f, 1.8f, 8.5f, 3.8f, FpsMaterial.SANDSTONE, uvScale = 0.24f)
        list += box(13f, 10f, 1.8f, 8.5f, 3.8f, FpsMaterial.SANDSTONE, uvScale = 0.24f)

        // SITE A
        list += box(-27f, -24f, 3.4f, 9.5f, 3.2f, FpsMaterial.CONTAINER_BLUE, uvScale = 0.20f)
        list += box(-18f, -31f, 9.5f, 3.4f, 3.2f, FpsMaterial.CONTAINER_RED, uvScale = 0.20f)
        list += box(-36f, -15f, 7.0f, 2.0f, 4.2f, FpsMaterial.CONCRETE, uvScale = 0.22f)
        list += box(-20f, -19f, 2.4f, 2.4f, 2.2f, FpsMaterial.WOOD_CRATE, uvScale = 0.45f)
        list += box(-20f, -19f, 1.8f, 1.8f, 1.6f, FpsMaterial.WOOD_CRATE, baseY = 2.2f, uvScale = 0.50f)
        list += box(-34f, -30f, 6.0f, 5.0f, 2.2f, FpsMaterial.METAL_DECK, uvScale = 0.24f)
        list += box(-34f, -30f, 2.0f, 2.0f, 1.3f, FpsMaterial.BARREL, baseY = 2.2f, uvScale = 0.6f)
        list += box(-10f, -35f, 2.2f, 2.2f, 1.8f, FpsMaterial.BARREL, uvScale = 0.6f)

        // SITE B
        list += box(26f, 24f, 3.4f, 9.5f, 3.2f, FpsMaterial.CONTAINER_RED, uvScale = 0.20f)
        list += box(17f, 31f, 9.5f, 3.4f, 3.2f, FpsMaterial.CONTAINER_BLUE, uvScale = 0.20f)
        list += box(36f, 15f, 7.0f, 2.0f, 4.2f, FpsMaterial.CONCRETE, uvScale = 0.22f)
        list += box(20f, 19f, 2.4f, 2.4f, 2.2f, FpsMaterial.WOOD_CRATE, uvScale = 0.45f)
        list += box(20f, 19f, 1.8f, 1.8f, 1.6f, FpsMaterial.WOOD_CRATE, baseY = 2.2f, uvScale = 0.50f)
        list += box(34f, 30f, 6.0f, 5.0f, 2.2f, FpsMaterial.METAL_DECK, uvScale = 0.24f)
        list += box(34f, 30f, 2.0f, 2.0f, 1.3f, FpsMaterial.BARREL, baseY = 2.2f, uvScale = 0.6f)

        // Arches
        list += box(-36f, 0f, 3.2f, 2.2f, 5.6f, FpsMaterial.BRICK_WALL, uvScale = 0.24f)
        list += box(-27f, 0f, 3.2f, 2.2f, 5.6f, FpsMaterial.BRICK_WALL, uvScale = 0.24f)
        list += box(-31.5f, 0f, 12.2f, 2.6f, 1.7f, FpsMaterial.SANDSTONE, baseY = 5.6f, uvScale = 0.20f)

        list += box(36f, 0f, 3.2f, 2.2f, 5.6f, FpsMaterial.BRICK_WALL, uvScale = 0.24f)
        list += box(27f, 0f, 3.2f, 2.2f, 5.6f, FpsMaterial.BRICK_WALL, uvScale = 0.24f)
        list += box(31.5f, 0f, 12.2f, 2.6f, 1.7f, FpsMaterial.SANDSTONE, baseY = 5.6f, uvScale = 0.20f)

        list += box(-6f, 21f, 1.6f, 1.6f, 1.4f, FpsMaterial.BARREL, uvScale = 0.65f)
        list += box(-4.1f, 21.8f, 1.5f, 1.5f, 1.4f, FpsMaterial.WOOD_CRATE, uvScale = 0.55f)
        list += box(6f, -21f, 1.6f, 1.6f, 1.4f, FpsMaterial.BARREL, uvScale = 0.65f)
        list += box(4.1f, -21.8f, 1.5f, 1.5f, 1.4f, FpsMaterial.WOOD_CRATE, uvScale = 0.55f)

        list += box(0f, -34f, 16f, 2.0f, 6.0f, FpsMaterial.BRICK_WALL, uvScale = 0.16f)
        list += box(0f, 34f, 16f, 2.0f, 6.0f, FpsMaterial.BRICK_WALL, uvScale = 0.16f)

        return list
    }

    private fun buildRamps(): List<FpsRamp> = listOf(
        FpsRamp(minX = -2.8f, maxX = 2.8f, minZ = -11.5f, maxZ = -6.0f, yLow = 0f, yHigh = 1.8f, slopeDir = "+Z"),
        FpsRamp(minX = -2.8f, maxX = 2.8f, minZ = 6.0f, maxZ = 11.5f, yLow = 0f, yHigh = 1.8f, slopeDir = "-Z"),
        FpsRamp(minX = -31.0f, maxX = -25.2f, minZ = -32.2f, maxZ = -27.8f, yLow = 0f, yHigh = 2.2f, slopeDir = "-X"),
        FpsRamp(minX = 25.2f, maxX = 31.0f, minZ = 27.8f, maxZ = 32.2f, yLow = 0f, yHigh = 2.2f, slopeDir = "+X")
    )

    fun floorHeightAt(x: Float, z: Float, currentY: Float): Float {
        var best = 0f
        for (ramp in ramps) {
            val ry = ramp.heightAt(x, z) ?: continue
            if (ry <= currentY + STEP_UP_HEIGHT + 0.35f && ry > best) best = ry
        }
        for (b in boxes) {
            if (x >= b.minX - PLAYER_RADIUS * 0.4f && x <= b.maxX + PLAYER_RADIUS * 0.4f &&
                z >= b.minZ - PLAYER_RADIUS * 0.4f && z <= b.maxZ + PLAYER_RADIUS * 0.4f
            ) {
                if (b.maxY <= currentY + STEP_UP_HEIGHT + 0.12f && b.maxY > best) best = b.maxY
            }
        }
        return best
    }

    fun resolveMovement(curX: Float, curY: Float, curZ: Float, nextX: Float, nextZ: Float): Pair<Float, Float> {
        val limit = HALF_SIZE - 1.35f - PLAYER_RADIUS
        var rx = nextX.coerceIn(-limit, limit)
        var rz = nextZ.coerceIn(-limit, limit)

        for (b in boxes) {
            if (curY + PLAYER_HEIGHT <= b.minY + 0.05f || curY >= b.maxY - STEP_UP_HEIGHT) continue
            val expandMinX = b.minX - PLAYER_RADIUS
            val expandMaxX = b.maxX + PLAYER_RADIUS
            val expandMinZ = b.minZ - PLAYER_RADIUS
            val expandMaxZ = b.maxZ + PLAYER_RADIUS

            if (rx > expandMinX && rx < expandMaxX && rz > expandMinZ && rz < expandMaxZ) {
                val penLeft = abs(rx - expandMinX)
                val penRight = abs(expandMaxX - rx)
                val penTop = abs(rz - expandMinZ)
                val penBottom = abs(expandMaxZ - rz)
                val m = min(min(penLeft, penRight), min(penTop, penBottom))
                when (m) {
                    penLeft -> rx = expandMinX
                    penRight -> rx = expandMaxX
                    penTop -> rz = expandMinZ
                    else -> rz = expandMaxZ
                }
            }
        }
        return rx to rz
    }

    fun rayBoxDist(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        b: FpsBox,
        maxDist: Float
    ): Float? {
        var tmin = 0f
        var tmax = maxDist

        if (abs(dx) < 1e-6f) {
            if (ox < b.minX || ox > b.maxX) return null
        } else {
            val inv = 1f / dx
            var t1 = (b.minX - ox) * inv
            var t2 = (b.maxX - ox) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tmin = max(tmin, t1)
            tmax = min(tmax, t2)
            if (tmin > tmax) return null
        }

        if (abs(dy) < 1e-6f) {
            if (oy < b.minY || oy > b.maxY) return null
        } else {
            val inv = 1f / dy
            var t1 = (b.minY - oy) * inv
            var t2 = (b.maxY - oy) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tmin = max(tmin, t1)
            tmax = min(tmax, t2)
            if (tmin > tmax) return null
        }

        if (abs(dz) < 1e-6f) {
            if (oz < b.minZ || oz > b.maxZ) return null
        } else {
            val inv = 1f / dz
            var t1 = (b.minZ - oz) * inv
            var t2 = (b.maxZ - oz) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tmin = max(tmin, t1)
            tmax = min(tmax, t2)
            if (tmin > tmax) return null
        }

        return if (tmin >= 0f && tmin <= maxDist) tmin else null
    }

    fun castShot(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        shooterUid: String,
        shooterTeam: FpsTeam,
        players: Collection<FpsPlayerState>,
        maxRange: Float,
        allowAllTargets: Boolean = false
    ): FpsRayHit {
        var bestDist = maxRange
        var hitPlayer: String? = null
        var isHeadshot = false
        var hitWorld = false

        if (dy < -1e-5f) {
            val tg = -oy / dy
            if (tg > 0f && tg < bestDist) {
                bestDist = tg
                hitWorld = true
            }
        }

        for (b in boxes) {
            val d = rayBoxDist(ox, oy, oz, dx, dy, dz, b, bestDist) ?: continue
            if (d < bestDist) {
                bestDist = d
                hitWorld = true
            }
        }

        for (p in players) {
            if (!p.alive || p.uid == shooterUid || (!allowAllTargets && p.team == shooterTeam)) continue
            val halfW = 0.42f
            val headBox = FpsBox(
                p.x - 0.25f, p.y + 1.38f, p.z - 0.25f,
                p.x + 0.25f, p.y + 1.88f, p.z + 0.25f,
                FpsMaterial.CONCRETE
            )
            val dHead = rayBoxDist(ox, oy, oz, dx, dy, dz, headBox, bestDist)
            if (dHead != null && dHead < bestDist) {
                bestDist = dHead
                hitPlayer = p.uid
                isHeadshot = true
                hitWorld = false
                continue
            }
            val bodyBox = FpsBox(
                p.x - halfW, p.y + 0.05f, p.z - halfW,
                p.x + halfW, p.y + 1.40f, p.z + halfW,
                FpsMaterial.CONCRETE
            )
            val dBody = rayBoxDist(ox, oy, oz, dx, dy, dz, bodyBox, bestDist)
            if (dBody != null && dBody < bestDist) {
                bestDist = dBody
                hitPlayer = p.uid
                isHeadshot = false
                hitWorld = false
            }
        }

        return FpsRayHit(
            hitX = ox + dx * bestDist,
            hitY = oy + dy * bestDist,
            hitZ = oz + dz * bestDist,
            distance = bestDist,
            hitWorld = hitWorld,
            hitPlayerUid = hitPlayer,
            isHeadshot = isHeadshot
        )
    }

    fun hasLineOfSight(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float): Boolean {
        val vx = bx - ax
        val vy = by - ay
        val vz = bz - az
        val dist = sqrt(vx * vx + vy * vy + vz * vz)
        if (dist < 0.05f) return true
        val inv = 1f / dist
        val dx = vx * inv
        val dy = vy * inv
        val dz = vz * inv
        for (b in boxes) {
            if (rayBoxDist(ax, ay, az, dx, dy, dz, b, dist - 0.1f) != null) return false
        }
        return true
    }
}
