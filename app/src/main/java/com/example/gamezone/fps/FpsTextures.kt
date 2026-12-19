package com.example.gamezone.fps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLUtils
import kotlin.random.Random

/**
 * Generates crisp, high-detail procedural PBR-style diffuse textures on CPU once at GL startup
 * so our 96m x 96m sandstone compound looks rich, realistic, and never depends on external files.
 */
object FpsTextures {

    fun loadAll(): Map<FpsMaterial, Int> {
        val map = mutableMapOf<FpsMaterial, Int>()
        map[FpsMaterial.GROUND] = uploadBitmap(createGroundTexture())
        map[FpsMaterial.CONCRETE] = uploadBitmap(createConcreteTexture())
        map[FpsMaterial.SANDSTONE] = uploadBitmap(createSandstoneTexture())
        map[FpsMaterial.WOOD_CRATE] = uploadBitmap(createWoodCrateTexture())
        map[FpsMaterial.CONTAINER_BLUE] = uploadBitmap(createContainerTexture(Color.rgb(38, 95, 148), Color.rgb(22, 62, 102)))
        map[FpsMaterial.CONTAINER_RED] = uploadBitmap(createContainerTexture(Color.rgb(168, 56, 48), Color.rgb(112, 32, 28)))
        map[FpsMaterial.METAL_DECK] = uploadBitmap(createMetalDeckTexture())
        map[FpsMaterial.BRICK_WALL] = uploadBitmap(createBrickWallTexture())
        map[FpsMaterial.BARREL] = uploadBitmap(createHazardBarrelTexture())
        return map
    }

