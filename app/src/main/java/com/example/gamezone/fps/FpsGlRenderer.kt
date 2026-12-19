package com.example.gamezone.fps

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class FpsTracer(
    val x1: Float, val y1: Float, val z1: Float,
    val x2: Float, val y2: Float, val z2: Float,
    val r: Float, val g: Float, val b: Float,
    var life: Float,
    val maxLife: Float
)

data class FpsSpark(
    var x: Float, var y: Float, var z: Float,
    var vx: Float, var vy: Float, var vz: Float,
    val r: Float, val g: Float, val b: Float,
    var life: Float
)

/**
 * Real OpenGL ES 2.0 3D First-Person Shooter renderer with:
 * - Sunlit golden-blue sky gradient + horizon atmospheric fog
 * - Procedural textured 96m x 96m tactical compound (bunkers, crates, containers, arches, ramps)
 * - Soft contact ground shadows under cover & players
 * - Articulated 3D soldier models (animated walking legs, armored vest, helmet visor, weapon)
 * - Depth-cleared 3D First-Person weapon viewmodels (AKR-12 Rifle, M870 Shotgun, AWM Sniper)
 * - Blazing 3D muzzle flash, bullet tracers, and impact sparks
 */
class FpsGlRenderer(
    private val onFrameUpdate: (dtSec: Float, viewW: Int, viewH: Int, viewProjMatrix: FloatArray) -> Unit,
    private val renderStateProvider: () -> FpsRenderSnapshot
) : GLSurfaceView.Renderer {

    private var texturedProgram = 0
    private var solidProgram = 0

    // Textured shader locations
    private var tPosLoc = 0
    private var tUvLoc = 0
    private var tNormLoc = 0
    private var tMvpLoc = 0
    private var tModelLoc = 0
    private var tTexLoc = 0
    private var tFogColorLoc = 0
    private var tFogNearLoc = 0
    private var tFogFarLoc = 0
    private var tSunDirLoc = 0

    // Solid shader locations
    private var sPosLoc = 0
    private var sNormLoc = 0
    private var sMvpLoc = 0
    private var sColorLoc = 0
    private var sSunDirLoc = 0
    private var sUseLightLoc = 0

    private var textures: Map<FpsMaterial, Int> = emptyMap()
    private val materialBuffers = mutableMapOf<FpsMaterial, Pair<FloatBuffer, Int>>()
    private var unitCubeBuffer: FloatBuffer? = null
    private var unitCubeVertCount = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val vmProjMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var width = 1280
    private var height = 720
    private var lastFrameNs = 0L

    // Reusable dynamic line buffer for tracers/sparks
    private val dynamicFloats = FloatArray(128 * 6)
    private val dynamicBuffer: FloatBuffer = ByteBuffer.allocateDirect(dynamicFloats.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Warm bright sunlit desert sky color (no dark/black background!)
        GLES20.glClearColor(0.55f, 0.74f, 0.92f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        texturedProgram = buildProgram(TEX_VERT_SHADER, TEX_FRAG_SHADER)
        solidProgram = buildProgram(SOLID_VERT_SHADER, SOLID_FRAG_SHADER)

        tPosLoc = GLES20.glGetAttribLocation(texturedProgram, "aPos")
        tUvLoc = GLES20.glGetAttribLocation(texturedProgram, "aUv")
        tNormLoc = GLES20.glGetAttribLocation(texturedProgram, "aNorm")
        tMvpLoc = GLES20.glGetUniformLocation(texturedProgram, "uMvp")
        tModelLoc = GLES20.glGetUniformLocation(texturedProgram, "uModel")
        tTexLoc = GLES20.glGetUniformLocation(texturedProgram, "uTex")
        tFogColorLoc = GLES20.glGetUniformLocation(texturedProgram, "uFogColor")
        tFogNearLoc = GLES20.glGetUniformLocation(texturedProgram, "uFogNear")
        tFogFarLoc = GLES20.glGetUniformLocation(texturedProgram, "uFogFar")
        tSunDirLoc = GLES20.glGetUniformLocation(texturedProgram, "uSunDir")

        sPosLoc = GLES20.glGetAttribLocation(solidProgram, "aPos")
        sNormLoc = GLES20.glGetAttribLocation(solidProgram, "aNorm")
        sMvpLoc = GLES20.glGetUniformLocation(solidProgram, "uMvp")
        sColorLoc = GLES20.glGetUniformLocation(solidProgram, "uColor")
        sSunDirLoc = GLES20.glGetUniformLocation(solidProgram, "uSunDir")
        sUseLightLoc = GLES20.glGetUniformLocation(solidProgram, "uUseLight")

        textures = FpsTextures.loadAll()
        buildWorldGeometry()
        buildUnitCube()
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now

        val snap = renderStateProvider()
        val aspect = width.toFloat() / height.toFloat()

        // Main FPS Perspective Camera
        Matrix.perspectiveM(projMatrix, 0, snap.fovDeg, aspect, 0.1f, 220f)
        val yawRad = Math.toRadians(snap.camYawDeg.toDouble())
        val pitchRad = Math.toRadians(snap.camPitchDeg.toDouble())
        val lookX = (sin(yawRad) * cos(pitchRad)).toFloat()
        val lookY = sin(pitchRad).toFloat()
        val lookZ = (-cos(yawRad) * cos(pitchRad)).toFloat()

        Matrix.setLookAtM(
            viewMatrix, 0,
            snap.camX, snap.camY, snap.camZ,
            snap.camX + lookX, snap.camY + lookY, snap.camZ + lookZ,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Advance simulation + project enemy HUD tags using exact live VP matrix
        onFrameUpdate(dt, width, height, vpMatrix)

        val updated = renderStateProvider()

        // Recompute look matrix after tick for ultra-responsive 0-lag camera feel
        Matrix.perspectiveM(projMatrix, 0, updated.fovDeg, aspect, 0.1f, 220f)
        val ry = Math.toRadians(updated.camYawDeg.toDouble())
        val rp = Math.toRadians(updated.camPitchDeg.toDouble())
        val lx = (sin(ry) * cos(rp)).toFloat()
        val ly = sin(rp).toFloat()
        val lz = (-cos(ry) * cos(rp)).toFloat()
        Matrix.setLookAtM(
            viewMatrix, 0,
            updated.camX, updated.camY, updated.camZ,
            updated.camX + lx, updated.camY + ly, updated.camZ + lz,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // 1. Bright sky gradient backdrop + golden sun disk
        drawSkyBackdrop(updated.camX, updated.camY, updated.camZ)

        // 2. Textured 96m x 96m compound world
        drawTexturedWorld()

        // 3. Soft contact ground shadows under cover & soldiers
        drawGroundShadows(updated)

        // 4. Articulated 3D players (enemies & teammates)
        drawPlayers(updated)

        // 5. 3D Bullet tracers & impact sparks
        drawTracersAndSparks(updated)

        // 6. Depth-cleared First-Person 3D Weapon Viewmodel (hidden during full sniper scope zoom!)
        if (updated.localAlive && !(updated.isScoped && updated.weapon.isFullScope)) {
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
            Matrix.perspectiveM(vmProjMatrix, 0, 58f, aspect, 0.05f, 12f)
            drawViewmodel(updated)
        }
    }

    private fun drawSkyBackdrop(camX: Float, camY: Float, camZ: Float) {
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(solidProgram)
        GLES20.glUniform1f(sUseLightLoc, 0f)
        GLES20.glUniform3f(sSunDirLoc, SUN_X, SUN_Y, SUN_Z)

        // Horizon warm golden-sand atmospheric band
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camX, camY + 4f, camZ)
        Matrix.scaleM(modelMatrix, 0, 175f, 18f, 175f)
        drawSolidCube(0.86f, 0.80f, 0.68f, 1f)

        // Upper cerulean blue daylight zenith cap
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camX, camY + 44f, camZ)
        Matrix.scaleM(modelMatrix, 0, 170f, 1.5f, 170f)
        drawSolidCube(0.24f, 0.56f, 0.88f, 1f)

        // Bright golden sun orb positioned in upper-right sky
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camX + 68f, camY + 56f, camZ - 95f)
        Matrix.scaleM(modelMatrix, 0, 12f, 12f, 4f)
        drawSolidCube(1.0f, 0.96f, 0.80f, 1f)

        GLES20.glDepthMask(true)
    }

    private fun drawTexturedWorld() {
        GLES20.glUseProgram(texturedProgram)
        GLES20.glUniform3f(tFogColorLoc, 0.82f, 0.78f, 0.70f) // warm sunlit desert haze
        GLES20.glUniform1f(tFogNearLoc, 28f)
        GLES20.glUniform1f(tFogFarLoc, 122f)
        GLES20.glUniform3f(tSunDirLoc, SUN_X, SUN_Y, SUN_Z)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(tMvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(tModelLoc, 1, false, modelMatrix, 0)

        GLES20.glEnableVertexAttribArray(tPosLoc)
        GLES20.glEnableVertexAttribArray(tUvLoc)
        GLES20.glEnableVertexAttribArray(tNormLoc)

        val stride = 8 * 4
        for ((mat, pair) in materialBuffers) {
            val texId = textures[mat] ?: continue
            val (buf, vertCount) = pair
            if (vertCount <= 0) continue

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glUniform1i(tTexLoc, 0)

            buf.position(0)
            GLES20.glVertexAttribPointer(tPosLoc, 3, GLES20.GL_FLOAT, false, stride, buf)
            buf.position(3)
            GLES20.glVertexAttribPointer(tUvLoc, 2, GLES20.GL_FLOAT, false, stride, buf)
            buf.position(5)
            GLES20.glVertexAttribPointer(tNormLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertCount)
        }

        GLES20.glDisableVertexAttribArray(tPosLoc)
        GLES20.glDisableVertexAttribArray(tUvLoc)
        GLES20.glDisableVertexAttribArray(tNormLoc)
    }

    private fun drawGroundShadows(snap: FpsRenderSnapshot) {
        GLES20.glUseProgram(solidProgram)
        GLES20.glUniform1f(sUseLightLoc, 0f)
        GLES20.glDepthMask(false)

        // Subtle directional ground shadow offsets for props/crates/containers
        for (b in FpsMap.boxes) {
            if (!b.castsShadow || b.minY > 0.2f) continue
            val shift = b.h * 0.22f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, b.cx + shift, 0.025f, b.cz + shift)
            Matrix.scaleM(modelMatrix, 0, b.w + 0.5f, 0.01f, b.d + 0.5f)
            drawSolidCube(0.14f, 0.12f, 0.10f, 0.24f)
        }

        // Player contact shadows
        for (p in snap.players) {
            if (!p.alive || p.uid == snap.localUid) continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, p.y + 0.03f, p.z)
            Matrix.scaleM(modelMatrix, 0, 1.05f, 0.01f, 1.05f)
            drawSolidCube(0.08f, 0.08f, 0.10f, 0.34f)
        }

        GLES20.glDepthMask(true)
    }

    private fun drawPlayers(snap: FpsRenderSnapshot) {
        GLES20.glUseProgram(solidProgram)
        GLES20.glUniform1f(sUseLightLoc, 1f)
        GLES20.glUniform3f(sSunDirLoc, SUN_X, SUN_Y, SUN_Z)

        for (p in snap.players) {
            if (!p.alive || p.uid == snap.localUid) continue
            val isAlpha = p.team == FpsTeam.ALPHA
            val uniformR = if (isAlpha) 0.16f else 0.78f
            val uniformG = if (isAlpha) 0.44f else 0.46f
            val uniformB = if (isAlpha) 0.72f else 0.18f

            val flash = p.hitFlash.coerceIn(0f, 1f)
            val bodyR = uniformR + (1f - uniformR) * flash * 0.8f
            val bodyG = uniformG + (0.2f - uniformG) * flash * 0.5f
            val bodyB = uniformB + (0.2f - uniformB) * flash * 0.5f

            val legSwing = sin(p.walkPhase * 9f) * 20f
            val yaw = -p.yawDeg

            // Helper lambda to draw soldier limb in soldier local space
            fun part(ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float, rotX: Float = 0f) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
                Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
                Matrix.translateM(modelMatrix, 0, ox, oy, oz)
                if (rotX != 0f) Matrix.rotateM(modelMatrix, 0, rotX, 1f, 0f, 0f)
                Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
                drawSolidCube(r, g, b, 1f)
            }

            // Left & right legs (dark tactical pants + boots)
            part(-0.17f, 0.38f, 0f, 0.24f, 0.74f, 0.26f, 0.18f, 0.20f, 0.24f, legSwing)
            part(0.17f, 0.38f, 0f, 0.24f, 0.74f, 0.26f, 0.18f, 0.20f, 0.24f, -legSwing)

            // Armored torso / tactical vest
            part(0f, 1.06f, 0f, 0.58f, 0.68f, 0.34f, bodyR, bodyG, bodyB)
            // Chest plate dark rig
            part(0f, 1.10f, -0.02f, 0.46f, 0.44f, 0.38f, 0.14f, 0.16f, 0.19f)

            // Arms holding weapon
            part(-0.37f, 1.10f, -0.10f, 0.18f, 0.22f, 0.48f, bodyR * 0.9f, bodyG * 0.9f, bodyB * 0.9f)
            part(0.35f, 1.08f, -0.20f, 0.18f, 0.22f, 0.56f, bodyR * 0.9f, bodyG * 0.9f, bodyB * 0.9f)

            // Head & helmet
            part(0f, 1.56f, 0f, 0.34f, 0.32f, 0.34f, 0.86f, 0.70f, 0.56f) // skin
            part(0f, 1.66f, 0.02f, 0.40f, 0.22f, 0.40f, 0.16f, 0.19f, 0.22f) // helmet
            // Glowing team visor stripe for crisp long-range enemy vs ally readability
            val vr = if (isAlpha) 0.22f else 1.0f
            val vg = if (isAlpha) 0.78f else 0.56f
            val vb = if (isAlpha) 1.0f else 0.10f
            part(0f, 1.58f, -0.18f, 0.32f, 0.08f, 0.05f, vr, vg, vb)

            // Enemy's 3D rifle
            part(0.24f, 1.08f, -0.56f, 0.08f, 0.10f, 0.88f, 0.11f, 0.12f, 0.14f)
            // Muzzle flash burst when enemy recently shot
            val shotAge = System.currentTimeMillis() - p.lastShotMs
            if (shotAge in 0..70) {
                GLES20.glUniform1f(sUseLightLoc, 0f)
                part(0.24f, 1.09f, -1.06f, 0.28f, 0.28f, 0.28f, 1.0f, 0.88f, 0.32f)
                GLES20.glUniform1f(sUseLightLoc, 1f)
            }
        }
    }

    private fun drawTracersAndSparks(snap: FpsRenderSnapshot) {
        if (snap.tracers.isEmpty() && snap.sparks.isEmpty()) return
        GLES20.glUseProgram(solidProgram)
        GLES20.glUniform1f(sUseLightLoc, 0f)
        GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, vpMatrix, 0)
        GLES20.glEnableVertexAttribArray(sPosLoc)

        // Bullet tracers (bright golden streaks)
        var idx = 0
        for (tr in snap.tracers) {
            if (idx + 6 > dynamicFloats.size) break
            dynamicFloats[idx++] = tr.x1; dynamicFloats[idx++] = tr.y1; dynamicFloats[idx++] = tr.z1
            dynamicFloats[idx++] = tr.x2; dynamicFloats[idx++] = tr.y2; dynamicFloats[idx++] = tr.z2
        }
        if (idx > 0) {
            dynamicBuffer.position(0)
            dynamicBuffer.put(dynamicFloats, 0, idx)
            dynamicBuffer.position(0)
            GLES20.glLineWidth(3.5f)
            GLES20.glUniform4f(sColorLoc, 1.0f, 0.90f, 0.42f, 0.90f)
            GLES20.glVertexAttribPointer(sPosLoc, 3, GLES20.GL_FLOAT, false, 0, dynamicBuffer)
            GLES20.glDrawArrays(GLES20.GL_LINES, 0, idx / 3)
        }

        // Impact sparks
        for (sp in snap.sparks) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, sp.x, sp.y, sp.z)
            Matrix.scaleM(modelMatrix, 0, 0.11f, 0.11f, 0.11f)
            drawSolidCube(sp.r, sp.g, sp.b, (sp.life * 3f).coerceIn(0f, 1f))
        }

        GLES20.glDisableVertexAttribArray(sPosLoc)
    }

    /**
     * Renders the sleek 3D first-person weapon viewmodel right in front of the player's eyes
     * with walk bob, ADS centering, recoil kickback, reload tilt, and 3D muzzle flash!
     */
    private fun drawViewmodel(snap: FpsRenderSnapshot) {
        GLES20.glUseProgram(solidProgram)
        GLES20.glUniform1f(sUseLightLoc, 1f)
        GLES20.glUniform3f(sSunDirLoc, 0.35f, 0.85f, 0.45f)

        val ads = snap.adsBlend.coerceIn(0f, 1f)
        val bobX = sin(snap.walkPhase * 8f) * 0.018f * (1f - ads * 0.7f)
        val bobY = kotlin.math.abs(cos(snap.walkPhase * 8f)) * 0.016f * (1f - ads * 0.7f)
        val reloadTilt = if (snap.isReloading) sin(snap.reloadProgress * Math.PI).toFloat() * 48f else 0f
        val recoilZ = snap.recoilKick * 0.14f
        val recoilRot = snap.recoilKick * 9.5f

        val baseX = (0.31f * (1f - ads)) + (0.0f * ads) + bobX
        val baseY = (-0.27f * (1f - ads)) + (-0.205f * ads) - bobY - (reloadTilt * 0.0022f)
        val baseZ = -0.60f + recoilZ

        fun gunPart(ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, baseX, baseY, baseZ)
            Matrix.rotateM(modelMatrix, 0, recoilRot, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, -reloadTilt * 0.7f, 1f, 0f, 0.4f)
            Matrix.translateM(modelMatrix, 0, ox, oy, oz)
            Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
            Matrix.multiplyMM(mvpMatrix, 0, vmProjMatrix, 0, modelMatrix, 0)
            drawSolidCubeWithMvp(mvpMatrix, r, g, b, 1f)
        }

        // Gloved tactical right hand & wrist grip
        gunPart(0.06f, -0.14f, 0.18f, 0.11f, 0.12f, 0.22f, 0.22f, 0.25f, 0.29f)
        gunPart(-0.08f, -0.10f, -0.18f, 0.10f, 0.09f, 0.18f, 0.20f, 0.23f, 0.27f)

        when (snap.weapon) {
            FpsWeapon.RIFLE -> {
                // AKR-12 Tactical Assault Rifle (matte gunmetal + polymer sand accent + holographic optic)
                gunPart(0f, 0f, 0f, 0.085f, 0.105f, 0.56f, 0.18f, 0.20f, 0.23f) // upper receiver
                gunPart(0f, -0.02f, -0.34f, 0.065f, 0.075f, 0.36f, 0.26f, 0.28f, 0.30f) // handguard
                gunPart(0f, 0.015f, -0.62f, 0.028f, 0.028f, 0.34f, 0.12f, 0.13f, 0.15f) // barrel
                gunPart(0f, -0.14f, -0.10f, 0.052f, 0.22f, 0.095f, 0.13f, 0.14f, 0.16f) // curved mag
                gunPart(0f, -0.05f, 0.28f, 0.075f, 0.11f, 0.26f, 0.36f, 0.31f, 0.24f) // desert-tan stock
                // Holographic Red-Dot Sight
                gunPart(0f, 0.078f, -0.04f, 0.065f, 0.045f, 0.12f, 0.10f, 0.11f, 0.13f)
                // Glowing red dot inside optic frame
                GLES20.glUniform1f(sUseLightLoc, 0f)
                gunPart(0f, 0.095f, -0.04f, 0.012f, 0.012f, 0.01f, 1.0f, 0.18f, 0.18f)
                // Side amber tactical stripe
                gunPart(-0.046f, 0.01f, -0.12f, 0.008f, 0.026f, 0.26f, 0.96f, 0.62f, 0.08f)
                GLES20.glUniform1f(sUseLightLoc, 1f)
                if (snap.muzzleFlashActive) {
                    drawMuzzleFlash(0f, 0.015f, -0.84f, 0.24f)
                }
            }
            FpsWeapon.SHOTGUN -> {
                // M870 Tactical Pump Shotgun (steel receiver + warm wood pump forend)
                gunPart(0f, 0f, -0.04f, 0.095f, 0.105f, 0.50f, 0.22f, 0.24f, 0.27f) // receiver
                gunPart(0f, 0.03f, -0.44f, 0.042f, 0.042f, 0.58f, 0.14f, 0.15f, 0.17f) // heavy barrel
                gunPart(0f, -0.03f, -0.40f, 0.036f, 0.036f, 0.46f, 0.18f, 0.19f, 0.22f) // mag tube
                gunPart(0f, -0.04f, -0.28f - (snap.recoilKick * 0.08f), 0.088f, 0.072f, 0.24f, 0.62f, 0.36f, 0.16f) // wood pump
                gunPart(0f, -0.06f, 0.28f, 0.078f, 0.115f, 0.28f, 0.54f, 0.30f, 0.14f) // wood stock
                if (snap.muzzleFlashActive) {
                    drawMuzzleFlash(0f, 0.025f, -0.78f, 0.34f)
                }
            }
            FpsWeapon.SNIPER -> {
                // AWM Tactical Sniper Rifle (olive-steel chassis + long fluted barrel + elevated scope)
                gunPart(0f, -0.01f, -0.02f, 0.085f, 0.105f, 0.62f, 0.28f, 0.34f, 0.24f) // olive chassis
                gunPart(0f, 0.02f, -0.58f, 0.030f, 0.030f, 0.66f, 0.11f, 0.12f, 0.14f) // long sniper barrel
                gunPart(0f, 0.02f, -0.92f, 0.048f, 0.048f, 0.09f, 0.15f, 0.16f, 0.18f) // muzzle brake
                // Elevated 8x tactical scope
                gunPart(0f, 0.105f, -0.06f, 0.070f, 0.070f, 0.34f, 0.10f, 0.11f, 0.12f)
                gunPart(0f, 0.105f, -0.24f, 0.092f, 0.092f, 0.08f, 0.12f, 0.13f, 0.15f)
                gunPart(0f, -0.10f, -0.06f, 0.050f, 0.12f, 0.09f, 0.14f, 0.15f, 0.17f) // mag
                if (snap.muzzleFlashActive) {
                    drawMuzzleFlash(0f, 0.02f, -1.00f, 0.30f)
                }
            }
        }
    }

    private fun drawMuzzleFlash(ox: Float, oy: Float, oz: Float, size: Float) {
        GLES20.glUniform1f(sUseLightLoc, 0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0.31f, -0.27f, -0.60f)
        Matrix.translateM(modelMatrix, 0, ox, oy, oz)
        Matrix.rotateM(modelMatrix, 0, (System.currentTimeMillis() % 360).toFloat(), 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, size, size * 0.45f, size * 0.45f)
        Matrix.multiplyMM(mvpMatrix, 0, vmProjMatrix, 0, modelMatrix, 0)
        drawSolidCubeWithMvp(mvpMatrix, 1.0f, 0.90f, 0.36f, 0.95f)
        GLES20.glUniform1f(sUseLightLoc, 1f)
    }

    private fun drawSolidCube(r: Float, g: Float, b: Float, a: Float) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        drawSolidCubeWithMvp(mvpMatrix, r, g, b, a)
    }

    private fun drawSolidCubeWithMvp(mvp: FloatArray, r: Float, g: Float, b: Float, a: Float) {
        val buf = unitCubeBuffer ?: return
        GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, mvp, 0)
        GLES20.glUniform4f(sColorLoc, r, g, b, a)
        GLES20.glEnableVertexAttribArray(sPosLoc)
        GLES20.glEnableVertexAttribArray(sNormLoc)
        buf.position(0)
        GLES20.glVertexAttribPointer(sPosLoc, 3, GLES20.GL_FLOAT, false, 6 * 4, buf)
        buf.position(3)
        GLES20.glVertexAttribPointer(sNormLoc, 3, GLES20.GL_FLOAT, false, 6 * 4, buf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, unitCubeVertCount)
        GLES20.glDisableVertexAttribArray(sPosLoc)
        GLES20.glDisableVertexAttribArray(sNormLoc)
    }

    /** Pre-builds merged static VBOs per material for zero-lag 60fps rendering of the entire 96m x 96m map. */
    private fun buildWorldGeometry() {
        val lists = FpsMaterial.entries.associateWith { ArrayList<Float>() }

        // Ground floor (96m x 96m sunlit sandstone compound courtyard)
        val g = FpsMap.HALF_SIZE + 2f
        val gUv = g * 0.25f
        pushQuad(
            lists[FpsMaterial.GROUND]!!,
            -g, 0f, g, 0f, 0f,
            g, 0f, g, gUv, 0f,
            g, 0f, -g, gUv, gUv,
            -g, 0f, -g, 0f, gUv,
            0f, 1f, 0f
        )

        // All solid tactical boxes
        for (b in FpsMap.boxes) {
            val out = lists[b.material] ?: continue
            val s = b.uvScale
            val x0 = b.minX; val y0 = b.minY; val z0 = b.minZ
            val x1 = b.maxX; val y1 = b.maxY; val z1 = b.maxZ
            val w = b.w; val h = b.h; val d = b.d
            // Front (+Z)
            pushQuad(out, x0, y0, z1, 0f, h * s, x1, y0, z1, w * s, h * s, x1, y1, z1, w * s, 0f, x0, y1, z1, 0f, 0f, 0f, 0f, 1f)
            // Back (-Z)
            pushQuad(out, x1, y0, z0, 0f, h * s, x0, y0, z0, w * s, h * s, x0, y1, z0, w * s, 0f, x1, y1, z0, 0f, 0f, 0f, 0f, -1f)
            // Right (+X)
            pushQuad(out, x1, y0, z1, 0f, h * s, x1, y0, z0, d * s, h * s, x1, y1, z0, d * s, 0f, x1, y1, z1, 0f, 0f, 1f, 0f, 0f)
            // Left (-X)
            pushQuad(out, x0, y0, z0, 0f, h * s, x0, y0, z1, d * s, h * s, x0, y1, z1, d * s, 0f, x0, y1, z0, 0f, 0f, -1f, 0f, 0f)
            // Top (+Y)
            pushQuad(out, x0, y1, z1, 0f, 0f, x1, y1, z1, w * s, 0f, x1, y1, z0, w * s, d * s, x0, y1, z0, 0f, d * s, 0f, 1f, 0f)
        }

        // Sloped metal ramps up to mid platform & sniper nests
        for (ramp in FpsMap.ramps) {
            val out = lists[ramp.material] ?: continue
            val (x0, x1, z0, z1) = listOf(ramp.minX, ramp.maxX, ramp.minZ, ramp.maxZ)
            val yA: Float; val yB: Float; val yC: Float; val yD: Float
            when (ramp.slopeDir) {
                "+Z" -> { yA = ramp.yHigh; yB = ramp.yHigh; yC = ramp.yLow; yD = ramp.yLow }
                "-Z" -> { yA = ramp.yLow; yB = ramp.yLow; yC = ramp.yHigh; yD = ramp.yHigh }
                "+X" -> { yA = ramp.yLow; yB = ramp.yHigh; yC = ramp.yHigh; yD = ramp.yLow }
                else -> { yA = ramp.yHigh; yB = ramp.yLow; yC = ramp.yLow; yD = ramp.yHigh }
            }
            pushQuad(
                out,
                x0, yA, z1, 0f, 0f,
                x1, yB, z1, 2f, 0f,
                x1, yC, z0, 2f, 2f,
                x0, yD, z0, 0f, 2f,
                0f, 0.92f, 0.2f
            )
            // Solid side skirts under ramp
            pushQuad(out, x0, 0f, z1, 0f, 1f, x0, 0f, z0, 2f, 1f, x0, yD, z0, 2f, 0f, x0, yA, z1, 0f, 0f, -1f, 0f, 0f)
            pushQuad(out, x1, 0f, z0, 0f, 1f, x1, 0f, z1, 2f, 1f, x1, yB, z1, 2f, 0f, x1, yC, z0, 0f, 0f, 1f, 0f, 0f)
        }

        val map = mutableMapOf<FpsMaterial, Pair<FloatBuffer, Int>>()
        for ((mat, arr) in lists) {
            if (arr.isEmpty()) continue
            val floatArr = arr.toFloatArray()
            val buf = ByteBuffer.allocateDirect(floatArr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            buf.put(floatArr).position(0)
            map[mat] = buf to (floatArr.size / 8)
        }
        materialBuffers.clear()
        materialBuffers.putAll(map)
    }

    private fun pushQuad(
        out: MutableList<Float>,
        x0: Float, y0: Float, z0: Float, u0: Float, v0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, v3: Float,
        nx: Float, ny: Float, nz: Float
    ) {
        val verts = floatArrayOf(
            x0, y0, z0, u0, v0, nx, ny, nz,
            x1, y1, z1, u1, v1, nx, ny, nz,
            x2, y2, z2, u2, v2, nx, ny, nz,
            x0, y0, z0, u0, v0, nx, ny, nz,
            x2, y2, z2, u2, v2, nx, ny, nz,
            x3, y3, z3, u3, v3, nx, ny, nz
        )
        for (f in verts) out.add(f)
    }

    private fun buildUnitCube() {
        val out = ArrayList<Float>(36 * 6)
        fun face(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            nx: Float, ny: Float, nz: Float
        ) {
            val arr = floatArrayOf(
                x0, y0, z0, nx, ny, nz,
                x1, y1, z1, nx, ny, nz,
                x2, y2, z2, nx, ny, nz,
                x0, y0, z0, nx, ny, nz,
                x2, y2, z2, nx, ny, nz,
                x3, y3, z3, nx, ny, nz
            )
            for (v in arr) out.add(v)
        }
        val h = 0.5f
        face(-h, -h, h, h, -h, h, h, h, h, -h, h, h, 0f, 0f, 1f)
        face(h, -h, -h, -h, -h, -h, -h, h, -h, h, h, -h, 0f, 0f, -1f)
        face(h, -h, h, h, -h, -h, h, h, -h, h, h, h, 1f, 0f, 0f)
        face(-h, -h, -h, -h, -h, h, -h, h, h, -h, h, -h, -1f, 0f, 0f)
        face(-h, h, h, h, h, h, h, h, -h, -h, h, -h, 0f, 1f, 0f)
        face(-h, -h, -h, h, -h, -h, h, -h, h, -h, -h, h, 0f, -1f, 0f)

        val arr = out.toFloatArray()
        unitCubeBuffer = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(arr).position(0)
        }
        unitCubeVertCount = arr.size / 6
    }

    private fun buildProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        // Warm golden afternoon sun vector
        private const val SUN_X = 0.52f
        private const val SUN_Y = 0.78f
        private const val SUN_Z = -0.35f

        private const val TEX_VERT_SHADER = """
            uniform mat4 uMvp;
            uniform mat4 uModel;
            attribute vec3 aPos;
            attribute vec2 aUv;
            attribute vec3 aNorm;
            varying vec2 vUv;
            varying vec3 vNorm;
            varying float vDist;
            void main() {
                vec4 worldPos = uModel * vec4(aPos, 1.0);
                gl_Position = uMvp * vec4(aPos, 1.0);
                vUv = aUv;
                vNorm = aNorm;
                vDist = length(gl_Position.xyz);
            }
        """

        private const val TEX_FRAG_SHADER = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec3 uFogColor;
            uniform float uFogNear;
            uniform float uFogFar;
            uniform vec3 uSunDir;
            varying vec2 vUv;
            varying vec3 vNorm;
            varying float vDist;
            void main() {
                vec4 tex = texture2D(uTex, vUv);
                vec3 n = normalize(vNorm);
                float ndl = max(dot(n, normalize(uSunDir)), 0.0);
                // Hemisphere sky/ground ambient bounce for crisp daylight realism
                float hemi = (n.y * 0.5 + 0.5) * 0.34 + 0.42;
                vec3 light = vec3(1.0, 0.96, 0.88) * (ndl * 0.48) + vec3(0.86, 0.90, 0.98) * hemi;
                vec3 litColor = tex.rgb * clamp(light, 0.35, 1.25);
                float fogF = clamp((vDist - uFogNear) / (uFogFar - uFogNear), 0.0, 0.88);
                gl_FragColor = vec4(mix(litColor, uFogColor, fogF), 1.0);
            }
        """

        private const val SOLID_VERT_SHADER = """
            uniform mat4 uMvp;
            attribute vec3 aPos;
            attribute vec3 aNorm;
            varying vec3 vNorm;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                vNorm = aNorm;
            }
        """

        private const val SOLID_FRAG_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            uniform vec3 uSunDir;
            uniform float uUseLight;
            varying vec3 vNorm;
            void main() {
                if (uUseLight < 0.5) {
                    gl_FragColor = uColor;
                } else {
                    vec3 n = normalize(vNorm);
                    float ndl = max(dot(n, normalize(uSunDir)), 0.0);
                    float shade = 0.58 + ndl * 0.46;
                    gl_FragColor = vec4(uColor.rgb * shade, uColor.a);
                }
            }
        """

        fun projectPointToScreen(
            vp: FloatArray,
            x: Float, y: Float, z: Float
        ): Pair<Float, Float>? {
            val out = FloatArray(4)
            Matrix.multiplyMV(out, 0, vp, 0, floatArrayOf(x, y, z, 1f), 0)
            if (out[3] <= 0.1f) return null
            val nx = out[0] / out[3]
            val ny = out[1] / out[3]
            if (nx < -1.1f || nx > 1.1f || ny < -1.1f || ny > 1.1f) return null
            return ((nx + 1f) * 0.5f) to ((1f - ny) * 0.5f)
        }
    }
}

data class FpsRenderSnapshot(
    val localUid: String,
    val localAlive: Boolean,
    val camX: Float,
    val camY: Float,
    val camZ: Float,
    val camYawDeg: Float,
    val camPitchDeg: Float,
    val fovDeg: Float,
    val weapon: FpsWeapon,
    val isScoped: Boolean,
    val adsBlend: Float,
    val isReloading: Boolean,
    val reloadProgress: Float,
    val walkPhase: Float,
    val recoilKick: Float,
    val muzzleFlashActive: Boolean,
    val players: List<FpsPlayerState>,
    val tracers: List<FpsTracer>,
    val sparks: List<FpsSpark>
)
