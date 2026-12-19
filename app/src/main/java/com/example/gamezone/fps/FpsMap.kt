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

/** Axis-aligned 3D solid block forming a tactical arena. */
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

// Visual atmosphere parameters per map so each arena has its own look
data class FpsMapTheme(
    val skyHorizonR: Float, val skyHorizonG: Float, val skyHorizonB: Float,
    val skyZenithR: Float, val skyZenithG: Float, val skyZenithB: Float,
    val fogR: Float, val fogG: Float, val fogB: Float,
    val fogNear: Float, val fogFar: Float,
    val sunR: Float, val sunG: Float, val sunB: Float
)

// Data-driven arena definition shared by physics, raycasts, minimap, AI, CTF flags, and OpenGL renderer
data class FpsMapData(
    val id: FpsMapId,
    val halfSize: Float,
    val boxes: List<FpsBox>,
    val ramps: List<FpsRamp>,
    val pickupSpots: List<FpsPickupSpot>,
    val alphaSpawns: List<FpsSpawnPoint>,
    val bravoSpawns: List<FpsSpawnPoint>,
    val botWaypoints: List<Pair<Float, Float>>,
    val alphaFlagSpot: Pair<Float, Float>,
    val bravoFlagSpot: Pair<Float, Float>,
    val theme: FpsMapTheme
)

/**
 * Data-driven tactical map registry exposing the active map (`SANDSTONE`,
 * `WAREHOUSE` tight CQB, or `RIDGE_OUTPOST` open sniper valley).
 */
object FpsMap {
    const val PLAYER_RADIUS = 0.58f
    const val PLAYER_HEIGHT = 1.85f
    const val EYE_HEIGHT_STAND = 1.62f
    const val EYE_HEIGHT_CROUCH = 1.08f
    const val STEP_UP_HEIGHT = 0.55f

    private val maps: Map<FpsMapId, FpsMapData> by lazy {
        mapOf(
            FpsMapId.SANDSTONE to buildSandstoneMap(),
            FpsMapId.WAREHOUSE to buildWarehouseMap(),
            FpsMapId.RIDGE_OUTPOST to buildRidgeOutpostMap()
        )
    }

    @Volatile
    var activeMapId: FpsMapId = FpsMapId.SANDSTONE
        private set

    fun setActiveMap(id: FpsMapId) {
        activeMapId = id
    }

    fun mapData(id: FpsMapId): FpsMapData = maps[id] ?: maps.getValue(FpsMapId.SANDSTONE)
    val activeData: FpsMapData get() = mapData(activeMapId)

    // Backward-compatible accessors delegating to active data-driven map
    val HALF_SIZE: Float get() = activeData.halfSize
    val boxes: List<FpsBox> get() = activeData.boxes
    val ramps: List<FpsRamp> get() = activeData.ramps
    val pickupSpots: List<FpsPickupSpot> get() = activeData.pickupSpots
    val alphaSpawns: List<FpsSpawnPoint> get() = activeData.alphaSpawns
    val bravoSpawns: List<FpsSpawnPoint> get() = activeData.bravoSpawns
    val botWaypoints: List<Pair<Float, Float>> get() = activeData.botWaypoints
    val alphaFlagSpot: Pair<Float, Float> get() = activeData.alphaFlagSpot
    val bravoFlagSpot: Pair<Float, Float> get() = activeData.bravoFlagSpot

    fun flagSpotFor(team: FpsTeam): Pair<Float, Float> =
        if (team == FpsTeam.ALPHA) activeData.alphaFlagSpot else activeData.bravoFlagSpot

