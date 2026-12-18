package com.example.world

import org.json.JSONObject

enum class WorldTimeMode(val labelEn: String, val labelBn: String) {
    DAY("Day", "দিন"),
    SUNSET("Sunset", "সন্ধ্যা"),
    NIGHT("Night", "রাত");

    fun next(): WorldTimeMode = when (this) {
        DAY -> SUNSET
        SUNSET -> NIGHT
        NIGHT -> DAY
    }
}

enum class HeadShape(val labelEn: String, val labelBn: String) {
    ROUND("Round", "গোল"),
    OVAL("Oval", "ডিম্বাকৃতি"),
    CHIBI("Cute", "কিউট"),
    SQUARE("Sharp", "শার্প")
}

enum class EyeStyle(val labelEn: String, val labelBn: String) {
    CUTE_ROUND("Bright", "উজ্জ্বল"),
    HAPPY_ARC("Happy", "হাসিখুশি"),
    COOL_SHARP("Cool", "কুল"),
    SPARKLE("Sparkle", "ঝলমলে"),
    WINK("Wink", "উইঙ্ক")
}

enum class BrowStyle(val labelEn: String, val labelBn: String) {
    SOFT("Soft", "হালকা"),
    ARCHED("Arched", "বাঁকানো"),
    THICK("Bold", "গাঢ়"),
    PLAYFUL("Playful", "দুষ্টু")
}

enum class MouthStyle(val labelEn: String, val labelBn: String) {
    SMILE("Smile", "মিষ্টি হাসি"),
    BIG_GRIN("Big Grin", "বড় হাসি"),
    CAT_SMILE("Cat :3", "কিউট :3"),
    CALM("Calm", "শান্ত"),
    SURPRISED("Wow", "অবাক")
}

enum class HairStyle(val labelEn: String, val labelBn: String) {
    SHORT_SPIKY("Spiky", "স্পাইকি"),
    SIDE_PART("Classic", "ক্লাসিক"),
    BOB_CUT("Bob Cut", "বব কাট"),
    LONG_WAVY("Long Wavy", "লম্বা চুল"),
    PONYTAIL("Ponytail", "পনিটেল"),
    CURLY_AFRO("Curly", "কোঁকড়া"),
    BUN("Top Bun", "খোঁপা"),
    BUZZ("Short Crop", "ছোট চুল")
}

enum class HatStyle(val labelEn: String, val labelBn: String) {
    NONE("None", "কিছু না"),
    CAP("Cap", "ক্যাপ"),
    BEANIE("Beanie", "টুপি"),
    CAT_EARS("Cat Ears", "বিড়াল কান"),
    CROWN("Crown", "মুকুট"),
    HEADBAND("Headband", "ব্যান্ড")
}

enum class GlassesStyle(val labelEn: String, val labelBn: String) {
    NONE("None", "কিছু না"),
    ROUND("Round", "গোল চশমা"),
    SUNGLASSES("Shades", "সানগ্লাস"),
    CAT_EYE("Stylish", "স্টাইলিশ")
}

enum class OutfitStyle(val labelEn: String, val labelBn: String) {
    HOODIE("Hoodie", "হুডি"),
    TEE("T-Shirt", "টি-শার্ট"),
    JACKET("Jacket", "জ্যাকেট"),
    DRESS("Tunic", "টিউনিক"),
    SPORTY("Jersey", "জার্সি")
}

object WorldAvatarPalette {
    val skinTones: List<Int> = listOf(
        0xFFFFDFC4.toInt(),
        0xFFF6C6A5.toInt(),
        0xFFE4A77D.toInt(),
        0xFFC9875B.toInt(),
        0xFF9C603A.toInt(),
        0xFF6B3F24.toInt()
    )

    val eyeColors: List<Int> = listOf(
        0xFF1F1612.toInt(),
        0xFF3E2723.toInt(),
        0xFF1E88E5.toInt(),
        0xFF0D9488.toInt(),
        0xFF7C3AED.toInt(),
        0xFFD97706.toInt()
    )

    val hairColors: List<Int> = listOf(
        0xFF1A181B.toInt(),
        0xFF4A2E20.toInt(),
        0xFF8B4513.toInt(),
        0xFFD9A441.toInt(),
        0xFFC0392B.toInt(),
        0xFFEC4899.toInt(),
        0xFF2563EB.toInt(),
        0xFFDCE1E7.toInt()
    )

    val outfitColors: List<Int> = listOf(
        0xFF7C3AED.toInt(),
        0xFF0EA5E9.toInt(),
        0xFF10B981.toInt(),
        0xFFF59E0B.toInt(),
        0xFFEF4444.toInt(),
        0xFFEC4899.toInt(),
        0xFF1F2937.toInt(),
        0xFFF8FAFC.toInt()
    )

