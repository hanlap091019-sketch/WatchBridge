package com.watchbridge.app.parser

import kotlin.math.abs

/**
 * Pure Kotlin geometric classifier for Google Maps turn-by-turn arrow icons
 * (e.g. white maneuver arrow on transparent/solid background in notification largeIcon).
 *
 * Kept Android-free so it can be unit tested directly on JVM.
 */
object MapsArrowBitmapClassifier {

    /**
     * Classifies a foreground mask of size [width] x [height] where [isForeground]
     * returns true for arrow pixels.
     */
    fun classifyMask(
        width: Int,
        height: Int,
        isForeground: (x: Int, y: Int) -> Boolean
    ): DirectionArrow? {
        if (width < 8 || height < 8) return null

        var minX = width
        var maxX = -1
        var minY = height
        var maxY = -1
        var totalPixels = 0

        for (y in 0 until height) {
            for (x in 0 until width) {
                if (isForeground(x, y)) {
                    totalPixels++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        // Ignore empty or nearly-full icons (e.g. generic square photos/avatars).
        val area = width * height
        if (totalPixels < 20 || totalPixels > (area * 0.75).toInt()) return null

        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        if (bw < 6 || bh < 6) return null

        // Check for a U-turn: two distinct vertical stems separated by a horizontal gap
        // near the VERY BOTTOM (y = 0.78..0.95). Scanning higher (e.g. 0.55) falsely catches
        // the lower wing of a right/left-turn arrowhead alongside the vertical stem!
        var dualStemRows = 0
        val scanStartY = minY + (bh * 0.78f).toInt()
        val scanEndY = minY + (bh * 0.95f).toInt()
        val totalScanRows = (scanEndY - scanStartY + 1).coerceAtLeast(1)
        val minGapWidth = (bw * 0.14f).toInt().coerceAtLeast(2)

        for (y in scanStartY..scanEndY) {
            var state = 0 // 0 = before left stem, 1 = in left stem, 2 = in gap, 3 = in right stem
            var gapCount = 0
            for (x in minX..maxX) {
                val fg = isForeground(x, y)
                when (state) {
                    0 -> if (fg) state = 1
                    1 -> if (!fg) {
                        state = 2
                        gapCount = 1
                    }
                    2 -> if (!fg) {
                        gapCount++
                    } else if (gapCount >= minGapWidth) {
                        state = 3
                        break
                    } else {
                        state = 1
                    }
                }
            }
            if (state == 3) dualStemRows++
        }
        if (dualStemRows.toFloat() / totalScanRows >= 0.65f) {
            return DirectionArrow.U_TURN
        }

        // Compute normalized X centroids for the top (arrowhead + turn arm) and very bottom (stem only).
        val topEndY = minY + (bh * 0.45f).toInt()
        val bottomStartY = minY + (bh * 0.72f).toInt()

        var topSumX = 0.0
        var topCount = 0
        var bottomSumX = 0.0
        var bottomCount = 0

        // Also track horizontal fill in upper vs lower right/left to distinguish sharp vs slight turns.
        var midRightMaxX = 0f
        var midLeftMinX = 1f

        val midStartY = minY + (bh * 0.25f).toInt()
        val midEndY = minY + (bh * 0.55f).toInt()

        for (y in minY..maxY) {
            for (x in minX..maxX) {
                if (!isForeground(x, y)) continue
                val nx = if (bw > 1) (x - minX).toFloat() / (bw - 1) else 0.5f
                if (y <= topEndY) {
                    topSumX += nx
                    topCount++
                }
                if (y >= bottomStartY) {
                    bottomSumX += nx
                    bottomCount++
                }
                if (y in midStartY..midEndY) {
                    if (nx > midRightMaxX) midRightMaxX = nx
                    if (nx < midLeftMinX) midLeftMinX = nx
                }
            }
        }

        if (topCount == 0 || bottomCount == 0) return null

        val topX = (topSumX / topCount).toFloat()
        val bottomX = (bottomSumX / bottomCount).toFloat()
        val shift = topX - bottomX

        // Count bottom-stem center relative to total bounding box width.
        var bottomMinX = maxX
        var bottomMaxX = minX
        for (y in bottomStartY..maxY) {
            for (x in minX..maxX) {
                if (isForeground(x, y)) {
                    if (x < bottomMinX) bottomMinX = x
                    if (x > bottomMaxX) bottomMaxX = x
                }
            }
        }
        val bottomCenterRatio = if (bw > 1) {
            (((bottomMinX + bottomMaxX) / 2f) - minX) / (bw - 1)
        } else {
            0.5f
        }

        return when {
            // Sharp or slight right: stem sits on the left half, arrowhead shifts right.
            bottomCenterRatio <= 0.42f && shift >= 0.14f -> {
                if (midRightMaxX >= 0.90f && bottomX <= 0.34f) {
                    DirectionArrow.RIGHT
                } else {
                    DirectionArrow.SLIGHT_RIGHT
                }
            }
            // Sharp or slight left: stem sits on the right half, arrowhead shifts left.
            bottomCenterRatio >= 0.58f && shift <= -0.14f -> {
                if (midLeftMinX <= 0.10f && bottomX >= 0.66f) {
                    DirectionArrow.LEFT
                } else {
                    DirectionArrow.SLIGHT_LEFT
                }
            }
            // Straight: stem and head stay centered and vertically aligned.
            abs(bottomCenterRatio - 0.5f) <= 0.18f && abs(shift) <= 0.14f -> {
                DirectionArrow.STRAIGHT
            }
            // Secondary fallback for skewed arrows whose stem is slightly closer to center.
            shift >= 0.22f -> DirectionArrow.RIGHT
            shift <= -0.22f -> DirectionArrow.LEFT
            else -> null
        }
    }

    /**
     * Convenience wrapper for ARGB pixel arrays (Android Bitmap.getPixels).
     * Handles both transparent-background icons (like Google Maps largeIcon)
     * and opaque-background icons (by contrasting with border pixels).
     */
    fun classifyArgbPixels(width: Int, height: Int, pixels: IntArray): DirectionArrow? {
        if (width < 8 || height < 8 || pixels.size < width * height) return null

        var transparentCount = 0
        var opaqueCount = 0
        for (i in 0 until width * height) {
            val alpha = (pixels[i] ushr 24) and 0xFF
            if (alpha < 80) transparentCount++ else if (alpha >= 160) opaqueCount++
        }

        return if (transparentCount >= (width * height * 0.10).toInt() && opaqueCount >= 20) {
            classifyMask(width, height) { x, y ->
                ((pixels[y * width + x] ushr 24) and 0xFF) >= 128
            }
        } else {
            // Opaque background: compare luminance against average corner color.
            val corners = intArrayOf(
                pixels[0],
                pixels[width - 1],
                pixels[(height - 1) * width],
                pixels[height * width - 1]
            )
            val bgLum = corners.map { luminance(it) }.average()
            classifyMask(width, height) { x, y ->
                abs(luminance(pixels[y * width + x]) - bgLum) >= 70.0
            }
        }
    }

    private fun luminance(argb: Int): Double {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return 0.299 * r + 0.587 * g + 0.114 * b
    }
}
