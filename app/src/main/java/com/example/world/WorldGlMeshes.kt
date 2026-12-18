package com.example.world

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object WorldMat {
    const val PLAIN = 0f
    const val GRASS = 1f
    const val STONE = 2f
    const val WOOD = 3f
    const val WATER = 4f
}

/**
 * Selects 4x MSAA RGBA8888 + 16-bit depth for crisp anti-aliased 3D edges,
 * with automatic fallback to 2x MSAA and standard RGBA8888 on software/legacy GPUs.
 */
class WorldEglConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val specs = listOf(
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_SAMPLE_BUFFERS, 1,
                EGL10.EGL_SAMPLES, 4,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_SAMPLE_BUFFERS, 1,
                EGL10.EGL_SAMPLES, 2,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_NONE
            )
        )
        val numConfig = IntArray(1)
        for (spec in specs) {
            if (egl.eglChooseConfig(display, spec, null, 0, numConfig) && numConfig[0] > 0) {
                val configs = arrayOfNulls<EGLConfig>(numConfig[0])
                if (egl.eglChooseConfig(display, spec, configs, configs.size, numConfig)) {
                    configs.firstOrNull()?.let { return it }
                }
            }
        }
        throw IllegalStateException("No compatible EGLConfig found")
    }
}

class GlMesh(
    private val vertexBuffer: FloatBuffer,
    val vertexCount: Int
) {
    var vboId: Int = 0
        private set

    fun uploadToGpu() {
        if (vboId != 0) return
        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        if (ids[0] != 0) {
            vboId = ids[0]
            vertexBuffer.position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
            GLES20.glBufferData(
                GLES20.GL_ARRAY_BUFFER,
                vertexCount * STRIDE_BYTES,
                vertexBuffer,
                GLES20.GL_STATIC_DRAW
            )
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }
    }

    fun bindAndDraw(aPositionLoc: Int, aNormalLoc: Int) {
        if (aPositionLoc < 0) return
        if (vboId != 0) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
            GLES20.glEnableVertexAttribArray(aPositionLoc)
            GLES20.glVertexAttribPointer(aPositionLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
            if (aNormalLoc >= 0) {
                GLES20.glEnableVertexAttribArray(aNormalLoc)
                GLES20.glVertexAttribPointer(aNormalLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 3 * 4)
            }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        } else {
            vertexBuffer.position(0)
            GLES20.glEnableVertexAttribArray(aPositionLoc)
            GLES20.glVertexAttribPointer(aPositionLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertexBuffer)
            if (aNormalLoc >= 0) {
                vertexBuffer.position(3)
                GLES20.glEnableVertexAttribArray(aNormalLoc)
                GLES20.glVertexAttribPointer(aNormalLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, vertexBuffer)
            }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        }
    }

    companion object {
        const val FLOATS_PER_VERTEX = 6 // x, y, z, nx, ny, nz
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
    }
}

object WorldGlShaders {
    // OpenGL ES 2.0 (GLSL ES 1.00) compliant vertex + fragment shaders.
    // Zero shared uniforms across stages and no GLSL 3.00 mat3(mat4) casts.
    const val VERTEX_SHADER = """
        precision highp float;
        uniform mat4 uMvpMatrix;
        uniform mat4 uModelMatrix;
        uniform vec3 uSunDir;
        uniform vec3 uAmbientColor;
        uniform vec3 uSunColor;
        uniform vec3 uSkyBounceColor;
        uniform float uNightMix;
        uniform vec2 uLampPos[8];
        attribute vec4 aPosition;
        attribute vec3 aNormal;
        varying mediump vec3 vLighting;
        varying mediump vec3 vNormal;
        varying mediump vec3 vWorldPos;
        varying mediump vec3 vSunDir;

        void main() {
            vec4 wp = uModelMatrix * aPosition;
            vWorldPos = wp.xyz;
            vec3 nRaw = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
            float nLen = length(nRaw);
            vec3 n = nLen > 0.0001 ? (nRaw / nLen) : vec3(0.0, 1.0, 0.0);
            vNormal = n;
            vSunDir = uSunDir;

            float sunDiff = max(dot(n, uSunDir), 0.0);
            float hemi = n.y * 0.5 + 0.5;
            vec3 lit = mix(uAmbientColor * 0.76, uAmbientColor + uSkyBounceColor * 0.30, hemi)
                     + uSunColor * sunDiff;

            if (uNightMix > 0.03) {
                vec3 warmLamp = vec3(1.0, 0.78, 0.44);
                float lampAccum = 0.0;
                for (int i = 0; i < 8; i++) {
                    vec2 d = wp.xz - uLampPos[i];
                    float distSq = dot(d, d) + (wp.y - 2.2) * (wp.y - 2.2) * 0.14;
                    lampAccum += 1.0 / (1.0 + 0.085 * distSq);
                }
                float fDistSq = dot(wp.xz, wp.xz) + wp.y * wp.y * 0.32;
                vec3 fountainGlow = vec3(0.28, 0.86, 1.0) * (0.62 / (1.0 + 0.12 * fDistSq));

                vec2 cd = wp.xz - vec2(0.0, -18.5);
                vec3 cafeGlow = vec3(1.0, 0.74, 0.38) * (0.70 / (1.0 + 0.08 * dot(cd, cd)));

                lit += (warmLamp * min(lampAccum * 0.82, 1.45) + fountainGlow + cafeGlow) * uNightMix;
            }

            vLighting = lit;
            gl_Position = uMvpMatrix * aPosition;
        }
    """

