package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// StudyVault Exact Design Tokens
val InkText = Color(0xFF10302C)
val MutedText = Color(0xFF52625F)
val CanvasBackground = Color(0xFFF6F5F0)
val CardSurface = Color(0xFFFFFFFF)
val LineBorder = Color(0xFFE1E5E1)

val DeepTeal = Color(0xFF0F766E)
val DarkTeal = Color(0xFF0B5A54)
val LightTeal = Color(0xFFD5EEEA)

val WarmAmber = Color(0xFFF59E0B)
val LightAmber = Color(0xFFFDEBC8)
val OnAmberText = Color(0xFF2B1A00)

val SuccessGreen = Color(0xFF15803D)
val LightSuccess = Color(0xFFDCF3E4)

val DangerRed = Color(0xFFB42318)
val LightDanger = Color(0xFFFBE4E1)

// Backward-compatible semantic aliases
val DeepTealDark = DarkTeal
val DeepTealLight = Color(0xFF14B8A6)
val TealContainer = LightTeal
val OnTealContainer = InkText

val WarmAmberDark = Color(0xFFD97706)
val AmberContainer = LightAmber
val OnAmberContainer = OnAmberText

val OffWhiteBackground = CanvasBackground
val SurfaceCard = CardSurface
val TextPrimary = InkText
val TextSecondary = MutedText
val TextMuted = Color(0xFF758581)
val CardBorder = LineBorder
val DangerContainer = LightDanger

// Dark Theme Tokens
val DarkBackground = Color(0xFF0B1513)
val DarkCardSurface = Color(0xFF13221F)
val DarkSurfaceVariant = Color(0xFF1C302C)
val DarkInkText = Color(0xFFEFF5F3)
val DarkMutedText = Color(0xFFA7B8B3)
val DarkLineBorder = Color(0xFF253C37)

/**
 * Curated 80-colour palette spanning Red, Orange, Amber, Yellow, Lime, Green, Teal,
 * Cyan, Blue, Indigo, Purple, Pink, plus Slate, Brown, and Grey neutrals.
 * Every swatch is tuned so white text and icons remain crisp and readable,
 * and neighbouring swatches are visually distinct.
 */
