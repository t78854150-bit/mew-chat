package com.example.world

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class WorldRenderSnapshot(
    val localPlayer: WorldPlayerState,
    val remotePlayers: List<WorldPlayerState>,
    val timeMode: WorldTimeMode,
    val ball: ParkBallState,
    val stars: List<CollectibleStar>,
    val ludoStates: Map<String, LudoGameState>,
    val tttStates: Map<String, TicTacToeState>,
    val cameraOrbitDeg: Float,
    val cameraPitchDeg: Float,
    val cameraZoom: Float,
    val seatedFocusTable: WorldGameTable?
)

private data class AlphaDrawCmd(
    val mesh: GlMesh,
    val x: Float, val y: Float, val z: Float,
    val sx: Float, val sy: Float, val sz: Float,
    val yawDeg: Float,
    val colorHex: Int,
    val alpha: Float,
    val emissive: Float
)

class WorldGlRenderer(
    private val previewOnly: Boolean = false,
    private val onTagsProjected: (List<ProjectedTagAnchor>) -> Unit = {}
) : GLSurfaceView.Renderer {

    private val snapshotRef = AtomicReference<WorldRenderSnapshot?>(null)
    private val previewAvatarRef = AtomicReference(WorldAvatarConfig())
    @Volatile
    var previewYawDeg: Float = 20f

    private var program = 0
    private var aPositionLoc = 0
    private var aNormalLoc = 0
    private var uMvpLoc = 0
    private var uModelLoc = 0
    private var uColorLoc = 0
    private var uSunDirLoc = 0
    private var uAmbientLoc = 0
    private var uSunColorLoc = 0
    private var uSkyBounceLoc = 0
    private var uCamPosLoc = 0
    private var uFogColorLoc = 0
    private var uTimeSecLoc = 0
    private var uEmissiveLoc = 0
    private var uSpecStrengthLoc = 0
    private var uMatTypeLoc = 0
    private var uRimStrengthLoc = 0
    private var uNightMixLoc = 0
    private var uLampPosLoc = 0

    private lateinit var cubeMesh: GlMesh
    private lateinit var groundPlaneMesh: GlMesh
    private lateinit var discMesh: GlMesh
    private lateinit var cylMesh: GlMesh
    private lateinit var coneMesh: GlMesh
    private lateinit var sphereMesh: GlMesh
    private lateinit var starMesh: GlMesh

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val lampPosUniform = FloatArray(16)
    private val alphaQueue = ArrayList<AlphaDrawCmd>(128)

    private var viewWidth = 1
    private var viewHeight = 1
    private var lastTagEmitMs = 0L
    private var lastEmittedTags: List<ProjectedTagAnchor> = emptyList()

    private var camX = 0f
    private var camY = 4.6f
    private var camZ = 15.2f
    private var lookX = 0f
    private var lookY = 1.12f
    private var lookZ = 7.6f
    private var cameraInitialized = false

    private val nightSkyStars: List<FloatArray> = List(32) { idx ->
        val angle = idx * 0.71f
        val elev = 0.25f + (idx % 7) * 0.09f
        floatArrayOf(
            cos(angle) * 44f,
            15f + elev * 16f,
            sin(angle) * 44f,
            0.20f + (idx % 3) * 0.07f
        )
    }

    private val flowerClusters: List<Triple<Float, Float, Int>> = listOf(
        Triple(-8.0f, 10.5f, 0xFFF472B6.toInt()),
        Triple(8.0f, 10.5f, 0xFFFACC15.toInt()),
        Triple(-15.5f, 4.0f, 0xFFFB7185.toInt()),
        Triple(15.5f, 4.0f, 0xFFC084FC.toInt()),
        Triple(-15.5f, -4.0f, 0xFF38BDF8.toInt()),
        Triple(15.5f, -4.0f, 0xFFF472B6.toInt()),
        Triple(-6.5f, -18.0f, 0xFFFACC15.toInt()),
        Triple(6.5f, -18.0f, 0xFFFB7185.toInt())
    )

    fun updateSnapshot(snapshot: WorldRenderSnapshot) {
        snapshotRef.set(snapshot)
    }

    fun updatePreviewAvatar(config: WorldAvatarConfig) {
        previewAvatarRef.set(config)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        program = WorldGlShaders.compileProgram()
        aPositionLoc = GLES20.glGetAttribLocation(program, "aPosition")
        aNormalLoc = GLES20.glGetAttribLocation(program, "aNormal")
        uMvpLoc = GLES20.glGetUniformLocation(program, "uMvpMatrix")
        uModelLoc = GLES20.glGetUniformLocation(program, "uModelMatrix")
        uColorLoc = GLES20.glGetUniformLocation(program, "uColor")
        uSunDirLoc = GLES20.glGetUniformLocation(program, "uSunDir")
        uAmbientLoc = GLES20.glGetUniformLocation(program, "uAmbientColor")
        uSunColorLoc = GLES20.glGetUniformLocation(program, "uSunColor")
        uSkyBounceLoc = GLES20.glGetUniformLocation(program, "uSkyBounceColor")
        uCamPosLoc = GLES20.glGetUniformLocation(program, "uCamPos")
        uFogColorLoc = GLES20.glGetUniformLocation(program, "uFogColor")
        uTimeSecLoc = GLES20.glGetUniformLocation(program, "uTimeSec")
        uEmissiveLoc = GLES20.glGetUniformLocation(program, "uEmissive")
        uSpecStrengthLoc = GLES20.glGetUniformLocation(program, "uSpecStrength")
        uMatTypeLoc = GLES20.glGetUniformLocation(program, "uMatType")
        uRimStrengthLoc = GLES20.glGetUniformLocation(program, "uRimStrength")
        uNightMixLoc = GLES20.glGetUniformLocation(program, "uNightMix")
        uLampPosLoc = GLES20.glGetUniformLocation(program, "uLampPos")

        cubeMesh = WorldGlMeshes.buildUnitCube()
        groundPlaneMesh = WorldGlMeshes.buildSubdividedPlane(36)
        discMesh = WorldGlMeshes.buildDisc(28)
        cylMesh = WorldGlMeshes.buildCylinder(28)
        coneMesh = WorldGlMeshes.buildCone(24)
        sphereMesh = WorldGlMeshes.buildSphere(18, 28)
        starMesh = WorldGlMeshes.buildOctaStar()

        WorldMapCatalog.lampPosts.take(8).forEachIndexed { i, (lx, lz) ->
            lampPosUniform[i * 2] = lx
            lampPosUniform[i * 2 + 1] = lz
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
        val aspect = viewWidth.toFloat() / viewHeight.toFloat()
        Matrix.perspectiveM(projMatrix, 0, 52f, aspect, 0.25f, 145f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowMs = System.currentTimeMillis()
        val timeSec = (nowMs % 100_000L) / 1000f

        if (previewOnly) {
            renderAvatarStudioPreview(timeSec, nowMs)
            return
        }

        val snap = snapshotRef.get() ?: return
        alphaQueue.clear()

        applyEnvironmentLighting(snap.timeMode)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        GLES20.glUniform2fv(uLampPosLoc, 8, lampPosUniform, 0)
        GLES20.glUniform1f(uTimeSecLoc, timeSec)

        updateCamera(snap)
        GLES20.glUniform3f(uCamPosLoc, camX, camY, camZ)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Pass 1: Opaque geometry
        drawParkEnvironment(snap.timeMode, timeSec)
        drawTablesAndBoards(snap, timeSec)
        drawParkBall(snap.ball)
        drawStars(snap.stars, nowMs, timeSec)

        val allPlayers = buildList(1 + snap.remotePlayers.size) {
            add(snap.localPlayer)
            addAll(snap.remotePlayers)
        }
        allPlayers.forEach { player ->
            drawCharacter(player, timeSec, nowMs)
        }

        // Pass 2: Sorted/depth-masked transparent shadows, glow pools, water ripples & clouds
        flushAlphaQueue()

        if (nowMs - lastTagEmitMs >= 32L) {
            lastTagEmitMs = nowMs
            emitProjectedTags(allPlayers, nowMs)
        }
    }

    private fun renderAvatarStudioPreview(timeSec: Float, nowMs: Long) {
        alphaQueue.clear()
        GLES20.glClearColor(0.08f, 0.11f, 0.20f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        val sx = 0.44f; val sy = 0.80f; val sz = 0.56f
        val sLen = kotlin.math.sqrt(sx * sx + sy * sy + sz * sz)
        GLES20.glUniform3f(uSunDirLoc, sx / sLen, sy / sLen, sz / sLen)
        GLES20.glUniform3f(uAmbientLoc, 0.52f, 0.54f, 0.62f)
        GLES20.glUniform3f(uSunColorLoc, 0.72f, 0.72f, 0.76f)
        GLES20.glUniform3f(uSkyBounceLoc, 0.45f, 0.42f, 0.75f)
        GLES20.glUniform3f(uFogColorLoc, 0.08f, 0.11f, 0.20f)
        GLES20.glUniform1f(uTimeSecLoc, timeSec)
        GLES20.glUniform1f(uNightMixLoc, 0.18f)
        GLES20.glUniform2fv(uLampPosLoc, 8, lampPosUniform, 0)
        GLES20.glUniform3f(uCamPosLoc, 0f, 1.32f, 2.85f)

        Matrix.setLookAtM(viewMatrix, 0, 0f, 1.32f, 2.85f, 0f, 0.92f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Studio pedestal
        drawPart(cylMesh, 0f, 0.04f, 0f, 1.45f, 0.08f, 1.45f, 0f, 0xFF334155.toInt(), emissive = 0.10f, spec = 0.35f, mat = WorldMat.STONE, rim = 0.25f)
        drawPart(cylMesh, 0f, 0.09f, 0f, 1.20f, 0.03f, 1.20f, 0f, 0xFF7C3AED.toInt(), emissive = 0.50f, spec = 0.45f, rim = 0.4f)

        val dummy = WorldPlayerState(
            uid = "preview",
            agoraUid = 1,
            displayName = "You",
            x = 0f,
            z = 0f,
            yawDeg = previewYawDeg,
            avatar = previewAvatarRef.get(),
            emote = AvatarEmote.NONE
        )
        drawCharacter(dummy, timeSec, nowMs)
        flushAlphaQueue()
    }

    private fun applyEnvironmentLighting(mode: WorldTimeMode) {
        val sx: Float; val sy: Float; val sz: Float
        when (mode) {
            WorldTimeMode.DAY -> {
                GLES20.glClearColor(0.43f, 0.78f, 0.98f, 1f)
                sx = 0.52f; sy = 0.86f; sz = 0.35f
                GLES20.glUseProgram(program)
                GLES20.glUniform3f(uAmbientLoc, 0.56f, 0.60f, 0.64f)
                GLES20.glUniform3f(uSunColorLoc, 0.76f, 0.72f, 0.62f)
                GLES20.glUniform3f(uSkyBounceLoc, 0.45f, 0.75f, 0.95f)
                GLES20.glUniform3f(uFogColorLoc, 0.55f, 0.83f, 0.98f)
                GLES20.glUniform1f(uNightMixLoc, 0.0f)
            }
            WorldTimeMode.SUNSET -> {
                GLES20.glClearColor(0.84f, 0.46f, 0.36f, 1f)
                sx = -0.75f; sy = 0.38f; sz = -0.40f
                GLES20.glUseProgram(program)
                GLES20.glUniform3f(uAmbientLoc, 0.40f, 0.31f, 0.39f)
                GLES20.glUniform3f(uSunColorLoc, 0.84f, 0.52f, 0.34f)
                GLES20.glUniform3f(uSkyBounceLoc, 0.92f, 0.52f, 0.38f)
                GLES20.glUniform3f(uFogColorLoc, 0.84f, 0.48f, 0.39f)
                GLES20.glUniform1f(uNightMixLoc, 0.45f)
            }
            WorldTimeMode.NIGHT -> {
                GLES20.glClearColor(0.08f, 0.12f, 0.28f, 1f)
                sx = -0.35f; sy = 0.78f; sz = -0.45f
                GLES20.glUseProgram(program)
                GLES20.glUniform3f(uAmbientLoc, 0.28f, 0.33f, 0.50f)
                GLES20.glUniform3f(uSunColorLoc, 0.32f, 0.40f, 0.62f)
                GLES20.glUniform3f(uSkyBounceLoc, 0.22f, 0.32f, 0.65f)
                GLES20.glUniform3f(uFogColorLoc, 0.09f, 0.14f, 0.32f)
                GLES20.glUniform1f(uNightMixLoc, 1.0f)
            }
        }
        val len = kotlin.math.sqrt(sx * sx + sy * sy + sz * sz)
        GLES20.glUniform3f(uSunDirLoc, sx / len, sy / len, sz / len)
    }

    private fun updateCamera(snap: WorldRenderSnapshot) {
        val targetX: Float
        val targetY: Float
        val targetZ: Float
        val desiredCamX: Float
        val desiredCamY: Float
        val desiredCamZ: Float

        val table = snap.seatedFocusTable
        if (table != null) {
            targetX = table.x
            targetY = 0.82f
            targetZ = table.z
            val rad = Math.toRadians(snap.cameraOrbitDeg.toDouble())
            val dist = 3.95f
            desiredCamX = table.x + (sin(rad) * dist).toFloat()
            desiredCamY = 3.15f
            desiredCamZ = table.z + (cos(rad) * dist).toFloat()
        } else {
            val lp = snap.localPlayer
            targetX = lp.x
            targetY = 1.12f + lp.jumpOffset
            targetZ = lp.z
            val orbitRad = Math.toRadians(snap.cameraOrbitDeg.toDouble())
            val pitchRad = Math.toRadians(snap.cameraPitchDeg.coerceIn(16f, 58f).toDouble())
            val dist = snap.cameraZoom.coerceIn(4.6f, 15.5f)
            val horiz = (dist * cos(pitchRad)).toFloat()
            desiredCamX = targetX + (sin(orbitRad) * horiz).toFloat()
            desiredCamY = targetY + (dist * sin(pitchRad)).toFloat()
            desiredCamZ = targetZ + (cos(orbitRad) * horiz).toFloat()
        }

        val smooth = if (!cameraInitialized) 1.0f else 0.22f
        cameraInitialized = true
        camX += (desiredCamX - camX) * smooth
        camY += (desiredCamY - camY) * smooth
        camZ += (desiredCamZ - camZ) * smooth
        lookX += (targetX - lookX) * smooth
        lookY += (targetY - lookY) * smooth
        lookZ += (targetZ - lookZ) * smooth

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
    }

    private fun drawParkEnvironment(mode: WorldTimeMode, timeSec: Float) {
        val grassColor = when (mode) {
            WorldTimeMode.DAY -> 0xFF4ADE80.toInt()
            WorldTimeMode.SUNSET -> 0xFF2E7D32.toInt()
            WorldTimeMode.NIGHT -> 0xFF1A4731.toInt()
        }
        val pathColor = when (mode) {
            WorldTimeMode.DAY -> 0xFFECE6D4.toInt()
            WorldTimeMode.SUNSET -> 0xFFD6C7B2.toInt()
            WorldTimeMode.NIGHT -> 0xFF4B5563.toInt()
        }
        val trimColor = when (mode) {
            WorldTimeMode.DAY -> 0xFFCDBFA8.toInt()
            WorldTimeMode.SUNSET -> 0xFFA89984.toInt()
            WorldTimeMode.NIGHT -> 0xFF334155.toInt()
        }

        // Wide Subdivided Park Lawn with procedural turf shader
        drawPart(groundPlaneMesh, 0f, 0f, 0f, 64f, 1f, 64f, 0f, grassColor, mat = WorldMat.GRASS, rim = 0.0f)

        // Wide Stone cross walkways + border curb trim
        drawPart(groundPlaneMesh, 0f, 0.008f, 0f, 4.4f, 1f, 54.0f, 0f, trimColor, mat = WorldMat.STONE, rim = 0.0f)
        drawPart(groundPlaneMesh, 0f, 0.008f, 0f, 54.0f, 1f, 4.4f, 0f, trimColor, mat = WorldMat.STONE, rim = 0.0f)
        drawPart(groundPlaneMesh, 0f, 0.012f, 0f, 3.8f, 1f, 53.2f, 0f, pathColor, mat = WorldMat.STONE, rim = 0.0f)
        drawPart(groundPlaneMesh, 0f, 0.012f, 0f, 53.2f, 1f, 3.8f, 0f, pathColor, mat = WorldMat.STONE, rim = 0.0f)

        // Spacious Central Circular Plaza stone apron
        drawPart(discMesh, 0f, 0.015f, 0f, 9.6f, 1f, 9.6f, 0f, trimColor, mat = WorldMat.STONE, rim = 0.0f)
        drawPart(discMesh, 0f, 0.017f, 0f, 8.6f, 1f, 8.6f, 0f, pathColor, mat = WorldMat.STONE, rim = 0.0f)

        // Spacious Game zone paved patios with crisp borders
        val patioCoords = listOf(-10.5f to 6.5f, 10.5f to 6.5f, -10.5f to -6.5f, 10.5f to -6.5f)
        patioCoords.forEach { (px, pz) ->
            drawPart(cubeMesh, px, 0.006f, pz, 5.4f, 0.02f, 5.4f, 0f, trimColor, mat = WorldMat.STONE, rim = 0.0f)
            drawPart(cubeMesh, px, 0.012f, pz, 5.0f, 0.02f, 5.0f, 0f, pathColor, mat = WorldMat.STONE, rim = 0.0f)
        }

        // Open Soccer Pitch + Chalk Lines + Mini Goalposts (x=11.5, z=15.0)
        drawPart(cubeMesh, 11.5f, 0.006f, 15.0f, 9.2f, 0.016f, 6.0f, 0f, 0xFF22C55E.toInt(), mat = WorldMat.GRASS, rim = 0.0f)
        drawPart(cubeMesh, 11.5f, 0.016f, 15.0f, 8.6f, 0.006f, 0.09f, 0f, 0xFFF8FAFC.toInt())
        drawPart(cubeMesh, 11.5f, 0.016f, 15.0f, 0.09f, 0.006f, 5.4f, 0f, 0xFFF8FAFC.toInt())
        drawPart(cylMesh, 7.2f, 0.55f, 14.0f, 0.10f, 1.1f, 0.10f, 0f, 0xFFF8FAFC.toInt(), spec = 0.35f)
        drawPart(cylMesh, 7.2f, 0.55f, 16.0f, 0.10f, 1.1f, 0.10f, 0f, 0xFFF8FAFC.toInt(), spec = 0.35f)
        drawPart(cubeMesh, 7.2f, 1.10f, 15.0f, 0.10f, 0.10f, 2.1f, 0f, 0xFFF8FAFC.toInt(), spec = 0.35f)
        drawPart(cylMesh, 15.8f, 0.55f, 14.0f, 0.10f, 1.1f, 0.10f, 0f, 0xFFF8FAFC.toInt(), spec = 0.35f)
        drawPart(cylMesh, 15.8f, 0.55f, 16.0f, 0.10f, 1.1f, 0.10f, 0f, 0xFFF8FAFC.toInt(), spec = 0.35f)
        drawPart(cubeMesh, 15.8f, 1.10f, 15.0f, 0.10f, 0.10f, 2.1f, 0f, 0xFFF8FAFC.toInt(), spec = 0.35f)

        // Central Stepped Fountain with shimmering animated water caustics
        drawPart(cylMesh, 0f, 0.16f, 0f, 4.15f, 0.32f, 4.15f, 0f, 0xFFCBD5E1.toInt(), spec = 0.30f, mat = WorldMat.STONE, rim = 0.22f)
        drawPart(cylMesh, 0f, 0.34f, 0f, 4.35f, 0.08f, 4.35f, 0f, 0xFFE2E8F0.toInt(), spec = 0.35f, mat = WorldMat.STONE, rim = 0.25f)
        val waterEmissive = if (mode == WorldTimeMode.NIGHT) 0.56f else 0.14f
        drawPart(cylMesh, 0f, 0.28f, 0f, 3.65f, 0.10f, 3.65f, 0f, 0xFF0EA5E9.toInt(), emissive = waterEmissive, spec = 0.78f, mat = WorldMat.WATER, rim = 0.35f)
        drawPart(cylMesh, 0f, 0.85f, 0f, 0.65f, 1.3f, 0.65f, 0f, 0xFF94A3B8.toInt(), spec = 0.30f, mat = WorldMat.STONE)
        drawPart(cylMesh, 0f, 1.42f, 0f, 1.55f, 0.18f, 1.55f, 0f, 0xFFE2E8F0.toInt(), spec = 0.35f, mat = WorldMat.STONE, rim = 0.25f)
        val splashY = 1.70f + sin(timeSec * 4.5f) * 0.14f
        drawPart(sphereMesh, 0f, splashY, 0f, 0.44f, 0.58f, 0.44f, 0f, 0xFF7DD3FC.toInt(), emissive = waterEmissive + 0.18f, spec = 0.75f, mat = WorldMat.WATER, rim = 0.4f)
        // Animated water ripple ring
        val rippleScale = 1.1f + (timeSec * 0.9f % 2.1f)
        val rippleAlpha = (1f - ((rippleScale - 1.1f) / 2.1f)).coerceIn(0f, 0.45f)
        queueAlpha(discMesh, 0f, 0.338f, 0f, rippleScale, 1f, rippleScale, 0f, 0xFFBAE6FD.toInt(), rippleAlpha, 0.5f)

        // Cozy Mew Cafe set nicely back at z = -21.0 with open front courtyard + Bistro Parasol tables
        drawPart(cubeMesh, 0f, 1.55f, -21.0f, 7.6f, 3.2f, 4.0f, 0f, 0xFFFDE68A.toInt(), rim = 0.15f)
        drawPart(cubeMesh, 0f, 3.40f, -21.0f, 8.3f, 0.52f, 4.6f, 0f, 0xFFB45309.toInt(), spec = 0.18f, mat = WorldMat.WOOD)
        drawPart(cubeMesh, 0f, 3.78f, -21.0f, 7.0f, 0.24f, 3.8f, 0f, 0xFF92400E.toInt(), mat = WorldMat.WOOD)
        drawPart(cubeMesh, 0f, 2.38f, -18.55f, 7.0f, 0.14f, 1.35f, 0f, 0xFFEC4899.toInt(), spec = 0.22f)
        drawPart(cubeMesh, 0f, 2.40f, -17.95f, 7.0f, 0.10f, 0.22f, 0f, 0xFFFDF2F8.toInt())
        val winGlow = if (mode == WorldTimeMode.NIGHT) 0.92f else 0.22f
        drawPart(cubeMesh, -2.1f, 1.55f, -18.98f, 1.44f, 1.24f, 0.08f, 0f, 0xFF78350F.toInt(), mat = WorldMat.WOOD)
        drawPart(cubeMesh, -2.1f, 1.55f, -18.94f, 1.22f, 1.04f, 0.08f, 0f, 0xFFFDE047.toInt(), emissive = winGlow, spec = 0.5f)
        drawPart(cubeMesh, 2.1f, 1.55f, -18.98f, 1.44f, 1.24f, 0.08f, 0f, 0xFF78350F.toInt(), mat = WorldMat.WOOD)
        drawPart(cubeMesh, 2.1f, 1.55f, -18.94f, 1.22f, 1.04f, 0.08f, 0f, 0xFFFDE047.toInt(), emissive = winGlow, spec = 0.5f)
        drawPart(cubeMesh, 0f, 1.15f, -18.96f, 1.2f, 2.2f, 0.08f, 0f, 0xFF78350F.toInt(), mat = WorldMat.WOOD)
        // Cafe neon sign + cute cat ears on top
        val signGlow = if (mode == WorldTimeMode.NIGHT) 0.88f else 0.28f
        drawPart(cubeMesh, 0f, 2.82f, -18.90f, 2.85f, 0.52f, 0.12f, 0f, 0xFF7C3AED.toInt(), emissive = signGlow)
        drawPart(coneMesh, -0.92f, 3.22f, -18.90f, 0.38f, 0.38f, 0.14f, 0f, 0xFFEC4899.toInt(), emissive = signGlow)
        drawPart(coneMesh, 0.92f, 3.22f, -18.90f, 0.38f, 0.38f, 0.14f, 0f, 0xFFEC4899.toInt(), emissive = signGlow)
        // Cozy Bistro Parasol Tables on Cafe front courtyard (x = +-4.5, z = -17.0)
        listOf(-4.5f to 0xFFEC4899.toInt(), 4.5f to 0xFF0EA5E9.toInt()).forEach { (bx, umbrellaColor) ->
            queueShadow(bx, -17.0f, 1.2f)
            drawPart(cylMesh, bx, 0.36f, -17.0f, 0.10f, 0.72f, 0.10f, 0f, 0xFF334155.toInt(), spec = 0.35f)
            drawPart(cylMesh, bx, 0.74f, -17.0f, 0.95f, 0.06f, 0.95f, 0f, 0xFFF8FAFC.toInt(), spec = 0.35f)
            drawPart(cylMesh, bx, 1.48f, -17.0f, 0.06f, 1.50f, 0.06f, 0f, 0xFF475569.toInt())
            drawPart(coneMesh, bx, 2.35f, -17.0f, 2.15f, 0.48f, 2.15f, 0f, umbrellaColor, spec = 0.2f, rim = 0.25f)
        }

        // Decorative Flower Bushes
        flowerClusters.forEach { (fx, fz, fColor) ->
            queueShadow(fx, fz, 0.72f)
            drawPart(sphereMesh, fx, 0.22f, fz, 0.68f, 0.44f, 0.68f, 0f, 0xFF15803D.toInt(), rim = 0.2f)
            drawPart(sphereMesh, fx - 0.14f, 0.38f, fz + 0.12f, 0.18f, 0.18f, 0.18f, 0f, fColor, emissive = 0.18f, rim = 0.25f)
            drawPart(sphereMesh, fx + 0.16f, 0.36f, fz - 0.10f, 0.16f, 0.16f, 0.16f, 0f, fColor, emissive = 0.18f, rim = 0.25f)
            drawPart(sphereMesh, fx, 0.43f, fz, 0.15f, 0.15f, 0.15f, 0f, 0xFFFFFFFF.toInt(), emissive = 0.18f)
        }

        // Park Benches + Ground Shadows
        WorldMapCatalog.benches.forEach { bench ->
            val rot = bench.yawDeg
            queueShadow(bench.x, bench.z, 1.35f)
            drawPart(cubeMesh, bench.x, 0.42f, bench.z, 1.48f, 0.10f, 0.56f, rot, 0xFFB45309.toInt(), spec = 0.20f, mat = WorldMat.WOOD)
            val backOff = if (rot == 180f) -0.22f else 0.22f
            drawPart(cubeMesh, bench.x, 0.72f, bench.z + backOff, 1.48f, 0.42f, 0.09f, rot, 0xFF92400E.toInt(), mat = WorldMat.WOOD)
            drawPart(cubeMesh, bench.x - 0.58f, 0.21f, bench.z, 0.12f, 0.42f, 0.44f, rot, 0xFF334155.toInt(), spec = 0.3f)
            drawPart(cubeMesh, bench.x + 0.58f, 0.21f, bench.z, 0.12f, 0.42f, 0.44f, rot, 0xFF334155.toInt(), spec = 0.3f)
        }

        // Lush Stylized 4-Cluster Rounded Trees + Ground Shadows
        WorldMapCatalog.trees.forEach { (tx, tz) ->
            queueShadow(tx, tz, 2.25f)
            drawPart(cylMesh, tx, 0.90f, tz, 0.46f, 1.80f, 0.46f, 0f, 0xFF78350F.toInt(), mat = WorldMat.WOOD)
            drawPart(sphereMesh, tx, 2.35f, tz, 2.20f, 1.65f, 2.20f, 0f, 0xFF15803D.toInt(), rim = 0.22f)
            drawPart(sphereMesh, tx - 0.48f, 2.70f, tz + 0.36f, 1.50f, 1.25f, 1.50f, 0f, 0xFF16A34A.toInt(), rim = 0.24f)
            drawPart(sphereMesh, tx + 0.48f, 2.85f, tz - 0.32f, 1.40f, 1.22f, 1.40f, 0f, 0xFF22C55E.toInt(), rim = 0.26f)
            drawPart(sphereMesh, tx, 3.25f, tz, 1.15f, 1.00f, 1.15f, 0f, 0xFF4ADE80.toInt(), rim = 0.28f)
        }

        // Lamp Posts + Lantern Glow + Soft Night Ground Pools
        WorldMapCatalog.lampPosts.forEach { (lx, lz) ->
            queueShadow(lx, lz, 0.70f)
            drawPart(cylMesh, lx, 0.10f, lz, 0.34f, 0.20f, 0.34f, 0f, 0xFF334155.toInt(), spec = 0.35f)
            drawPart(cylMesh, lx, 1.30f, lz, 0.14f, 2.40f, 0.14f, 0f, 0xFF1E293B.toInt(), spec = 0.40f)
            val bulbEmissive = if (mode == WorldTimeMode.NIGHT) 1.0f else if (mode == WorldTimeMode.SUNSET) 0.75f else 0.12f
            val bulbColor = if (mode == WorldTimeMode.DAY) 0xFFE2E8F0.toInt() else 0xFFFDE047.toInt()
            drawPart(sphereMesh, lx, 2.62f, lz, 0.40f, 0.40f, 0.40f, 0f, bulbColor, emissive = bulbEmissive)
            drawPart(coneMesh, lx, 2.86f, lz, 0.58f, 0.22f, 0.58f, 0f, 0xFF334155.toInt(), spec = 0.35f)
            if (mode != WorldTimeMode.DAY) {
                val alphaPool = if (mode == WorldTimeMode.NIGHT) 0.22f else 0.10f
                queueAlpha(discMesh, lx, 0.022f, lz, 4.4f, 1f, 4.4f, 0f, 0xFFFCD34D.toInt(), alphaPool, 0.9f)
                queueAlpha(sphereMesh, lx, 2.62f, lz, 0.95f, 0.95f, 0.95f, 0f, 0xFFFDE68A.toInt(), alphaPool, 1.0f)
            }
        }

        // Sun & Clouds in Day/Sunset, Moon & Low-poly Stars in Night/Sunset
        if (mode == WorldTimeMode.DAY || mode == WorldTimeMode.SUNSET) {
            val sunX = if (mode == WorldTimeMode.DAY) 20f else -26f
            val sunY = if (mode == WorldTimeMode.DAY) 24f else 11.5f
            val sunZ = if (mode == WorldTimeMode.DAY) -32f else -34f
            val sunColor = if (mode == WorldTimeMode.DAY) 0xFFFEF08A.toInt() else 0xFFFB923C.toInt()
            drawPart(sphereMesh, sunX, sunY, sunZ, 3.8f, 3.8f, 3.8f, 0f, sunColor, emissive = 1.0f)
            queueAlpha(sphereMesh, sunX, sunY, sunZ, 5.4f, 5.4f, 5.4f, 0f, sunColor, 0.24f, 1.0f)

            val cloudColor = if (mode == WorldTimeMode.DAY) 0xFFFFFFFF.toInt() else 0xFFFDBA74.toInt()
            val cloudAlpha = if (mode == WorldTimeMode.DAY) 0.90f else 0.72f
            for (cIdx in 0..3) {
                val baseCx = -28f + ((timeSec * (0.45f + cIdx * 0.08f) + cIdx * 14f) % 56f)
                val cy = 17.5f + (cIdx % 2) * 2.4f
                val cz = -26f + (cIdx - 1.5f) * 11f
                queueAlpha(sphereMesh, baseCx, cy, cz, 4.2f, 1.5f, 2.4f, 0f, cloudColor, cloudAlpha, 0.75f)
                queueAlpha(sphereMesh, baseCx - 1.8f, cy - 0.2f, cz + 0.3f, 2.8f, 1.2f, 2.0f, 0f, cloudColor, cloudAlpha, 0.75f)
                queueAlpha(sphereMesh, baseCx + 1.8f, cy - 0.15f, cz - 0.2f, 2.9f, 1.25f, 2.0f, 0f, cloudColor, cloudAlpha, 0.75f)
            }
        }
        if (mode != WorldTimeMode.DAY) {
            drawPart(sphereMesh, -18f, 21f, -34f, 3.4f, 3.4f, 3.4f, 0f, 0xFFFEF9C3.toInt(), emissive = 1.0f)
            nightSkyStars.forEachIndexed { i, s ->
                val pulse = 0.8f + 0.25f * sin(timeSec * 2.5f + i)
                drawPart(starMesh, s[0], s[1], s[2], s[3] * pulse, s[3] * pulse, s[3] * pulse, 0f, 0xFFFFFFFF.toInt(), emissive = 1.0f)
            }
        }

        // Spacious Boundary Hedges around 56m x 56m park
        val bound = WorldMapCatalog.WORLD_HALF_EXTENT + 0.6f
        for (k in -25..25 step 5) {
            drawPart(cubeMesh, k.toFloat(), 0.35f, bound, 3.8f, 0.7f, 0.48f, 0f, 0xFF166534.toInt())
            drawPart(cubeMesh, k.toFloat(), 0.35f, -bound, 3.8f, 0.7f, 0.48f, 0f, 0xFF166534.toInt())
            drawPart(cubeMesh, bound, 0.35f, k.toFloat(), 0.48f, 0.7f, 3.8f, 0f, 0xFF166534.toInt())
            drawPart(cubeMesh, -bound, 0.35f, k.toFloat(), 0.48f, 0.7f, 3.8f, 0f, 0xFF166534.toInt())
        }
    }

    private fun drawTablesAndBoards(snap: WorldRenderSnapshot, timeSec: Float) {
        WorldMapCatalog.tables.forEach { table ->
            queueShadow(table.x, table.z, 1.45f)
            drawPart(cylMesh, table.x, 0.36f, table.z, 0.24f, 0.72f, 0.24f, 0f, 0xFF5C3A21.toInt(), spec = 0.2f)
            drawPart(cylMesh, table.x, 0.04f, table.z, 0.62f, 0.08f, 0.62f, 0f, 0xFF451A03.toInt())
            drawPart(cubeMesh, table.x, 0.74f, table.z, 1.42f, 0.10f, 1.42f, 0f, 0xFF92400E.toInt(), spec = 0.22f)

            // Two chairs facing each other (Seat 0 & Seat 1)
            listOf(table.seat0, table.seat1).forEachIndexed { seatIdx, seat ->
                queueShadow(seat.x, seat.z, 0.75f)
                drawPart(cubeMesh, seat.x, 0.40f, seat.z, 0.56f, 0.08f, 0.56f, seat.yawDeg, 0xFFB45309.toInt(), spec = 0.15f)
                drawPart(cubeMesh, seat.x - 0.22f, 0.20f, seat.z, 0.08f, 0.40f, 0.48f, seat.yawDeg, 0xFF451A03.toInt())
                drawPart(cubeMesh, seat.x + 0.22f, 0.20f, seat.z, 0.08f, 0.40f, 0.48f, seat.yawDeg, 0xFF451A03.toInt())
                val backDz = if (seatIdx == 0) 0.24f else -0.24f
                drawPart(cubeMesh, seat.x, 0.68f, seat.z + backDz, 0.56f, 0.48f, 0.08f, seat.yawDeg, 0xFF78350F.toInt())
            }

            // Tabletop 3D Game Board
            val emissiveBoard = if (snap.timeMode == WorldTimeMode.NIGHT) 0.46f else 0.12f
            if (table.gameType == WorldTableGameType.LUDO) {
                drawPart(cubeMesh, table.x, 0.80f, table.z, 1.06f, 0.04f, 1.06f, 0f, 0xFFF8FAFC.toInt(), emissive = emissiveBoard)
                drawPart(cubeMesh, table.x - 0.29f, 0.825f, table.z + 0.29f, 0.38f, 0.02f, 0.38f, 0f, 0xFFEF4444.toInt(), emissive = emissiveBoard)
                drawPart(cubeMesh, table.x - 0.29f, 0.825f, table.z - 0.29f, 0.38f, 0.02f, 0.38f, 0f, 0xFFF59E0B.toInt(), emissive = emissiveBoard)
                drawPart(cubeMesh, table.x + 0.29f, 0.825f, table.z - 0.29f, 0.38f, 0.02f, 0.38f, 0f, 0xFF3B82F6.toInt(), emissive = emissiveBoard)
                drawPart(cubeMesh, table.x + 0.29f, 0.825f, table.z + 0.29f, 0.38f, 0.02f, 0.38f, 0f, 0xFF10B981.toInt(), emissive = emissiveBoard)
                drawPart(cubeMesh, table.x, 0.83f, table.z, 0.22f, 0.02f, 0.22f, 0f, 0xFFFDE047.toInt(), emissive = emissiveBoard + 0.15f)
                val ludo = snap.ludoStates[table.id] ?: LudoGameState(tableId = table.id)
                ludo.redTokens.forEachIndexed { idx, p ->
                    val (r, c) = WorldGamesLogic.tokenGridCoord(0, idx, p)
                    val tx = table.x + (c - 7f) * 0.062f
                    val tz = table.z + (r - 7f) * 0.062f
                    drawPart(cylMesh, tx, 0.87f, tz, 0.055f, 0.08f, 0.055f, 0f, 0xFFDC2626.toInt(), emissive = 0.25f, spec = 0.5f)
                }
                ludo.blueTokens.forEachIndexed { idx, p ->
                    val (r, c) = WorldGamesLogic.tokenGridCoord(1, idx, p)
                    val tx = table.x + (c - 7f) * 0.062f
                    val tz = table.z + (r - 7f) * 0.062f
                    drawPart(cylMesh, tx, 0.87f, tz, 0.055f, 0.08f, 0.055f, 0f, 0xFF2563EB.toInt(), emissive = 0.25f, spec = 0.5f)
                }
            } else {
                drawPart(cubeMesh, table.x, 0.80f, table.z, 0.98f, 0.04f, 0.98f, 0f, 0xFF1E293B.toInt(), emissive = emissiveBoard)
                drawPart(cubeMesh, table.x - 0.15f, 0.825f, table.z, 0.03f, 0.015f, 0.84f, 0f, 0xFF38BDF8.toInt(), emissive = 0.55f)
                drawPart(cubeMesh, table.x + 0.15f, 0.825f, table.z, 0.03f, 0.015f, 0.84f, 0f, 0xFF38BDF8.toInt(), emissive = 0.55f)
                drawPart(cubeMesh, table.x, 0.825f, table.z - 0.15f, 0.84f, 0.015f, 0.03f, 0f, 0xFF38BDF8.toInt(), emissive = 0.55f)
                drawPart(cubeMesh, table.x, 0.825f, table.z + 0.15f, 0.84f, 0.015f, 0.03f, 0f, 0xFF38BDF8.toInt(), emissive = 0.55f)
                val ttt = snap.tttStates[table.id] ?: TicTacToeState(tableId = table.id)
                ttt.cells.forEachIndexed { idx, mark ->
                    if (mark == 0 || mark == 1) {
                        val r = idx / 3
                        val c = idx % 3
                        val cx = table.x + (c - 1) * 0.28f
                        val cz = table.z + (r - 1) * 0.28f
                        if (mark == 0) {
                            drawPart(cubeMesh, cx, 0.855f, cz, 0.20f, 0.04f, 0.055f, 45f, 0xFFF43F5E.toInt(), emissive = 0.45f)
                            drawPart(cubeMesh, cx, 0.855f, cz, 0.20f, 0.04f, 0.055f, -45f, 0xFFF43F5E.toInt(), emissive = 0.45f)
                        } else {
                            drawPart(cylMesh, cx, 0.855f, cz, 0.18f, 0.05f, 0.18f, 0f, 0xFF22D3EE.toInt(), emissive = 0.45f)
                        }
                    }
                }
            }
            if (snap.timeMode == WorldTimeMode.NIGHT) {
                val bob = 0.02f * sin(timeSec * 3f)
                queueAlpha(sphereMesh, table.x, 1.35f + bob, table.z, 0.14f, 0.14f, 0.14f, 0f, 0xFFFDE68A.toInt(), 0.72f, 1.0f)
            }
        }
    }

    private fun drawParkBall(ball: ParkBallState) {
        queueShadow(ball.x, ball.z, 0.60f)
        drawPart(sphereMesh, ball.x, 0.27f, ball.z, 0.54f, 0.54f, 0.54f, 0f, 0xFFFFFFFF.toInt(), emissive = 0.12f, spec = 0.45f)
        drawPart(sphereMesh, ball.x, 0.27f, ball.z, 0.555f, 0.20f, 0.555f, (ball.x + ball.z) * 40f, 0xFF1E293B.toInt(), emissive = 0.05f, spec = 0.35f)
    }

    private fun drawStars(stars: List<CollectibleStar>, nowMs: Long, timeSec: Float) {
        stars.forEach { star ->
            if (star.collectedAtMs == 0L || (nowMs - star.collectedAtMs) > 25_000L) {
                val bobY = 0.85f + sin(timeSec * 3.2f + star.id) * 0.15f
                val spin = timeSec * 90f + star.id * 35f
                queueShadow(star.x, star.z, 0.48f)
                drawPart(starMesh, star.x, bobY, star.z, 0.50f, 0.54f, 0.50f, spin, 0xFFFACC15.toInt(), emissive = 0.88f, spec = 0.8f)
            }
        }
    }

    private fun drawCharacter(player: WorldPlayerState, timeSec: Float, nowMs: Long) {
        val av = player.avatar
        val s = av.bodyScale.coerceIn(0.86f, 1.16f)
        val seated = player.seatId != null
        val emoteActive = player.emote != AvatarEmote.NONE && nowMs < player.emoteExpiresAtMs

        val danceY = if (emoteActive && player.emote == AvatarEmote.DANCE) abs(sin(timeSec * 8f)) * 0.16f else 0f
        val danceYaw = if (emoteActive && player.emote == AvatarEmote.DANCE) sin(timeSec * 6f) * 24f else 0f

        val baseX = player.x
        val baseY = (if (seated) 0.16f else player.jumpOffset) + danceY
        val baseZ = player.z
        val yaw = player.yawDeg + danceYaw

        val legSwing = if (!seated && player.isMoving) sin(player.walkPhase) * 32f else 0f
        val armSwing = if (!seated && player.isMoving) -sin(player.walkPhase) * 32f else 0f

        val skin = av.skinHex()
        val shirt = av.shirtColorHex
        val pants = av.pantsColorHex
        val shoes = av.shoesColorHex

        // Ground contact shadow (shrinks subtly while jumping)
        if (!previewOnly && !seated) {
            val shadowScale = (0.72f * s * (1f - player.jumpOffset * 0.25f)).coerceAtLeast(0.35f)
            queueShadow(baseX, baseZ, shadowScale)
        }

        // Speaking glow ring around feet
        if (player.isSpeaking) {
            queueAlpha(discMesh, baseX, 0.025f, baseZ, 1.05f * s, 1f, 1.05f * s, 0f, 0xFF10B981.toInt(), 0.70f, 1.0f)
        }

        // Legs + Rounded Sneaker Shoes + White Rubber Soles
        if (seated) {
            drawLocalPart(baseX, baseY, baseZ, yaw, -0.12f * s, 0.30f * s, 0.14f * s, 0.15f * s, 0.15f * s, 0.34f * s, 0f, pants, cylMesh, rim = 0.30f)
            drawLocalPart(baseX, baseY, baseZ, yaw, 0.12f * s, 0.30f * s, 0.14f * s, 0.15f * s, 0.15f * s, 0.34f * s, 0f, pants, cylMesh, rim = 0.30f)
            drawLocalPart(baseX, baseY, baseZ, yaw, -0.12f * s, 0.14f * s, 0.27f * s, 0.14f * s, 0.28f * s, 0.14f * s, 0f, pants, cylMesh, rim = 0.30f)
            drawLocalPart(baseX, baseY, baseZ, yaw, 0.12f * s, 0.14f * s, 0.27f * s, 0.14f * s, 0.28f * s, 0.14f * s, 0f, pants, cylMesh, rim = 0.30f)
            drawLocalPart(baseX, baseY, baseZ, yaw, -0.12f * s, 0.0f, 0.31f * s, 0.16f * s, 0.11f * s, 0.24f * s, 0f, shoes, sphereMesh, spec = 0.35f, rim = 0.32f)
            drawLocalPart(baseX, baseY, baseZ, yaw, 0.12f * s, 0.0f, 0.31f * s, 0.16f * s, 0.11f * s, 0.24f * s, 0f, shoes, sphereMesh, spec = 0.35f, rim = 0.32f)
            drawLocalPart(baseX, baseY, baseZ, yaw, -0.12f * s, -0.045f * s, 0.31f * s, 0.165f * s, 0.035f * s, 0.245f * s, 0f, 0xFFF8FAFC.toInt(), sphereMesh)
            drawLocalPart(baseX, baseY, baseZ, yaw, 0.12f * s, -0.045f * s, 0.31f * s, 0.165f * s, 0.035f * s, 0.245f * s, 0f, 0xFFF8FAFC.toInt(), sphereMesh)
        } else {
            drawLocalLimb(baseX, baseY, baseZ, yaw, -0.12f * s, 0.44f * s, 0f, 0.16f * s, 0.40f * s, 0.16f * s, legSwing, pants, mesh = cylMesh)
            drawLocalLimb(baseX, baseY, baseZ, yaw, -0.12f * s, 0.44f * s, 0f, 0.17f * s, 0.11f * s, 0.24f * s, legSwing, shoes, childOffsetY = -0.39f * s, childOffsetZ = 0.03f * s, mesh = sphereMesh)
            drawLocalLimb(baseX, baseY, baseZ, yaw, 0.12f * s, 0.44f * s, 0f, 0.16f * s, 0.40f * s, 0.16f * s, -legSwing, pants, mesh = cylMesh)
            drawLocalLimb(baseX, baseY, baseZ, yaw, 0.12f * s, 0.44f * s, 0f, 0.17f * s, 0.11f * s, 0.24f * s, -legSwing, shoes, childOffsetY = -0.39f * s, childOffsetZ = 0.03f * s, mesh = sphereMesh)
        }

        // Rounded Torso + Neck
        drawLocalPart(baseX, baseY, baseZ, yaw, 0f, 0.72f * s, 0f, 0.46f * s, 0.50f * s, 0.28f * s, 0f, shirt, cylMesh, rim = 0.32f)
        drawLocalPart(baseX, baseY, baseZ, yaw, 0f, 0.99f * s, 0f, 0.14f * s, 0.10f * s, 0.14f * s, 0f, skin, cylMesh, rim = 0.28f)
        when (av.outfitStyle) {
            OutfitStyle.HOODIE -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, 0.92f * s, -0.13f * s, 0.36f * s, 0.18f * s, 0.15f * s, 0f, shirt, sphereMesh, rim = 0.30f)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, 0.58f * s, 0.14f * s, 0.26f * s, 0.14f * s, 0.04f * s, 0f, shirt, rim = 0.25f)
            }
            OutfitStyle.JACKET -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, 0.72f * s, 0.142f * s, 0.11f * s, 0.46f * s, 0.03f * s, 0f, 0xFFF8FAFC.toInt())
            }
            OutfitStyle.DRESS -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, 0.46f * s, 0f, 0.56f * s, 0.24f * s, 0.42f * s, 0f, shirt, coneMesh, rim = 0.30f)
            }
            OutfitStyle.SPORTY -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, 0.75f * s, 0.142f * s, 0.44f * s, 0.10f * s, 0.03f * s, 0f, 0xFFFFFFFF.toInt())
            }
            OutfitStyle.TEE -> Unit
        }

        // Rounded Shoulders, Sleeves & Hands
        val waveRightPitch = if (emoteActive && player.emote == AvatarEmote.WAVE) -135f + sin(timeSec * 12f) * 28f
        else if (seated) -45f
        else -armSwing
        val leftArmPitch = if (seated) -45f else armSwing

        val sleeveColor = if (av.outfitStyle == OutfitStyle.TEE) skin else shirt
        drawLocalPart(baseX, baseY, baseZ, yaw, -0.29f * s, 0.90f * s, 0f, 0.15f * s, 0.15f * s, 0.15f * s, 0f, sleeveColor, sphereMesh, rim = 0.30f)
        drawLocalPart(baseX, baseY, baseZ, yaw, 0.29f * s, 0.90f * s, 0f, 0.15f * s, 0.15f * s, 0.15f * s, 0f, sleeveColor, sphereMesh, rim = 0.30f)

        drawLocalLimb(baseX, baseY, baseZ, yaw, -0.30f * s, 0.90f * s, 0f, 0.13f * s, 0.38f * s, 0.13f * s, leftArmPitch, sleeveColor, mesh = cylMesh)
        drawLocalLimb(baseX, baseY, baseZ, yaw, -0.30f * s, 0.90f * s, 0f, 0.13f * s, 0.13f * s, 0.13f * s, leftArmPitch, skin, childOffsetY = -0.39f * s, mesh = sphereMesh)

        drawLocalLimb(baseX, baseY, baseZ, yaw, 0.30f * s, 0.90f * s, 0f, 0.13f * s, 0.38f * s, 0.13f * s, waveRightPitch, sleeveColor, mesh = cylMesh)
        drawLocalLimb(baseX, baseY, baseZ, yaw, 0.30f * s, 0.90f * s, 0f, 0.13f * s, 0.13f * s, 0.13f * s, waveRightPitch, skin, childOffsetY = -0.39f * s, mesh = sphereMesh)

        // Head Shape + Cute Ears
        val headScaleX = when (av.headShape) {
            HeadShape.ROUND -> 0.54f
            HeadShape.OVAL -> 0.47f
            HeadShape.CHIBI -> 0.58f
            HeadShape.SQUARE -> 0.50f
        } * s
        val headScaleY = when (av.headShape) {
            HeadShape.ROUND -> 0.50f
            HeadShape.OVAL -> 0.54f
            HeadShape.CHIBI -> 0.48f
            HeadShape.SQUARE -> 0.47f
        } * s
        val headCenterY = 1.25f * s
        val headMesh = if (av.headShape == HeadShape.SQUARE) cubeMesh else sphereMesh
        drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY, 0f, headScaleX, headScaleY, 0.50f * s, 0f, skin, headMesh, rim = 0.34f)
        drawLocalPart(baseX, baseY, baseZ, yaw, -(headScaleX * 0.50f), headCenterY - 0.01f * s, 0f, 0.08f * s, 0.11f * s, 0.08f * s, 0f, skin, sphereMesh, rim = 0.28f)
        drawLocalPart(baseX, baseY, baseZ, yaw, (headScaleX * 0.50f), headCenterY - 0.01f * s, 0f, 0.08f * s, 0.11f * s, 0.08f * s, 0f, skin, sphereMesh, rim = 0.28f)

        // Smooth Face Features cleanly offset in front of curved head (+Z)
        val faceZ = 0.235f * s
        when (av.eyeStyle) {
            EyeStyle.CUTE_ROUND, EyeStyle.SPARKLE -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.095f * s, headCenterY + 0.02f * s, faceZ, 0.090f * s, 0.100f * s, 0.04f * s, 0f, 0xFFFFFFFF.toInt(), sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.095f * s, headCenterY + 0.02f * s, faceZ, 0.090f * s, 0.100f * s, 0.04f * s, 0f, 0xFFFFFFFF.toInt(), sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.095f * s, headCenterY + 0.02f * s, faceZ + 0.016f * s, 0.062f * s, 0.072f * s, 0.03f * s, 0f, av.eyeColorHex, sphereMesh, spec = 0.6f)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.095f * s, headCenterY + 0.02f * s, faceZ + 0.016f * s, 0.062f * s, 0.072f * s, 0.03f * s, 0f, av.eyeColorHex, sphereMesh, spec = 0.6f)
                val sparkleSize = if (av.eyeStyle == EyeStyle.SPARKLE) 0.028f * s else 0.020f * s
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.080f * s, headCenterY + 0.042f * s, faceZ + 0.028f * s, sparkleSize, sparkleSize, 0.02f * s, 0f, 0xFFFFFFFF.toInt(), sphereMesh, emissive = 0.95f)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.110f * s, headCenterY + 0.042f * s, faceZ + 0.028f * s, sparkleSize, sparkleSize, 0.02f * s, 0f, 0xFFFFFFFF.toInt(), sphereMesh, emissive = 0.95f)
            }
            EyeStyle.HAPPY_ARC -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.095f * s, headCenterY + 0.02f * s, faceZ + 0.012f * s, 0.092f * s, 0.030f * s, 0.03f * s, 0f, av.eyeColorHex, sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.095f * s, headCenterY + 0.02f * s, faceZ + 0.012f * s, 0.092f * s, 0.030f * s, 0.03f * s, 0f, av.eyeColorHex, sphereMesh)
            }
            EyeStyle.COOL_SHARP -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.095f * s, headCenterY + 0.02f * s, faceZ + 0.012f * s, 0.092f * s, 0.050f * s, 0.03f * s, 0f, av.eyeColorHex)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.095f * s, headCenterY + 0.02f * s, faceZ + 0.012f * s, 0.092f * s, 0.050f * s, 0.03f * s, 0f, av.eyeColorHex)
            }
            EyeStyle.WINK -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.095f * s, headCenterY + 0.02f * s, faceZ + 0.012f * s, 0.072f * s, 0.082f * s, 0.03f * s, 0f, av.eyeColorHex, sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.095f * s, headCenterY + 0.02f * s, faceZ + 0.014f * s, 0.092f * s, 0.024f * s, 0.025f * s, 0f, 0xFF1F2937.toInt(), sphereMesh)
            }
        }

        // Subtle Nose Dot
        drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY - 0.032f * s, faceZ + 0.016f * s, 0.036f * s, 0.028f * s, 0.03f * s, 0f, skin, sphereMesh)

        // Smooth Brows
        val browH = if (av.browStyle == BrowStyle.THICK) 0.034f * s else 0.020f * s
        val browYOff = if (av.browStyle == BrowStyle.ARCHED) 0.098f * s else 0.088f * s
        drawLocalPart(baseX, baseY, baseZ, yaw, -0.095f * s, headCenterY + browYOff, faceZ + 0.014f * s, 0.095f * s, browH, 0.025f * s, 0f, av.hairColorHex, sphereMesh)
        drawLocalPart(baseX, baseY, baseZ, yaw, 0.095f * s, headCenterY + browYOff, faceZ + 0.014f * s, 0.095f * s, browH, 0.025f * s, 0f, av.hairColorHex, sphereMesh)

        // Blush
        if (av.blushEnabled) {
            drawLocalPart(baseX, baseY, baseZ, yaw, -0.142f * s, headCenterY - 0.042f * s, faceZ + 0.005f * s, 0.070f * s, 0.038f * s, 0.02f * s, 0f, 0xFFF472B6.toInt(), sphereMesh)
            drawLocalPart(baseX, baseY, baseZ, yaw, 0.142f * s, headCenterY - 0.042f * s, faceZ + 0.005f * s, 0.070f * s, 0.038f * s, 0.02f * s, 0f, 0xFFF472B6.toInt(), sphereMesh)
        }

        // Mouth
        when (av.mouthStyle) {
            MouthStyle.SMILE -> drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY - 0.092f * s, faceZ + 0.012f * s, 0.095f * s, 0.026f * s, 0.022f * s, 0f, 0xFFB91C1C.toInt(), sphereMesh)
            MouthStyle.BIG_GRIN -> drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY - 0.092f * s, faceZ + 0.012f * s, 0.125f * s, 0.052f * s, 0.025f * s, 0f, 0xFFFFFFFF.toInt(), sphereMesh)
            MouthStyle.CAT_SMILE -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.024f * s, headCenterY - 0.092f * s, faceZ + 0.012f * s, 0.048f * s, 0.024f * s, 0.022f * s, 0f, 0xFFBE185D.toInt(), sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.024f * s, headCenterY - 0.092f * s, faceZ + 0.012f * s, 0.048f * s, 0.024f * s, 0.022f * s, 0f, 0xFFBE185D.toInt(), sphereMesh)
            }
            MouthStyle.CALM -> drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY - 0.092f * s, faceZ + 0.012f * s, 0.068f * s, 0.018f * s, 0.02f * s, 0f, 0xFF7C2D12.toInt(), sphereMesh)
            MouthStyle.SURPRISED -> drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY - 0.094f * s, faceZ + 0.014f * s, 0.058f * s, 0.062f * s, 0.025f * s, 0f, 0xFF9F1239.toInt(), sphereMesh)
        }

        // Glasses (queued in alpha pass)
        if (av.glassesStyle != GlassesStyle.NONE) {
            val gColor = if (av.glassesStyle == GlassesStyle.SUNGLASSES) 0xFF0F172A.toInt() else 0xFFD4AF37.toInt()
            val gAlpha = if (av.glassesStyle == GlassesStyle.SUNGLASSES) 0.90f else 0.55f
            drawLocalPartAlpha(baseX, baseY, baseZ, yaw, -0.095f * s, headCenterY + 0.02f * s, faceZ + 0.036f * s, 0.12f * s, 0.088f * s, 0.02f * s, 0f, gColor, gAlpha, cubeMesh)
            drawLocalPartAlpha(baseX, baseY, baseZ, yaw, 0.095f * s, headCenterY + 0.02f * s, faceZ + 0.036f * s, 0.12f * s, 0.088f * s, 0.02f * s, 0f, gColor, gAlpha, cubeMesh)
            drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.03f * s, faceZ + 0.038f * s, 0.08f * s, 0.02f * s, 0.02f * s, 0f, gColor)
        }

        drawAvatarHair(av, baseX, baseY, baseZ, yaw, headCenterY, s)
        drawAvatarHat(av, baseX, baseY, baseZ, yaw, headCenterY, s)
    }

    private fun drawAvatarHair(
        av: WorldAvatarConfig,
        baseX: Float, baseY: Float, baseZ: Float, yaw: Float,
        headCenterY: Float, s: Float
    ) {
        val hc = av.hairColorHex
        drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.16f * s, -0.03f * s, 0.55f * s, 0.25f * s, 0.53f * s, 0f, hc, sphereMesh)
        when (av.hairStyle) {
            HairStyle.SHORT_SPIKY -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.10f * s, headCenterY + 0.30f * s, 0.05f * s, 0.16f * s, 0.18f * s, 0.16f * s, 0f, hc, coneMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.04f * s, headCenterY + 0.32f * s, 0.08f * s, 0.18f * s, 0.20f * s, 0.18f * s, 0f, hc, coneMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.14f * s, headCenterY + 0.28f * s, 0.0f, 0.15f * s, 0.16f * s, 0.15f * s, 0f, hc, coneMesh)
            }
            HairStyle.SIDE_PART -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.06f * s, headCenterY + 0.18f * s, 0.18f * s, 0.38f * s, 0.12f * s, 0.18f * s, 12f, hc, sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.04f * s, -0.22f * s, 0.50f * s, 0.36f * s, 0.14f * s, 0f, hc, sphereMesh)
            }
            HairStyle.BOB_CUT -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.24f * s, headCenterY - 0.02f * s, -0.02f * s, 0.13f * s, 0.42f * s, 0.40f * s, 0f, hc, sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.24f * s, headCenterY - 0.02f * s, -0.02f * s, 0.13f * s, 0.42f * s, 0.40f * s, 0f, hc, sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY - 0.03f * s, -0.22f * s, 0.52f * s, 0.44f * s, 0.16f * s, 0f, hc, sphereMesh)
            }
            HairStyle.LONG_WAVY -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.25f * s, headCenterY - 0.15f * s, -0.04f * s, 0.14f * s, 0.64f * s, 0.36f * s, 0f, hc, sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.25f * s, headCenterY - 0.15f * s, -0.04f * s, 0.14f * s, 0.64f * s, 0.36f * s, 0f, hc, sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY - 0.22f * s, -0.22f * s, 0.54f * s, 0.72f * s, 0.18f * s, 0f, hc, sphereMesh)
            }
            HairStyle.PONYTAIL -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.02f * s, -0.32f * s, 0.18f * s, 0.44f * s, 0.18f * s, 0f, hc, sphereMesh)
            }
            HairStyle.CURLY_AFRO -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.18f * s, -0.04f * s, 0.70f * s, 0.44f * s, 0.68f * s, 0f, hc, sphereMesh)
            }
            HairStyle.BUN -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.34f * s, -0.06f * s, 0.26f * s, 0.24f * s, 0.26f * s, 0f, hc, sphereMesh)
            }
            HairStyle.BUZZ -> Unit
        }
    }

    private fun drawAvatarHat(
        av: WorldAvatarConfig,
        baseX: Float, baseY: Float, baseZ: Float, yaw: Float,
        headCenterY: Float, s: Float
    ) {
        val htc = av.hatColorHex
        when (av.hatStyle) {
            HatStyle.NONE -> Unit
            HatStyle.CAP -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.24f * s, -0.02f * s, 0.56f * s, 0.20f * s, 0.54f * s, 0f, htc, sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.18f * s, 0.31f * s, 0.44f * s, 0.045f * s, 0.26f * s, 0f, htc, cylMesh)
            }
            HatStyle.BEANIE -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.26f * s, -0.02f * s, 0.57f * s, 0.26f * s, 0.56f * s, 0f, htc, sphereMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.41f * s, -0.02f * s, 0.14f * s, 0.14f * s, 0.14f * s, 0f, 0xFFFFFFFF.toInt(), sphereMesh)
            }
            HatStyle.CAT_EARS -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.17f * s, headCenterY + 0.35f * s, 0f, 0.14f * s, 0.18f * s, 0.12f * s, 0f, htc, coneMesh)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.17f * s, headCenterY + 0.35f * s, 0f, 0.14f * s, 0.18f * s, 0.12f * s, 0f, htc, coneMesh)
            }
            HatStyle.CROWN -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.31f * s, 0f, 0.38f * s, 0.10f * s, 0.38f * s, 0f, 0xFFFACC15.toInt(), cylMesh, emissive = 0.45f, spec = 0.7f)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.40f * s, 0.12f * s, 0.09f * s, 0.13f * s, 0.09f * s, 0f, 0xFFFDE047.toInt(), coneMesh, emissive = 0.55f)
                drawLocalPart(baseX, baseY, baseZ, yaw, -0.12f * s, headCenterY + 0.39f * s, 0.10f * s, 0.09f * s, 0.12f * s, 0.09f * s, 0f, 0xFFFDE047.toInt(), coneMesh, emissive = 0.55f)
                drawLocalPart(baseX, baseY, baseZ, yaw, 0.12f * s, headCenterY + 0.39f * s, 0.10f * s, 0.09f * s, 0.12f * s, 0.09f * s, 0f, 0xFFFDE047.toInt(), coneMesh, emissive = 0.55f)
            }
            HatStyle.HEADBAND -> {
                drawLocalPart(baseX, baseY, baseZ, yaw, 0f, headCenterY + 0.16f * s, 0f, 0.56f * s, 0.07f * s, 0.54f * s, 0f, htc, cylMesh)
            }
        }
    }

    private fun drawLocalPart(
        baseX: Float, baseY: Float, baseZ: Float, yaw: Float,
        lx: Float, ly: Float, lz: Float,
        sx: Float, sy: Float, sz: Float,
        localRotY: Float,
        colorHex: Int,
        mesh: GlMesh = cubeMesh,
        emissive: Float = 0f,
        spec: Float = 0f,
        mat: Float = WorldMat.PLAIN,
        rim: Float = 0.24f
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, baseX, baseY, baseZ)
        Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, lx, ly, lz)
        if (localRotY != 0f) Matrix.rotateM(modelMatrix, 0, localRotY, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        renderMesh(mesh, colorHex, 1f, emissive, spec, mat, rim)
    }

    private fun drawLocalPartAlpha(
        baseX: Float, baseY: Float, baseZ: Float, yaw: Float,
        lx: Float, ly: Float, lz: Float,
        sx: Float, sy: Float, sz: Float,
        localRotY: Float,
        colorHex: Int,
        alpha: Float,
        mesh: GlMesh
    ) {
        val rad = Math.toRadians(yaw.toDouble())
        val cosY = cos(rad).toFloat()
        val sinY = sin(rad).toFloat()
        val wx = baseX + lx * cosY + lz * sinY
        val wz = baseZ - lx * sinY + lz * cosY
        queueAlpha(mesh, wx, baseY + ly, wz, sx, sy, sz, yaw + localRotY, colorHex, alpha, 0.1f)
    }

    private fun drawLocalLimb(
        baseX: Float, baseY: Float, baseZ: Float, yaw: Float,
        pivotX: Float, pivotY: Float, pivotZ: Float,
        sx: Float, sy: Float, sz: Float,
        pitchDeg: Float,
        colorHex: Int,
        childOffsetY: Float = -sy * 0.5f,
        childOffsetZ: Float = 0f,
        mesh: GlMesh = cubeMesh
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, baseX, baseY, baseZ)
        Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, pivotX, pivotY, pivotZ)
        if (pitchDeg != 0f) Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, childOffsetY, childOffsetZ)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        renderMesh(mesh, colorHex, 1f, 0f, 0f, WorldMat.PLAIN, 0.28f)
    }

    private fun drawPart(
        mesh: GlMesh,
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        yawDeg: Float,
        colorHex: Int,
        emissive: Float = 0f,
        spec: Float = 0f,
        mat: Float = WorldMat.PLAIN,
        rim: Float = 0.08f
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (yawDeg != 0f) Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        renderMesh(mesh, colorHex, 1f, emissive, spec, mat, rim)
    }

    private fun queueShadow(x: Float, z: Float, diameter: Float) {
        queueAlpha(discMesh, x, 0.019f, z, diameter, 1f, diameter, 0f, 0xFF020617.toInt(), 0.28f, 0f)
    }

    private fun queueAlpha(
        mesh: GlMesh,
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        yawDeg: Float,
        colorHex: Int,
        alpha: Float,
        emissive: Float
    ) {
        alphaQueue.add(AlphaDrawCmd(mesh, x, y, z, sx, sy, sz, yawDeg, colorHex, alpha, emissive))
    }

    private fun flushAlphaQueue() {
        if (alphaQueue.isEmpty()) return
        GLES20.glDepthMask(false)
        for (i in 0 until alphaQueue.size) {
            val cmd = alphaQueue[i]
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, cmd.x, cmd.y, cmd.z)
            if (cmd.yawDeg != 0f) Matrix.rotateM(modelMatrix, 0, cmd.yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, cmd.sx, cmd.sy, cmd.sz)
            renderMesh(cmd.mesh, cmd.colorHex, cmd.alpha, cmd.emissive, 0f, WorldMat.PLAIN, 0f)
        }
        GLES20.glDepthMask(true)
    }

    private fun renderMesh(
        mesh: GlMesh,
        colorHex: Int,
        alpha: Float,
        emissive: Float,
        specStrength: Float,
        matType: Float,
        rimStrength: Float
    ) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)

        val r = ((colorHex ushr 16) and 0xFF) / 255f
        val g = ((colorHex ushr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        GLES20.glUniform4f(uColorLoc, r, g, b, alpha)
        GLES20.glUniform1f(uEmissiveLoc, emissive)
        GLES20.glUniform1f(uSpecStrengthLoc, specStrength)
        GLES20.glUniform1f(uMatTypeLoc, matType)
        GLES20.glUniform1f(uRimStrengthLoc, rimStrength)

        mesh.bindAndDraw(aPositionLoc, aNormalLoc)
    }

    private fun emitProjectedTags(players: List<WorldPlayerState>, nowMs: Long) {
        val vec = FloatArray(4)
        val out = FloatArray(4)
        val tags = players.map { p ->
            val headTopY = (if (p.seatId != null) 0.16f else p.jumpOffset) + 1.82f * p.avatar.bodyScale
            vec[0] = p.x
            vec[1] = headTopY
            vec[2] = p.z
            vec[3] = 1f
            Matrix.multiplyMV(out, 0, vpMatrix, 0, vec, 0)
            val w = out[3]
            val visible = w > 0.2f
            val xNorm = if (visible) ((out[0] / w) + 1f) * 0.5f else -1f
            val yNorm = if (visible) (1f - (out[1] / w)) * 0.5f else -1f
            val activeBubble = if (nowMs < p.chatBubbleExpiresAtMs) p.chatBubble else ""
            val activeEmote = if (nowMs < p.emoteExpiresAtMs) p.emote.emoji else ""
            ProjectedTagAnchor(
                uid = p.uid,
                displayName = p.displayName,
                chatBubble = activeBubble,
                emoteEmoji = activeEmote,
                isSpeaking = p.isSpeaking,
                xNorm = xNorm,
                yNorm = yNorm,
                visible = visible && xNorm in -0.1f..1.1f && yNorm in -0.1f..1.1f
            )
        }
        // Only emit to Compose when tags meaningfully changed to prevent 30fps recomposition lag!
        if (!tagsEquivalent(lastEmittedTags, tags)) {
            lastEmittedTags = tags
            onTagsProjected(tags)
        }
    }

    private fun tagsEquivalent(a: List<ProjectedTagAnchor>, b: List<ProjectedTagAnchor>): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) {
            val t1 = a[i]; val t2 = b[i]
            if (t1.uid != t2.uid ||
                t1.visible != t2.visible ||
                t1.displayName != t2.displayName ||
                t1.chatBubble != t2.chatBubble ||
                t1.emoteEmoji != t2.emoteEmoji ||
                t1.isSpeaking != t2.isSpeaking
            ) return false
            if (t1.visible && (abs(t1.xNorm - t2.xNorm) > 0.0025f || abs(t1.yNorm - t2.yNorm) > 0.0025f)) {
                return false
            }
        }
        return true
    }
}