    val pantsColors: List<Int> = listOf(
        0xFF1E293B.toInt(),
        0xFF1D4ED8.toInt(),
        0xFF374151.toInt(),
        0xFF57534E.toInt(),
        0xFF312E81.toInt(),
        0xFF0F766E.toInt()
    )

    val shoeColors: List<Int> = listOf(
        0xFFF8FAFC.toInt(),
        0xFF111827.toInt(),
        0xFFEF4444.toInt(),
        0xFF2563EB.toInt(),
        0xFFD97706.toInt(),
        0xFFEC4899.toInt()
    )
}

data class WorldAvatarConfig(
    val skinToneIndex: Int = 1,
    val headShape: HeadShape = HeadShape.ROUND,
    val eyeStyle: EyeStyle = EyeStyle.CUTE_ROUND,
    val eyeColorHex: Int = WorldAvatarPalette.eyeColors[0],
    val browStyle: BrowStyle = BrowStyle.SOFT,
    val mouthStyle: MouthStyle = MouthStyle.SMILE,
    val blushEnabled: Boolean = true,
    val hairStyle: HairStyle = HairStyle.SIDE_PART,
    val hairColorHex: Int = WorldAvatarPalette.hairColors[0],
    val hatStyle: HatStyle = HatStyle.NONE,
    val hatColorHex: Int = WorldAvatarPalette.outfitColors[0],
    val glassesStyle: GlassesStyle = GlassesStyle.NONE,
    val outfitStyle: OutfitStyle = OutfitStyle.HOODIE,
    val shirtColorHex: Int = WorldAvatarPalette.outfitColors[0],
    val pantsColorHex: Int = WorldAvatarPalette.pantsColors[0],
    val shoesColorHex: Int = WorldAvatarPalette.shoeColors[0],
    val bodyScale: Float = 1.0f
) {
    fun skinHex(): Int =
        WorldAvatarPalette.skinTones[skinToneIndex.coerceIn(0, WorldAvatarPalette.skinTones.lastIndex)]

    fun toJson(): String = JSONObject().apply {
        put("st", skinToneIndex.coerceIn(0, WorldAvatarPalette.skinTones.lastIndex))
        put("hs", headShape.ordinal)
        put("es", eyeStyle.ordinal)
        put("ec", eyeColorHex)
        put("bs", browStyle.ordinal)
        put("ms", mouthStyle.ordinal)
        put("bl", blushEnabled)
        put("hr", hairStyle.ordinal)
        put("hc", hairColorHex)
        put("ht", hatStyle.ordinal)
        put("htc", hatColorHex)
        put("gl", glassesStyle.ordinal)
        put("os", outfitStyle.ordinal)
        put("sc", shirtColorHex)
        put("pc", pantsColorHex)
        put("shc", shoesColorHex)
        put("bsc", ((bodyScale.coerceIn(0.86f, 1.16f) * 100f).toInt()))
    }.toString()

    companion object {
        fun fromJson(raw: String?): WorldAvatarConfig {
            if (raw.isNullOrBlank()) return WorldAvatarConfig()
            return runCatching {
                val obj = JSONObject(raw)
                WorldAvatarConfig(
                    skinToneIndex = obj.optInt("st", 1).coerceIn(0, WorldAvatarPalette.skinTones.lastIndex),
                    headShape = HeadShape.entries.getOrElse(obj.optInt("hs", 0)) { HeadShape.ROUND },
                    eyeStyle = EyeStyle.entries.getOrElse(obj.optInt("es", 0)) { EyeStyle.CUTE_ROUND },
                    eyeColorHex = obj.optInt("ec", WorldAvatarPalette.eyeColors[0]),
                    browStyle = BrowStyle.entries.getOrElse(obj.optInt("bs", 0)) { BrowStyle.SOFT },
                    mouthStyle = MouthStyle.entries.getOrElse(obj.optInt("ms", 0)) { MouthStyle.SMILE },
                    blushEnabled = obj.optBoolean("bl", true),
                    hairStyle = HairStyle.entries.getOrElse(obj.optInt("hr", 1)) { HairStyle.SIDE_PART },
                    hairColorHex = obj.optInt("hc", WorldAvatarPalette.hairColors[0]),
                    hatStyle = HatStyle.entries.getOrElse(obj.optInt("ht", 0)) { HatStyle.NONE },
                    hatColorHex = obj.optInt("htc", WorldAvatarPalette.outfitColors[0]),
                    glassesStyle = GlassesStyle.entries.getOrElse(obj.optInt("gl", 0)) { GlassesStyle.NONE },
                    outfitStyle = OutfitStyle.entries.getOrElse(obj.optInt("os", 0)) { OutfitStyle.HOODIE },
                    shirtColorHex = obj.optInt("sc", WorldAvatarPalette.outfitColors[0]),
                    pantsColorHex = obj.optInt("pc", WorldAvatarPalette.pantsColors[0]),
                    shoesColorHex = obj.optInt("shc", WorldAvatarPalette.shoeColors[0]),
                    bodyScale = (obj.optInt("bsc", 100) / 100f).coerceIn(0.86f, 1.16f)
                )
            }.getOrDefault(WorldAvatarConfig())
        }

        fun defaultForUid(uid: String): WorldAvatarConfig {
            val h = uid.hashCode() and 0x7FFFFFFF
            return WorldAvatarConfig(
                skinToneIndex = h % WorldAvatarPalette.skinTones.size,
                hairStyle = HairStyle.entries[h % HairStyle.entries.size],
                hairColorHex = WorldAvatarPalette.hairColors[(h / 3) % WorldAvatarPalette.hairColors.size],
                shirtColorHex = WorldAvatarPalette.outfitColors[(h / 5) % WorldAvatarPalette.outfitColors.size],
                pantsColorHex = WorldAvatarPalette.pantsColors[(h / 7) % WorldAvatarPalette.pantsColors.size],
                shoesColorHex = WorldAvatarPalette.shoeColors[(h / 11) % WorldAvatarPalette.shoeColors.size]
            )
        }
    }
}