val SubjectColorPalette: List<Long> = listOf(
    // 1. Teal (6)
    0xFF0F766E, // Deep Teal
    0xFF0D9488, // Rich Teal
    0xFF115E59, // Dark Pine Teal
    0xFF134E4A, // Midnight Teal
    0xFF0F6B66, // Sea Teal
    0xFF158078, // Jade Teal

    // 2. Blue (6)
    0xFF2563EB, // Royal Blue
    0xFF1D4ED8, // Cobalt Blue
    0xFF1E40AF, // Deep Sapphire
    0xFF1E3A8A, // Navy Blue
    0xFF0369A1, // Cerulean Blue
    0xFF0284C7, // Vivid Sky Blue

    // 3. Red (5)
    0xFFDC2626, // Crimson Red
    0xFFB91C1C, // Cardinal Red
    0xFF991B1B, // Dark Burgundy
    0xFFEF4444, // Bright Coral Red
    0xFF7F1D1D, // Oxblood Red

    // 4. Orange (5)
    0xFFEA580C, // Burnt Orange
    0xFFC2410C, // Terracotta Orange
    0xFF9A3412, // Rust Orange
    0xFFD9480F, // Vermilion Orange
    0xFFE8590C, // Tangerine Deep

    // 5. Amber (5)
    0xFFD97706, // Warm Amber
    0xFFB45309, // Rich Bronze Amber
    0xFF92400E, // Dark Cognac
    0xFF78350F, // Espresso Amber
    0xFFC86D00, // Honey Amber

    // 6. Yellow / Gold-Ochre (5) — deep gold/ochre tones so white text stays crisp
    0xFFB58900, // Solar Gold
    0xFF9A7200, // Antique Ochre
    0xFF856404, // Deep Mustard
    0xFF715600, // Dark Bronze Gold
    0xFFA1780A, // Marigold Ochre

    // 7. Lime / Olive (5)
    0xFF65830B, // Rich Lime
    0xFF4D7C0F, // Leaf Lime
    0xFF3F6212, // Moss Olive
    0xFF365314, // Deep Olive
    0xFF5A7512, // Chartreuse Olive

    // 8. Green (6)
    0xFF16A34A, // Vibrant Green
    0xFF15803D, // Forest Green
    0xFF166534, // Hunter Green
    0xFF14532D, // Pine Green
    0xFF059669, // Emerald Green
    0xFF047857, // Deep Emerald

    // 9. Cyan (5)
    0xFF0891B2, // Deep Cyan
    0xFF0E7490, // Ocean Cyan
    0xFF155E75, // Petrol Cyan
    0xFF164E63, // Abyss Cyan
    0xFF007C91, // Lagoon Cyan

    // 10. Indigo (6)
    0xFF4F46E5, // Electric Indigo
    0xFF4338CA, // Royal Indigo
    0xFF3730A3, // Deep Indigo
    0xFF312E81, // Midnight Indigo
    0xFF3B49DF, // Iris Indigo
    0xFF283593, // Ultramarine Indigo

    // 11. Purple (6)
    0xFF7C3AED, // Vivid Violet
    0xFF6D28D9, // Royal Violet
    0xFF5B21B6, // Deep Amethyst
    0xFF4C1D95, // Imperial Purple
    0xFF9333EA, // Orchid Purple
    0xFF7E22CE, // Plum Purple

    // 12. Pink / Magenta (6)
    0xFFDB2777, // Rose Pink
    0xFFBE185D, // Raspberry Pink
    0xFF9D174D, // Wine Berry
    0xFF831843, // Mulberry Pink
    0xFFC026D3, // Magenta Fuchsia
    0xFFA21CAF, // Deep Magenta

    // 13. Slate (5)
    0xFF475569, // Cool Slate
    0xFF334155, // Steel Slate
    0xFF1E293B, // Charcoal Slate
    0xFF0F172A, // Ink Slate
    0xFF3B4D63, // Storm Slate

    // 14. Brown (5)
    0xFF7C4A2D, // Chestnut Brown
    0xFF5D4037, // Cocoa Brown
    0xFF4E342E, // Espresso Brown
    0xFF6D4C41, // Walnut Brown
    0xFF8D5524, // Caramel Brown

    // 15. Grey (4)
    0xFF52525B, // Zinc Grey
    0xFF3F3F46, // Graphite Grey
    0xFF4B5563, // Pewter Grey
    0xFF27272A  // Obsidian Grey
)

fun firstUnusedColor(usedColors: Set<Long>): Long {
    return SubjectColorPalette.firstOrNull { it !in usedColors } ?: SubjectColorPalette.first()
}

/**
 * Picks the color from [SubjectColorPalette] that is perceptually furthest (in CIELAB)
 * from [previousColor] and from all other [usedColors], preferring unused colors first.
 */
fun pickFurthestUnusedColor(
    usedColors: Collection<Long>,
    previousColor: Long? = usedColors.lastOrNull()
): Long {
    val usedSet = usedColors.toSet()
    val candidates = SubjectColorPalette.filter { it !in usedSet }.ifEmpty { SubjectColorPalette }
    if (usedSet.isEmpty() && previousColor == null) {
        return candidates.first()
    }

    val referenceColors = if (usedSet.isNotEmpty()) usedSet.toList() else listOfNotNull(previousColor)
    val refLabs = referenceColors.map { argb ->
        DoubleArray(3).also { androidx.core.graphics.ColorUtils.colorToLAB(argb.toInt(), it) }
    }
    val prevLab = previousColor?.let { argb ->
        DoubleArray(3).also { androidx.core.graphics.ColorUtils.colorToLAB(argb.toInt(), it) }
    }

    fun labDist(a: DoubleArray, b: DoubleArray): Double {
        val dl = a[0] - b[0]
        val da = a[1] - b[1]
        val db = a[2] - b[2]
        return kotlin.math.sqrt(dl * dl + da * da + db * db)
    }

    val candLab = DoubleArray(3)
    var bestColor = candidates.first()
    var bestScore = -1.0

    for (candidate in candidates) {
        androidx.core.graphics.ColorUtils.colorToLAB(candidate.toInt(), candLab)
        val minDistToUsed = refLabs.minOf { ref -> labDist(candLab, ref) }
        val distToPrev = if (prevLab != null) labDist(candLab, prevLab) else minDistToUsed
        val score = minDistToUsed * 0.65 + distToPrev * 0.35
        if (score > bestScore) {
            bestScore = score
            bestColor = candidate
        }
    }
    return bestColor
}