    const val FRAGMENT_SHADER = """
        precision mediump float;
        uniform vec4 uColor;
        uniform vec3 uCamPos;
        uniform vec3 uFogColor;
        uniform float uTimeSec;
        uniform float uEmissive;
        uniform float uSpecStrength;
        uniform float uMatType;
        uniform float uRimStrength;
        varying mediump vec3 vLighting;
        varying mediump vec3 vNormal;
        varying mediump vec3 vWorldPos;
        varying mediump vec3 vSunDir;

        void main() {
            vec3 n = normalize(vNormal);
            vec3 v = normalize(uCamPos - vWorldPos);
            vec3 surfColor = uColor.rgb;

            if (uMatType > 0.5 && uMatType < 1.5) {
                float stripe = sin(vWorldPos.x * 1.15) * 0.035;
                float tuft = sin(vWorldPos.x * 4.3 + sin(vWorldPos.z * 3.7)) * cos(vWorldPos.z * 4.1) * 0.045;
                surfColor *= (1.0 + stripe + tuft);
            } else if (uMatType > 1.5 && uMatType < 2.5) {
                vec2 tile = fract(vWorldPos.xz * 0.85);
                float edgeX = min(tile.x, 1.0 - tile.x);
                float edgeZ = min(tile.y, 1.0 - tile.y);
                float grout = smoothstep(0.0, 0.055, min(edgeX, edgeZ));
                float varTone = sin(floor(vWorldPos.x * 0.85) * 12.7 + floor(vWorldPos.z * 0.85) * 7.3) * 0.055;
                surfColor = surfColor * (0.84 + 0.16 * grout + varTone);
            } else if (uMatType > 2.5 && uMatType < 3.5) {
                float grain = sin((vWorldPos.x + vWorldPos.z) * 18.0 + sin(vWorldPos.y * 9.0) * 1.8) * 0.07;
                surfColor *= (1.0 + grain);
            } else if (uMatType > 3.5) {
                float wave1 = sin(vWorldPos.x * 6.0 + uTimeSec * 3.2) * cos(vWorldPos.z * 6.0 - uTimeSec * 2.6);
                float wave2 = sin((vWorldPos.x + vWorldPos.z) * 9.5 - uTimeSec * 4.0);
                float caustic = smoothstep(0.25, 0.95, (wave1 + wave2) * 0.5 + 0.5);
                surfColor = mix(surfColor, vec3(0.75, 0.96, 1.0), caustic * 0.36);
            }

            vec3 baseLit = surfColor * vLighting;

            if (uSpecStrength > 0.01) {
                vec3 h = normalize(vSunDir + v);
                float spec = pow(max(dot(n, h), 0.0), 28.0);
                baseLit += vec3(1.0, 0.97, 0.90) * (spec * uSpecStrength);
            }

            if (uRimStrength > 0.01) {
                float fresnel = pow(1.0 - max(dot(n, v), 0.0), 3.0);
                baseLit += mix(vec3(0.75, 0.88, 1.0), uFogColor, 0.45) * (fresnel * uRimStrength);
            }

            vec3 finalRgb = mix(baseLit, surfColor * 1.18, clamp(uEmissive, 0.0, 1.0));

            if (uEmissive < 0.72) {
                float dist = length(uCamPos - vWorldPos);
                float fogFactor = clamp((dist - 24.0) / 38.0, 0.0, 0.72);
                finalRgb = mix(finalRgb, uFogColor, fogFactor * fogFactor);
            }

            gl_FragColor = vec4(clamp(finalRgb, 0.0, 1.0), uColor.a);
        }
    """