enum class AvatarEmote(val emoji: String, val labelEn: String, val labelBn: String) {
    NONE("", "", ""),
    WAVE("👋", "Wave", "হাই"),
    DANCE("💃", "Dance", "নাচ"),
    JUMP("✨", "Jump", "লাফ"),
    HEART("❤️", "Love", "ভালোবাসা")
}

enum class WorldTableGameType(val labelEn: String, val labelBn: String) {
    LUDO("Ludo Table", "লুডু টেবিল"),
    TIC_TAC_TOE("Tic-Tac-Toe Table", "টিকিট্যাক টেবিল")
}

data class WorldSeatPoint(
    val seatId: String,
    val x: Float,
    val z: Float,
    val yawDeg: Float,
    val seatHeight: Float = 0.44f,
    val tableId: String? = null,
    val seatIndex: Int = -1
)

data class WorldGameTable(
    val id: String,
    val labelEn: String,
    val labelBn: String,
    val gameType: WorldTableGameType,
    val x: Float,
    val z: Float,
    val yawDeg: Float = 0f,
    val seat0: WorldSeatPoint,
    val seat1: WorldSeatPoint
)

data class WorldObstacle(
    val x: Float,
    val z: Float,
    val radius: Float
)

data class CollectibleStar(
    val id: Int,
    val x: Float,
    val z: Float,
    val collectedAtMs: Long = 0L
)

data class ParkBallState(
    val x: Float = 11.5f,
    val z: Float = 15.0f,
    val vx: Float = 0f,
    val vz: Float = 0f
)

