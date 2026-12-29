package com.watchbridge.app.parser

enum class DirectionArrow(val symbol: String, val shortText: String, val shortTextEn: String) {
    STRAIGHT("↑", "THẲNG", "STRAIGHT"),
    SLIGHT_LEFT("↖", "C.TRÁI", "S.LEFT"),
    SLIGHT_RIGHT("↗", "C.PHẢI", "S.RIGHT"),
    LEFT("←", "TRÁI", "LEFT"),
    RIGHT("→", "PHẢI", "RIGHT"),
    U_TURN("↓", "QUAY ĐẦU", "U-TURN"),
    UNKNOWN("•", "", "")
}

data class NavInstruction(
    val arrow: DirectionArrow,
    val distanceMeters: Int?,
    val distanceText: String?,
    val street: String
) {
    /**
     * Compact single-line text designed for narrow smartwatch screens.
     * - useText = false -> Group 1 Unicode arrows (best for Huawei Band 7)
     * - useText = true  -> Plain text (best for Haylou RT3)
     */
    fun toShortWatchText(
        useText: Boolean = false,
        maxLength: Int = 42,
        useEnglish: Boolean = false
    ): String {
        val direction = when {
            !useText -> arrow.symbol
            useEnglish -> arrow.shortTextEn
            else -> arrow.shortText
        }
        val parts = buildList {
            if (direction.isNotBlank()) {
                add(direction)
            }
            if (!distanceText.isNullOrBlank()) {
                add(distanceText)
            }
            if (street.isNotBlank()) {
                add(street)
            }
        }
        val combined = parts.joinToString(" ").trim()
        return if (combined.length <= maxLength) {
            combined
        } else {
            combined.take(maxLength - 1).trimEnd() + "…"
        }
    }
}