    fun compileProgram(): Int {
        val vs = loadShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = loadShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linked, 0)
        if (linked[0] == 0) {
            Log.e("WorldGlShaders", "Program link failed: ${GLES20.glGetProgramInfoLog(prog)}")
        }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return prog
    }

    private fun loadShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e("WorldGlShaders", "Shader compile failed ($type): ${GLES20.glGetShaderInfoLog(shader)}")
        }
        return shader
    }
}

object WorldGlMeshes {

    private fun toMesh(floats: List<Float>): GlMesh {
        val arr = floats.toFloatArray()
        val buf = ByteBuffer.allocateDirect(arr.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(arr)
                position(0)
            }
        return GlMesh(buf, arr.size / GlMesh.FLOATS_PER_VERTEX).apply {
            uploadToGpu()
        }
    }

    private fun MutableList<Float>.addVert(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float
    ) {
        add(x); add(y); add(z)
        add(nx); add(ny); add(nz)
    }

    private fun MutableList<Float>.addQuad(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        dx: Float, dy: Float, dz: Float,
        nx: Float, ny: Float, nz: Float
    ) {
        addVert(ax, ay, az, nx, ny, nz)
        addVert(bx, by, bz, nx, ny, nz)
        addVert(cx, cy, cz, nx, ny, nz)
        addVert(ax, ay, az, nx, ny, nz)
        addVert(cx, cy, cz, nx, ny, nz)
        addVert(dx, dy, dz, nx, ny, nz)
    }

    fun buildUnitCube(): GlMesh {
        val v = ArrayList<Float>(36 * 6)
        val h = 0.5f
        // Front (+Z)
        v.addQuad(-h, -h, h, h, -h, h, h, h, h, -h, h, h, 0f, 0f, 1f)
        // Back (-Z)
        v.addQuad(h, -h, -h, -h, -h, -h, -h, h, -h, h, h, -h, 0f, 0f, -1f)
        // Left (-X)
        v.addQuad(-h, -h, -h, -h, -h, h, -h, h, h, -h, h, -h, -1f, 0f, 0f)
        // Right (+X)
        v.addQuad(h, -h, h, h, -h, -h, h, h, -h, h, h, h, 1f, 0f, 0f)
        // Top (+Y)
        v.addQuad(-h, h, h, h, h, h, h, h, -h, -h, h, -h, 0f, 1f, 0f)
        // Bottom (-Y)
        v.addQuad(-h, -h, -h, h, -h, -h, h, -h, h, -h, -h, h, 0f, -1f, 0f)
        return toMesh(v)
    }

    /**
     * Subdivided XZ plane (-0.5..0.5) so vertex-interpolated night lamp pools are silky smooth.
     */
    fun buildSubdividedPlane(divisions: Int = 24): GlMesh {
        val v = ArrayList<Float>(divisions * divisions * 6 * 6)
        val step = 1f / divisions
        for (rz in 0 until divisions) {
            val z0 = -0.5f + rz * step
            val z1 = z0 + step
            for (cx in 0 until divisions) {
                val x0 = -0.5f + cx * step
                val x1 = x0 + step
                v.addQuad(
                    x0, 0f, z1,
                    x1, 0f, z1,
                    x1, 0f, z0,
                    x0, 0f, z0,
                    0f, 1f, 0f
                )
            }
        }
        return toMesh(v)
    }