    fun nearestCoverWaypointAwayFrom(botX: Float, botZ: Float, threatX: Float, threatZ: Float): Pair<Float, Float> {
        val wps = activeData.botWaypoints
        var best = wps[0]
        var bestScore = Float.NEGATIVE_INFINITY
        for (wp in wps) {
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
        val list = if (team == FpsTeam.ALPHA) activeData.alphaSpawns else activeData.bravoSpawns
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

    // 1. SANDSTONE — Balanced 96m x 96m sunlit desert-industrial compound
    private fun buildSandstoneMap(): FpsMapData {
        val half = 48f
        val list = ArrayList<FpsBox>(64)
        val wallH = 6.5f
        val thick = 2.0f
        list += box(0f, -half, half * 2f + thick, thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.14f, shadow = false)
        list += box(0f, half, half * 2f + thick, thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.14f, shadow = false)
        list += box(-half, 0f, thick, half * 2f + thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.14f, shadow = false)
        list += box(half, 0f, thick, half * 2f + thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.14f, shadow = false)

        val towerPositions = listOf(-44f to -44f, 44f to -44f, -44f to 44f, 44f to 44f)
        for ((tx, tz) in towerPositions) {
            list += box(tx, tz, 6.5f, 6.5f, 9.5f, FpsMaterial.BRICK_WALL, uvScale = 0.18f)
            list += box(tx, tz, 7.3f, 7.3f, 0.8f, FpsMaterial.CONCRETE, baseY = 9.5f, uvScale = 0.25f)
        }

        // ALPHA base cover
        list += box(-29f, 29f, 9f, 1.8f, 3.2f, FpsMaterial.CONCRETE, uvScale = 0.28f)
        list += box(-24f, 36f, 2.8f, 5.2f, 2.6f, FpsMaterial.CONTAINER_BLUE, uvScale = 0.24f)
        list += box(-37f, 22f, 5.4f, 2.6f, 2.6f, FpsMaterial.WOOD_CRATE, uvScale = 0.38f)
        list += box(-32f, 27f, 1.6f, 1.6f, 1.5f, FpsMaterial.WOOD_CRATE, uvScale = 0.55f)

        // BRAVO base cover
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

        // SITE A & B
        list += box(-27f, -24f, 3.4f, 9.5f, 3.2f, FpsMaterial.CONTAINER_BLUE, uvScale = 0.20f)
        list += box(-18f, -31f, 9.5f, 3.4f, 3.2f, FpsMaterial.CONTAINER_RED, uvScale = 0.20f)
        list += box(-36f, -15f, 7.0f, 2.0f, 4.2f, FpsMaterial.CONCRETE, uvScale = 0.22f)
        list += box(-20f, -19f, 2.4f, 2.4f, 2.2f, FpsMaterial.WOOD_CRATE, uvScale = 0.45f)
        list += box(-20f, -19f, 1.8f, 1.8f, 1.6f, FpsMaterial.WOOD_CRATE, baseY = 2.2f, uvScale = 0.50f)
        list += box(-34f, -30f, 6.0f, 5.0f, 2.2f, FpsMaterial.METAL_DECK, uvScale = 0.24f)
        list += box(-34f, -30f, 2.0f, 2.0f, 1.3f, FpsMaterial.BARREL, baseY = 2.2f, uvScale = 0.6f)
        list += box(-10f, -35f, 2.2f, 2.2f, 1.8f, FpsMaterial.BARREL, uvScale = 0.6f)

        list += box(26f, 24f, 3.4f, 9.5f, 3.2f, FpsMaterial.CONTAINER_RED, uvScale = 0.20f)
        list += box(17f, 31f, 9.5f, 3.4f, 3.2f, FpsMaterial.CONTAINER_BLUE, uvScale = 0.20f)
        list += box(36f, 15f, 7.0f, 2.0f, 4.2f, FpsMaterial.CONCRETE, uvScale = 0.22f)
        list += box(20f, 19f, 2.4f, 2.4f, 2.2f, FpsMaterial.WOOD_CRATE, uvScale = 0.45f)
        list += box(20f, 19f, 1.8f, 1.8f, 1.6f, FpsMaterial.WOOD_CRATE, baseY = 2.2f, uvScale = 0.50f)
        list += box(34f, 30f, 6.0f, 5.0f, 2.2f, FpsMaterial.METAL_DECK, uvScale = 0.24f)
        list += box(34f, 30f, 2.0f, 2.0f, 1.3f, FpsMaterial.BARREL, baseY = 2.2f, uvScale = 0.6f)

        // Arches & mid walls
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

        val ramps = listOf(
            FpsRamp(minX = -2.8f, maxX = 2.8f, minZ = -11.5f, maxZ = -6.0f, yLow = 0f, yHigh = 1.8f, slopeDir = "+Z"),
            FpsRamp(minX = -2.8f, maxX = 2.8f, minZ = 6.0f, maxZ = 11.5f, yLow = 0f, yHigh = 1.8f, slopeDir = "-Z"),
            FpsRamp(minX = -31.0f, maxX = -25.2f, minZ = -32.2f, maxZ = -27.8f, yLow = 0f, yHigh = 2.2f, slopeDir = "-X"),
            FpsRamp(minX = 25.2f, maxX = 31.0f, minZ = 27.8f, maxZ = 32.2f, yLow = 0f, yHigh = 2.2f, slopeDir = "+X")
        )

        val pickups = listOf(
            FpsPickupSpot(0, FpsPickupType.HEALTH, -22f, 0.55f, 25f),
            FpsPickupSpot(1, FpsPickupType.AMMO, -31.5f, 0.55f, 0f),
            FpsPickupSpot(2, FpsPickupType.HEALTH, -14f, 0.55f, -22f),
            FpsPickupSpot(3, FpsPickupType.AMMO, 0f, 2.35f, 4.2f),
            FpsPickupSpot(4, FpsPickupType.HEALTH, 14f, 0.55f, 22f),
            FpsPickupSpot(5, FpsPickupType.AMMO, 31.5f, 0.55f, 0f),
            FpsPickupSpot(6, FpsPickupType.HEALTH, 22f, 0.55f, -25f),
            FpsPickupSpot(7, FpsPickupType.AMMO, 0f, 2.35f, -4.2f)
        )

        return FpsMapData(
            id = FpsMapId.SANDSTONE,
            halfSize = half,
            boxes = list,
            ramps = ramps,
            pickupSpots = pickups,
            alphaSpawns = listOf(
                FpsSpawnPoint(-38f, 0f, 36f, 45f),
                FpsSpawnPoint(-34f, 0f, 39f, 40f),
                FpsSpawnPoint(-41f, 0f, 31f, 50f),
                FpsSpawnPoint(-30f, 0f, 34f, 42f)
            ),
            bravoSpawns = listOf(
                FpsSpawnPoint(38f, 0f, -36f, 225f),
                FpsSpawnPoint(34f, 0f, -39f, 220f),
                FpsSpawnPoint(41f, 0f, -31f, 230f),
                FpsSpawnPoint(30f, 0f, -34f, 222f)
            ),
            botWaypoints = listOf(
                -22f to 18f, -28f to -14f, -12f to -28f, 0f to 12f,
                0f to -12f, 12f to 28f, 28f to 14f, 22f to -18f,
                -16f to 12f, 16f to -12f, -24f to 2f, 24f to -2f
            ),
            alphaFlagSpot = -36f to 36f,
            bravoFlagSpot = 36f to -36f,
            theme = FpsMapTheme(
                skyHorizonR = 0.86f, skyHorizonG = 0.80f, skyHorizonB = 0.68f,
                skyZenithR = 0.24f, skyZenithG = 0.56f, skyZenithB = 0.88f,
                fogR = 0.82f, fogG = 0.78f, fogB = 0.70f,
                fogNear = 28f, fogFar = 122f,
                sunR = 1.0f, sunG = 0.96f, sunB = 0.80f
            )
        )
    }

    // 2. WAREHOUSE CQB — Tight 56m x 56m industrial container depot for SMGs, shotguns & knives
    private fun buildWarehouseMap(): FpsMapData {
        val half = 28f
        val list = ArrayList<FpsBox>(48)
        val wallH = 8.2f
        val thick = 2.0f
        list += box(0f, -half, half * 2f + thick, thick, wallH, FpsMaterial.CONCRETE, uvScale = 0.18f, shadow = false)
        list += box(0f, half, half * 2f + thick, thick, wallH, FpsMaterial.CONCRETE, uvScale = 0.18f, shadow = false)
        list += box(-half, 0f, thick, half * 2f + thick, wallH, FpsMaterial.CONCRETE, uvScale = 0.18f, shadow = false)
        list += box(half, 0f, thick, half * 2f + thick, wallH, FpsMaterial.CONCRETE, uvScale = 0.18f, shadow = false)

        // Structural columns forming tight kill corridors
        list += box(-12f, -12f, 2.6f, 2.6f, 7.6f, FpsMaterial.BRICK_WALL, uvScale = 0.25f)
        list += box(12f, -12f, 2.6f, 2.6f, 7.6f, FpsMaterial.BRICK_WALL, uvScale = 0.25f)
        list += box(-12f, 12f, 2.6f, 2.6f, 7.6f, FpsMaterial.BRICK_WALL, uvScale = 0.25f)
        list += box(12f, 12f, 2.6f, 2.6f, 7.6f, FpsMaterial.BRICK_WALL, uvScale = 0.25f)

        // Tight shipping container choke lanes
        list += box(-16f, 0f, 3.2f, 11f, 3.4f, FpsMaterial.CONTAINER_BLUE, uvScale = 0.22f)
        list += box(16f, 0f, 3.2f, 11f, 3.4f, FpsMaterial.CONTAINER_RED, uvScale = 0.22f)
        list += box(0f, -15f, 11f, 3.2f, 3.4f, FpsMaterial.CONTAINER_RED, uvScale = 0.22f)
        list += box(0f, 15f, 11f, 3.2f, 3.4f, FpsMaterial.CONTAINER_BLUE, uvScale = 0.22f)

        // Raised center loading deck with close crate cover
        list += box(0f, 0f, 9f, 9f, 1.5f, FpsMaterial.METAL_DECK, uvScale = 0.25f)
        list += box(-2.6f, 0f, 1.8f, 1.8f, 1.4f, FpsMaterial.WOOD_CRATE, baseY = 1.5f, uvScale = 0.5f)
        list += box(2.6f, 0f, 1.8f, 1.8f, 1.4f, FpsMaterial.WOOD_CRATE, baseY = 1.5f, uvScale = 0.5f)

        // Spawn shields & corner barrel clusters
        list += box(-20f, 19f, 6.2f, 1.8f, 2.8f, FpsMaterial.CONCRETE, uvScale = 0.3f)
        list += box(20f, -19f, 6.2f, 1.8f, 2.8f, FpsMaterial.CONCRETE, uvScale = 0.3f)
        list += box(-8f, 6f, 2.0f, 2.0f, 1.6f, FpsMaterial.WOOD_CRATE, uvScale = 0.5f)
        list += box(8f, -6f, 2.0f, 2.0f, 1.6f, FpsMaterial.WOOD_CRATE, uvScale = 0.5f)
        list += box(-21f, -14f, 1.9f, 1.9f, 1.5f, FpsMaterial.BARREL, uvScale = 0.65f)
        list += box(21f, 14f, 1.9f, 1.9f, 1.5f, FpsMaterial.BARREL, uvScale = 0.65f)
        list += box(-6f, -21f, 2.4f, 2.4f, 2.2f, FpsMaterial.WOOD_CRATE, uvScale = 0.45f)
        list += box(6f, 21f, 2.4f, 2.4f, 2.2f, FpsMaterial.WOOD_CRATE, uvScale = 0.45f)

        val ramps = listOf(
            FpsRamp(minX = -2.2f, maxX = 2.2f, minZ = -8.6f, maxZ = -4.5f, yLow = 0f, yHigh = 1.5f, slopeDir = "+Z"),
            FpsRamp(minX = -2.2f, maxX = 2.2f, minZ = 4.5f, maxZ = 8.6f, yLow = 0f, yHigh = 1.5f, slopeDir = "-Z")
        )

        val pickups = listOf(
            FpsPickupSpot(0, FpsPickupType.HEALTH, -20f, 0.55f, 0f),
            FpsPickupSpot(1, FpsPickupType.AMMO, 0f, 2.05f, 2.6f),
            FpsPickupSpot(2, FpsPickupType.HEALTH, 20f, 0.55f, 0f),
            FpsPickupSpot(3, FpsPickupType.AMMO, 0f, 2.05f, -2.6f),
            FpsPickupSpot(4, FpsPickupType.HEALTH, -11f, 0.55f, -20f),
            FpsPickupSpot(5, FpsPickupType.HEALTH, 11f, 0.55f, 20f)
        )

        return FpsMapData(
            id = FpsMapId.WAREHOUSE,
            halfSize = half,
            boxes = list,
            ramps = ramps,
            pickupSpots = pickups,
            alphaSpawns = listOf(
                FpsSpawnPoint(-22f, 0f, 22f, 45f),
                FpsSpawnPoint(-18f, 0f, 24f, 38f),
                FpsSpawnPoint(-24f, 0f, 18f, 52f),
                FpsSpawnPoint(-16f, 0f, 21f, 42f)
            ),
            bravoSpawns = listOf(
                FpsSpawnPoint(22f, 0f, -22f, 225f),
                FpsSpawnPoint(18f, 0f, -24f, 218f),
                FpsSpawnPoint(24f, 0f, -18f, 232f),
                FpsSpawnPoint(16f, 0f, -21f, 222f)
            ),
            botWaypoints = listOf(
                -10f to 10f, 10f to -10f, -21f to 8f, 21f to -8f,
                -8f to -10f, 8f to 10f, 0f to 9f, 0f to -9f,
                -10f to -20f, 10f to 20f
            ),
            alphaFlagSpot = -22f to 22f,
            bravoFlagSpot = 22f to -22f,
            theme = FpsMapTheme(
                skyHorizonR = 0.44f, skyHorizonG = 0.50f, skyHorizonB = 0.58f,
                skyZenithR = 0.16f, skyZenithG = 0.22f, skyZenithB = 0.34f,
                fogR = 0.42f, fogG = 0.46f, fogB = 0.52f,
                fogNear = 18f, fogFar = 74f,
                sunR = 0.90f, sunG = 0.92f, sunB = 1.0f
            )
        )
    }

    // 3. RIDGE OUTPOST — Open 116m x 116m canyon with twin elevated sniper towers & long sightlines
    private fun buildRidgeOutpostMap(): FpsMapData {
        val half = 58f
        val list = ArrayList<FpsBox>(56)
        val wallH = 6.0f
        val thick = 2.2f
        list += box(0f, -half, half * 2f + thick, thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.12f, shadow = false)
        list += box(0f, half, half * 2f + thick, thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.12f, shadow = false)
        list += box(-half, 0f, thick, half * 2f + thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.12f, shadow = false)
        list += box(half, 0f, thick, half * 2f + thick, wallH, FpsMaterial.SANDSTONE, uvScale = 0.12f, shadow = false)

        // Elevated West & East sniper perches (accessible via long ramps!)
        list += box(-34f, -4f, 9.5f, 16f, 3.6f, FpsMaterial.CONCRETE, uvScale = 0.16f)
        list += box(-30f, -4f, 1.4f, 6.0f, 1.2f, FpsMaterial.SANDSTONE, baseY = 3.6f, uvScale = 0.3f)
        list += box(34f, 4f, 9.5f, 16f, 3.6f, FpsMaterial.CONCRETE, uvScale = 0.16f)
        list += box(30f, 4f, 1.4f, 6.0f, 1.2f, FpsMaterial.SANDSTONE, baseY = 3.6f, uvScale = 0.3f)

        // Sparse mid valley boulders & low cover bunkers for long-range duels
        list += box(0f, 0f, 8.5f, 8.5f, 2.2f, FpsMaterial.BRICK_WALL, uvScale = 0.2f)
        list += box(0f, 0f, 1.8f, 1.8f, 3.4f, FpsMaterial.CONCRETE, baseY = 2.2f, uvScale = 0.3f)
        list += box(-16f, 16f, 4.4f, 2.0f, 1.8f, FpsMaterial.SANDSTONE, uvScale = 0.32f)
        list += box(16f, -16f, 4.4f, 2.0f, 1.8f, FpsMaterial.SANDSTONE, uvScale = 0.32f)
        list += box(-18f, -20f, 3.6f, 3.6f, 2.4f, FpsMaterial.WOOD_CRATE, uvScale = 0.35f)
        list += box(18f, 20f, 3.6f, 3.6f, 2.4f, FpsMaterial.WOOD_CRATE, uvScale = 0.35f)
        list += box(0f, -30f, 10f, 2.2f, 2.2f, FpsMaterial.CONCRETE, uvScale = 0.25f)
        list += box(0f, 30f, 10f, 2.2f, 2.2f, FpsMaterial.CONCRETE, uvScale = 0.25f)

        // Spawn outposts
        list += box(-40f, 40f, 8.5f, 2.0f, 3.4f, FpsMaterial.CONTAINER_BLUE, uvScale = 0.2f)
        list += box(40f, -40f, 8.5f, 2.0f, 3.4f, FpsMaterial.CONTAINER_RED, uvScale = 0.2f)
        list += box(-48f, 30f, 2.4f, 6.0f, 2.8f, FpsMaterial.WOOD_CRATE, uvScale = 0.3f)
        list += box(48f, -30f, 2.4f, 6.0f, 2.8f, FpsMaterial.WOOD_CRATE, uvScale = 0.3f)

        // Long ramps climbing up to the West & East sniper decks
        val ramps = listOf(
            FpsRamp(minX = -38.75f, maxX = -29.25f, minZ = 4.0f, maxZ = 18.0f, yLow = 0f, yHigh = 3.6f, slopeDir = "-Z"),
            FpsRamp(minX = 29.25f, maxX = 38.75f, minZ = -18.0f, maxZ = -4.0f, yLow = 0f, yHigh = 3.6f, slopeDir = "+Z")
        )

        val pickups = listOf(
            FpsPickupSpot(0, FpsPickupType.HEALTH, -34f, 4.15f, -9f),  // West sniper perch
            FpsPickupSpot(1, FpsPickupType.AMMO, -34f, 4.15f, -2f),
            FpsPickupSpot(2, FpsPickupType.HEALTH, 34f, 4.15f, 9f),    // East sniper perch
            FpsPickupSpot(3, FpsPickupType.AMMO, 34f, 4.15f, 2f),
            FpsPickupSpot(4, FpsPickupType.HEALTH, 0f, 0.55f, -25f),
            FpsPickupSpot(5, FpsPickupType.HEALTH, 0f, 0.55f, 25f),
            FpsPickupSpot(6, FpsPickupType.AMMO, -18f, 0.55f, 0f),
            FpsPickupSpot(7, FpsPickupType.AMMO, 18f, 0.55f, 0f)
        )

        return FpsMapData(
            id = FpsMapId.RIDGE_OUTPOST,
            halfSize = half,
            boxes = list,
            ramps = ramps,
            pickupSpots = pickups,
            alphaSpawns = listOf(
                FpsSpawnPoint(-46f, 0f, 46f, 45f),
                FpsSpawnPoint(-42f, 0f, 49f, 40f),
                FpsSpawnPoint(-49f, 0f, 42f, 50f),
                FpsSpawnPoint(-38f, 0f, 45f, 42f)
            ),
            bravoSpawns = listOf(
                FpsSpawnPoint(46f, 0f, -46f, 225f),
                FpsSpawnPoint(42f, 0f, -49f, 220f),
                FpsSpawnPoint(49f, 0f, -42f, 230f),
                FpsSpawnPoint(38f, 0f, -45f, 222f)
            ),
            botWaypoints = listOf(
                -34f to -4f, 34f to 4f, -18f to 22f, 18f to -22f,
                0f to 24f, 0f to -24f, -20f to -14f, 20f to 14f,
                -34f to 24f, 34f to -24f, -14f to 0f, 14f to 0f
            ),
            alphaFlagSpot = -44f to 44f,
            bravoFlagSpot = 44f to -44f,
            theme = FpsMapTheme(
                skyHorizonR = 0.72f, skyHorizonG = 0.85f, skyHorizonB = 0.96f,
                skyZenithR = 0.16f, skyZenithG = 0.42f, skyZenithB = 0.82f,
                fogR = 0.74f, fogG = 0.84f, fogB = 0.94f,
                fogNear = 42f, fogFar = 165f,
                sunR = 1.0f, sunG = 0.98f, sunB = 0.90f
            )
        )
    }

    fun floorHeightAt(x: Float, z: Float, currentY: Float): Float {
        val data = activeData
        var best = 0f
        for (ramp in data.ramps) {
            val ry = ramp.heightAt(x, z) ?: continue
            if (ry <= currentY + STEP_UP_HEIGHT + 0.35f && ry > best) best = ry
        }
        for (b in data.boxes) {
            if (x >= b.minX - PLAYER_RADIUS * 0.4f && x <= b.maxX + PLAYER_RADIUS * 0.4f &&
                z >= b.minZ - PLAYER_RADIUS * 0.4f && z <= b.maxZ + PLAYER_RADIUS * 0.4f
            ) {
                if (b.maxY <= currentY + STEP_UP_HEIGHT + 0.12f && b.maxY > best) best = b.maxY
            }
        }
        return best
    }

    fun resolveMovement(curX: Float, curY: Float, curZ: Float, nextX: Float, nextZ: Float): Pair<Float, Float> {
        val data = activeData
        val limit = data.halfSize - 1.35f - PLAYER_RADIUS
        var rx = nextX.coerceIn(-limit, limit)
        var rz = nextZ.coerceIn(-limit, limit)

        for (b in data.boxes) {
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

        for (b in activeData.boxes) {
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
        for (b in activeData.boxes) {
            if (rayBoxDist(ax, ay, az, dx, dy, dz, b, dist - 0.1f) != null) return false
        }
        return true
    }
}