data class WorldPlayerState(
    val uid: String,
    val agoraUid: Int,
    val displayName: String,
    val x: Float = 0f,
    val z: Float = 5.5f,
    val yawDeg: Float = 180f,
    val isMoving: Boolean = false,
    val walkPhase: Float = 0f,
    val jumpOffset: Float = 0f,
    val seatId: String? = null,
    val seatedAtTableId: String? = null,
    val seatedAtSeatIndex: Int = -1,
    val emote: AvatarEmote = AvatarEmote.NONE,
    val emoteExpiresAtMs: Long = 0L,
    val chatBubble: String = "",
    val chatBubbleExpiresAtMs: Long = 0L,
    val avatar: WorldAvatarConfig = WorldAvatarConfig(),
    val isSpeaking: Boolean = false,
    val isMicMuted: Boolean = true,
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class ProjectedTagAnchor(
    val uid: String,
    val displayName: String,
    val chatBubble: String,
    val emoteEmoji: String,
    val isSpeaking: Boolean,
    val xNorm: Float,
    val yNorm: Float,
    val visible: Boolean
)

data class WorldPromptTarget(
    val labelEn: String,
    val labelBn: String,
    val seatPoint: WorldSeatPoint,
    val table: WorldGameTable? = null
)

object WorldMapCatalog {
    const val WORLD_HALF_EXTENT = 28.0f

    val tables: List<WorldGameTable> = listOf(
        WorldGameTable(
            id = "ludo_1",
            labelEn = "Plaza Ludo Table",
            labelBn = "প্লাজা লুডু টেবিল",
            gameType = WorldTableGameType.LUDO,
            x = -10.5f,
            z = 6.5f,
            yawDeg = 0f,
            seat0 = WorldSeatPoint("ludo_1_s0", -10.5f, 7.75f, 180f, tableId = "ludo_1", seatIndex = 0),
            seat1 = WorldSeatPoint("ludo_1_s1", -10.5f, 5.25f, 0f, tableId = "ludo_1", seatIndex = 1)
        ),
        WorldGameTable(
            id = "ludo_2",
            labelEn = "Garden Ludo Table",
            labelBn = "বাগান লুডু টেবিল",
            gameType = WorldTableGameType.LUDO,
            x = 10.5f,
            z = 6.5f,
            yawDeg = 0f,
            seat0 = WorldSeatPoint("ludo_2_s0", 10.5f, 7.75f, 180f, tableId = "ludo_2", seatIndex = 0),
            seat1 = WorldSeatPoint("ludo_2_s1", 10.5f, 5.25f, 0f, tableId = "ludo_2", seatIndex = 1)
        ),
        WorldGameTable(
            id = "ttt_1",
            labelEn = "Cafe Tic-Tac-Toe",
            labelBn = "ক্যাফে টিকিট্যাক টেবিল",
            gameType = WorldTableGameType.TIC_TAC_TOE,
            x = -10.5f,
            z = -6.5f,
            yawDeg = 0f,
            seat0 = WorldSeatPoint("ttt_1_s0", -10.5f, -5.25f, 180f, tableId = "ttt_1", seatIndex = 0),
            seat1 = WorldSeatPoint("ttt_1_s1", -10.5f, -7.75f, 0f, tableId = "ttt_1", seatIndex = 1)
        ),
        WorldGameTable(
            id = "ttt_2",
            labelEn = "Lantern Tic-Tac-Toe",
            labelBn = "লণ্ঠন টিকিট্যাক টেবিল",
            gameType = WorldTableGameType.TIC_TAC_TOE,
            x = 10.5f,
            z = -6.5f,
            yawDeg = 0f,
            seat0 = WorldSeatPoint("ttt_2_s0", 10.5f, -5.25f, 180f, tableId = "ttt_2", seatIndex = 0),
            seat1 = WorldSeatPoint("ttt_2_s1", 10.5f, -7.75f, 0f, tableId = "ttt_2", seatIndex = 1)
        )
    )

    val benches: List<WorldSeatPoint> = listOf(
        WorldSeatPoint("bench_north_1", -4.2f, 5.2f, 180f, seatHeight = 0.42f),
        WorldSeatPoint("bench_north_2", 4.2f, 5.2f, 180f, seatHeight = 0.42f),
        WorldSeatPoint("bench_south_1", -4.2f, -5.2f, 0f, seatHeight = 0.42f),
        WorldSeatPoint("bench_south_2", 4.2f, -5.2f, 0f, seatHeight = 0.42f),
        WorldSeatPoint("bench_cafe", 0.0f, -15.4f, 0f, seatHeight = 0.42f)
    )

    val lampPosts: List<Pair<Float, Float>> = listOf(
        -5.8f to 5.8f,
        5.8f to 5.8f,
        -5.8f to -5.8f,
        5.8f to -5.8f,
        -15.5f to 0.0f,
        15.5f to 0.0f,
        -4.8f to -17.2f,
        4.8f to -17.2f
    )

    val trees: List<Pair<Float, Float>> = listOf(
        -21.0f to 18.0f,
        -22.5f to 6.0f,
        -22.5f to -8.0f,
        -19.5f to -20.0f,
        21.0f to 18.0f,
        22.5f to 6.0f,
        22.5f to -8.0f,
        19.5f to -20.0f,
        -14.0f to 22.5f,
        14.0f to 22.5f,
        0.0f to 23.5f,
        -12.5f to -22.0f
    )

    val obstacles: List<WorldObstacle> = buildList {
        // Central fountain
        add(WorldObstacle(0f, 0f, 2.35f))
        // Cozy Mew Cafe building (north-back at z = -21.0)
        add(WorldObstacle(-2.2f, -21.0f, 2.4f))
        add(WorldObstacle(0.0f, -21.0f, 2.4f))
        add(WorldObstacle(2.2f, -21.0f, 2.4f))
        // Tables center collision
        tables.forEach { t -> add(WorldObstacle(t.x, t.z, 0.95f)) }
        // Tree trunks
        trees.forEach { (tx, tz) -> add(WorldObstacle(tx, tz, 0.72f)) }
        // Lamp posts
        lampPosts.forEach { (lx, lz) -> add(WorldObstacle(lx, lz, 0.35f)) }
    }

    val initialStars: List<CollectibleStar> = listOf(
        CollectibleStar(1, -5.0f, 10.5f),
        CollectibleStar(2, 5.0f, 10.5f),
        CollectibleStar(3, -15.5f, 12.0f),
        CollectibleStar(4, 15.5f, 12.0f),
        CollectibleStar(5, -16.0f, -12.0f),
        CollectibleStar(6, 16.0f, -12.0f),
        CollectibleStar(7, 0.0f, -11.5f),
        CollectibleStar(8, 0.0f, 15.5f),
        CollectibleStar(9, -18.5f, 0.0f),
        CollectibleStar(10, 18.5f, 0.0f)
    )
}
