package com.watchbridge.app.parser

enum class DirectionArrow(val symbol: String) {
    STRAIGHT("↑"),
    SLIGHT_LEFT("↖"),
    SLIGHT_RIGHT("↗"),
    LEFT("←"),
    RIGHT("→"),
    U_TURN("↶")
}

data class NavInstruction(
    val arrow: DirectionArrow,
    val distanceMeters: Int?,
    val distanceText: String?,
    val street: String
) {
    /**
     * Compact single-line text designed for narrow smartwatch screens
     * (Huawei Health / Haylou Fun).
     */
    fun toShortWatchText(maxLength: Int = 42): String {
        val parts = buildList {
            add(arrow.symbol)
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
