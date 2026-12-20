package com.watchbridge.app.parser

enum class DirectionArrow(val symbol: String, val shortText: String) {
    STRAIGHT("↑", "THẲNG"),
    SLIGHT_LEFT("↖", "C.TRÁI"),
    SLIGHT_RIGHT("↗", "C.PHẢI"),
    LEFT("←", "TRÁI"),
    RIGHT("→", "PHẢI"),
    U_TURN("↓", "QUAY ĐẦU")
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
     * - useText = true  -> Plain Vietnamese text (best for Haylou RT3)
     */
    fun toShortWatchText(useText: Boolean = false, maxLength: Int = 42): String {
        val direction = if (useText) arrow.shortText else arrow.symbol
        val parts = buildList {
            add(direction)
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