    fun buildDisc(segments: Int = 18): GlMesh {
        val v = ArrayList<Float>(segments * 3 * 6)
        val r = 0.5f
        for (i in 0 until segments) {
            val a0 = (2.0 * PI * i / segments).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segments).toFloat()
            v.addVert(0f, 0f, 0f, 0f, 1f, 0f)
            v.addVert(r * cos(a1), 0f, r * sin(a1), 0f, 1f, 0f)
            v.addVert(r * cos(a0), 0f, r * sin(a0), 0f, 1f, 0f)
        }
        return toMesh(v)
    }

    fun buildCylinder(segments: Int = 20): GlMesh {
        val v = ArrayList<Float>(segments * 12 * 6)
        val h = 0.5f
        val r = 0.5f
        for (i in 0 until segments) {
            val a0 = (2.0 * PI * i / segments).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segments).toFloat()
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val x0 = r * c0; val z0 = r * s0
            val x1 = r * c1; val z1 = r * s1
            // Side quad (CCW outward)
            v.addVert(x0, -h, z0, c0, 0f, s0)
            v.addVert(x0, h, z0, c0, 0f, s0)
            v.addVert(x1, h, z1, c1, 0f, s1)
            v.addVert(x0, -h, z0, c0, 0f, s0)
            v.addVert(x1, h, z1, c1, 0f, s1)
            v.addVert(x1, -h, z1, c1, 0f, s1)
            // Top cap (CCW looking from +Y)
            v.addVert(0f, h, 0f, 0f, 1f, 0f)
            v.addVert(x1, h, z1, 0f, 1f, 0f)
            v.addVert(x0, h, z0, 0f, 1f, 0f)
            // Bottom cap
            v.addVert(0f, -h, 0f, 0f, -1f, 0f)
            v.addVert(x0, -h, z0, 0f, -1f, 0f)
            v.addVert(x1, -h, z1, 0f, -1f, 0f)
        }
        return toMesh(v)
    }

    fun buildCone(segments: Int = 16): GlMesh {
        val v = ArrayList<Float>(segments * 6 * 6)
        val h = 0.5f
        val r = 0.5f
        for (i in 0 until segments) {
            val a0 = (2.0 * PI * i / segments).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segments).toFloat()
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val cm = cos((a0 + a1) * 0.5f); val sm = sin((a0 + a1) * 0.5f)
            v.addVert(r * c0, -h, r * s0, c0, 0.45f, s0)
            v.addVert(0f, h, 0f, cm, 0.45f, sm)
            v.addVert(r * c1, -h, r * s1, c1, 0.45f, s1)
            // Base
            v.addVert(0f, -h, 0f, 0f, -1f, 0f)
            v.addVert(r * c0, -h, r * s0, 0f, -1f, 0f)
            v.addVert(r * c1, -h, r * s1, 0f, -1f, 0f)
        }
        return toMesh(v)
    }

    fun buildSphere(stacks: Int = 12, slices: Int = 18): GlMesh {
        val v = ArrayList<Float>(stacks * slices * 6 * 6)
        val r = 0.5f
        for (st in 0 until stacks) {
            val p0 = (PI * st / stacks - PI / 2.0).toFloat()
            val p1 = (PI * (st + 1) / stacks - PI / 2.0).toFloat()
            val y0 = sin(p0); val r0 = cos(p0)
            val y1 = sin(p1); val r1 = cos(p1)
            for (sl in 0 until slices) {
                val t0 = (2.0 * PI * sl / slices).toFloat()
                val t1 = (2.0 * PI * (sl + 1) / slices).toFloat()
                val x00 = r0 * cos(t0); val z00 = r0 * sin(t0)
                val x01 = r0 * cos(t1); val z01 = r0 * sin(t1)
                val x10 = r1 * cos(t0); val z10 = r1 * sin(t0)
                val x11 = r1 * cos(t1); val z11 = r1 * sin(t1)

                v.addVert(r * x00, r * y0, r * z00, x00, y0, z00)
                v.addVert(r * x11, r * y1, r * z11, x11, y1, z11)
                v.addVert(r * x01, r * y0, r * z01, x01, y0, z01)

                v.addVert(r * x00, r * y0, r * z00, x00, y0, z00)
                v.addVert(r * x10, r * y1, r * z10, x10, y1, z10)
                v.addVert(r * x11, r * y1, r * z11, x11, y1, z11)
            }
        }
        return toMesh(v)
    }

    fun buildOctaStar(): GlMesh {
        val v = ArrayList<Float>(24 * 6)
        val r = 0.5f
        val h = 0.65f
        val dirs = listOf(
            floatArrayOf(r, 0f, 0f),
            floatArrayOf(0f, 0f, r),
            floatArrayOf(-r, 0f, 0f),
            floatArrayOf(0f, 0f, -r)
        )
        for (i in 0 until 4) {
            val a = dirs[i]
            val b = dirs[(i + 1) % 4]
            val nx = a[0] + b[0]; val nz = a[2] + b[2]
            v.addVert(0f, h, 0f, nx, 0.5f, nz)
            v.addVert(b[0], 0f, b[2], nx, 0.5f, nz)
            v.addVert(a[0], 0f, a[2], nx, 0.5f, nz)

            v.addVert(0f, -h, 0f, nx, -0.5f, nz)
            v.addVert(a[0], 0f, a[2], nx, -0.5f, nz)
            v.addVert(b[0], 0f, b[2], nx, -0.5f, nz)
        }
        return toMesh(v)
    }
}