    private fun uploadBitmap(bitmap: Bitmap): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bitmap.recycle()
        return texId
    }

    private fun createGroundTexture(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(206, 183, 146))
        val p = Paint()
        val rng = Random(101)
        // Large sandstone tile slabs with warm variation
        val tiles = 4
        val step = size / tiles
        for (ty in 0 until tiles) {
            for (tx in 0 until tiles) {
                val shade = rng.nextInt(-14, 15)
                p.color = Color.rgb(
                    (204 + shade).coerceIn(160, 235),
                    (181 + shade).coerceIn(140, 215),
                    (144 + shade).coerceIn(110, 180)
                )
                c.drawRect(
                    (tx * step + 2).toFloat(),
                    (ty * step + 2).toFloat(),
                    ((tx + 1) * step - 2).toFloat(),
                    ((ty + 1) * step - 2).toFloat(),
                    p
                )
            }
        }
        // Subtle sand grit & wear speckles
        for (i in 0 until 2600) {
            val x = rng.nextInt(size).toFloat()
            val y = rng.nextInt(size).toFloat()
            val d = rng.nextInt(-22, 18)
            p.color = Color.argb(
                90,
                (190 + d).coerceIn(100, 240),
                (165 + d).coerceIn(90, 220),
                (130 + d).coerceIn(70, 190)
            )
            c.drawRect(x, y, x + 2f, y + 2f, p)
        }
        // Crisp grout seams
        p.color = Color.argb(120, 128, 108, 82)
        p.strokeWidth = 3f
        for (i in 0..tiles) {
            val pos = (i * step).toFloat()
            c.drawLine(pos, 0f, pos, size.toFloat(), p)
            c.drawLine(0f, pos, size.toFloat(), pos, p)
        }
        return bmp
    }

    private fun createConcreteTexture(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(166, 170, 172))
        val p = Paint()
        val rng = Random(202)
        // Architectural cast panels
        p.color = Color.rgb(142, 146, 149)
        p.strokeWidth = 3f
        c.drawLine(0f, 128f, size.toFloat(), 128f, p)
        c.drawLine(128f, 0f, 128f, size.toFloat(), p)
        // Subtle grime & aggregate noise
        for (i in 0 until 2200) {
            val x = rng.nextInt(size).toFloat()
            val y = rng.nextInt(size).toFloat()
            val v = rng.nextInt(135, 198)
            p.color = Color.argb(72, v, v, (v + 2).coerceAtMost(255))
            c.drawRect(x, y, x + 3f, y + 2f, p)
        }
        // Formwork tie holes
        p.color = Color.rgb(90, 94, 98)
        listOf(32f, 96f, 160f, 224f).forEach { x ->
            listOf(32f, 96f, 160f, 224f).forEach { y ->
                c.drawCircle(x, y, 4f, p)
            }
        }
        // Bottom weathering band
        p.color = Color.argb(65, 108, 96, 78)
        c.drawRect(0f, size * 0.80f, size.toFloat(), size.toFloat(), p)
        return bmp
    }

    private fun createSandstoneTexture(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(218, 196, 158))
        val p = Paint()
        val rng = Random(303)
        // Ashlar stone courses
        val rows = 6
        val rh = size.toFloat() / rows
        for (r in 0 until rows) {
            val cols = 3
            val cw = size.toFloat() / cols
            val offset = if (r % 2 == 0) 0f else cw * 0.5f
            for (col in -1..cols) {
                val shade = rng.nextInt(-16, 16)
                p.color = Color.rgb(
                    (216 + shade).coerceIn(170, 240),
                    (190 + shade).coerceIn(145, 220),
                    (148 + shade).coerceIn(110, 185)
                )
                val lx = col * cw + offset
                val ty = r * rh
                c.drawRect(lx + 2f, ty + 2f, lx + cw - 2f, ty + rh - 2f, p)
            }
        }
        // Surface speckles
        for (i in 0 until 1600) {
            val x = rng.nextInt(size).toFloat()
            val y = rng.nextInt(size).toFloat()
            p.color = Color.argb(55, 145, 118, 80)
            c.drawRect(x, y, x + 2f, y + 2f, p)
        }
        // Subtle cornice top highlight & dark base trim
        p.color = Color.argb(85, 248, 236, 212)
        c.drawRect(0f, 0f, size.toFloat(), 14f, p)
        p.color = Color.argb(90, 128, 102, 70)
        c.drawRect(0f, size - 20f, size.toFloat(), size.toFloat(), p)
        return bmp
    }

    private fun createWoodCrateTexture(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(174, 126, 74))
        val p = Paint()
        val rng = Random(404)
        // Horizontal wooden planks
        val planks = 6
        val ph = size.toFloat() / planks
        for (i in 0 until planks) {
            val s = rng.nextInt(-14, 14)
            p.color = Color.rgb((176 + s).coerceIn(130, 210), (128 + s).coerceIn(90, 165), (76 + s).coerceIn(48, 110))
            c.drawRect(0f, i * ph + 2f, size.toFloat(), (i + 1) * ph - 2f, p)
            p.color = Color.rgb(102, 68, 36)
            c.drawRect(0f, (i + 1) * ph - 2f, size.toFloat(), (i + 1) * ph + 1f, p)
        }
        // Outer sturdy frame
        p.style = Paint.Style.STROKE
        p.strokeWidth = 28f
        p.color = Color.rgb(142, 98, 52)
        c.drawRect(14f, 14f, size - 14f, size - 14f, p)
        // Diagonal cross-brace
        p.strokeWidth = 20f
        p.color = Color.rgb(134, 92, 48)
        c.drawLine(24f, 24f, size - 24f, size - 24f, p)
        // Inner dark border line
        p.strokeWidth = 3f
        p.color = Color.rgb(88, 58, 28)
        c.drawRect(28f, 28f, size - 28f, size - 28f, p)
        // Corner metal rivets
        p.style = Paint.Style.FILL
        p.color = Color.rgb(70, 74, 80)
        listOf(18f, size - 18f).forEach { x ->
            listOf(18f, size - 18f).forEach { y ->
                c.drawCircle(x, y, 5.5f, p)
            }
        }
        return bmp
    }

    private fun createContainerTexture(baseColor: Int, darkColor: Int): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(baseColor)
        val p = Paint()
        // Vertical corrugated steel ribs
        val ribCount = 12
        val rw = size.toFloat() / ribCount
        for (i in 0 until ribCount) {
            val x = i * rw
            p.color = darkColor
            c.drawRect(x, 0f, x + rw * 0.42f, size.toFloat(), p)
            p.color = Color.argb(46, 255, 255, 255)
            c.drawRect(x + rw * 0.42f, 0f, x + rw * 0.62f, size.toFloat(), p)
        }
        // Top & bottom steel rails
        p.color = darkColor
        c.drawRect(0f, 0f, size.toFloat(), 18f, p)
        c.drawRect(0f, size - 18f, size.toFloat(), size.toFloat(), p)
        // Subtle wear stripe
        p.color = Color.argb(60, 240, 240, 240)
        c.drawRect(24f, 44f, 118f, 54f, p)
        c.drawRect(24f, 62f, 82f, 68f, p)
        return bmp
    }

    private fun createMetalDeckTexture(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(112, 120, 128))
        val p = Paint()
        // Steel diamond-plate panels
        p.color = Color.rgb(88, 96, 104)
        p.strokeWidth = 4f
        for (i in 0..4) {
            val pos = i * 64f
            c.drawLine(pos, 0f, pos, size.toFloat(), p)
            c.drawLine(0f, pos, size.toFloat(), pos, p)
        }
        // Subtle hazard yellow edge stripe
        p.color = Color.rgb(218, 174, 48)
        c.drawRect(0f, 0f, size.toFloat(), 10f, p)
        // Diamond tread ticks
        p.color = Color.argb(85, 165, 174, 182)
        for (y in 20 until size step 32) {
            for (x in 20 until size step 32) {
                c.drawLine(x - 6f, y - 4f, x + 6f, y + 4f, p)
            }
        }
        return bmp
    }

    private fun createBrickWallTexture(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(186, 176, 160)) // mortar
        val p = Paint()
        val rng = Random(707)
        val rows = 8
        val cols = 4
        val rh = size.toFloat() / rows
        val cw = size.toFloat() / cols
        for (r in 0 until rows) {
            val off = if (r % 2 == 0) 0f else cw * 0.5f
            for (col in -1..cols) {
                val s = rng.nextInt(-18, 18)
                p.color = Color.rgb(
                    (178 + s).coerceIn(130, 212),
                    (104 + s).coerceIn(72, 138),
                    (78 + s).coerceIn(50, 110)
                )
                val lx = col * cw + off
                val ty = r * rh
                c.drawRect(lx + 3f, ty + 3f, lx + cw - 3f, ty + rh - 3f, p)
            }
        }
        return bmp
    }

    private fun createHazardBarrelTexture(): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(208, 128, 36))
        val p = Paint()
        p.color = Color.rgb(34, 38, 44)
        c.drawRect(0f, 0f, size.toFloat(), 18f, p)
        c.drawRect(0f, size - 18f, size.toFloat(), size.toFloat(), p)
        p.color = Color.rgb(248, 224, 92)
        c.drawRect(0f, 44f, size.toFloat(), 84f, p)
        p.color = Color.rgb(32, 34, 38)
        var x = -40f
        while (x < size + 40f) {
            c.drawLine(x, 44f, x + 28f, 84f, p.apply { strokeWidth = 10f })
            x += 34f
        }
        return bmp
    }
}
