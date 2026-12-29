package com.watchbridge.app.parser

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure Kotlin parser for Google Maps turn-by-turn notifications (Vietnamese & English).
 * Kept Android-free so it can be unit tested directly on JVM.
 */
object MapsNotificationParser {

    private val DISTANCE_REGEX = Regex(
        """(\d+(?:[.,]\d+)?)\s*(km|kilômét|kilomet|m|mét|met|mi|mile|miles|yd|yard|yards|ft|foot|feet)(?![a-zA-ZÀ-ỹ])""",
        RegexOption.IGNORE_CASE
    )

    private val ETA_LINE_REGEX = Regex(
        """\b\d+\s*(phút|giờ|min|mins|hr|hrs)\b""",
        RegexOption.IGNORE_CASE
    )

    // Order matters: check more specific phrases before generic ones.
    private val U_TURN_PATTERNS = listOf(
        "quay đầu", "quay xe", "vòng ngược lại", "đảo chiều", "u-turn", "u turn", "uturn"
    )
    private val SLIGHT_LEFT_PATTERNS = listOf(
        "chếch sang trái", "chếch về trái", "chếch trái", "lệch sang trái", "lệch trái",
        "nhẹ sang trái", "đi về bên trái", "giữ làn trái", "giữ bên trái", "bám trái",
        "slight left", "bear left", "keep left"
    )
    private val SLIGHT_RIGHT_PATTERNS = listOf(
        "chếch sang phải", "chếch về phải", "chếch phải", "lệch sang phải", "lệch phải",
        "nhẹ sang phải", "đi về bên phải", "giữ làn phải", "giữ bên phải", "bám phải",
        "slight right", "bear right", "keep right"
    )
    private val LEFT_PATTERNS = listOf(
        "rẽ trái", "quẹo trái", "ngoặt trái", "cua trái", "sang trái", "bên trái",
        "về trái", "làn trái", "nhánh trái", "phía trái", "ra bên trái",
        "turn left", "sharp left", "exit left", "left onto", "left at"
    )
    private val RIGHT_PATTERNS = listOf(
        "rẽ phải", "quẹo phải", "ngoặt phải", "cua phải", "sang phải", "bên phải",
        "về phải", "làn phải", "nhánh phải", "phía phải", "ra bên phải",
        "turn right", "sharp right", "exit right", "right onto", "right at"
    )
    private val STRAIGHT_PATTERNS = listOf(
        "đi thẳng", "tiếp tục", "đi tiếp", "vòng xuyến", "vòng xoay", "đi vào vòng",
        "ra khỏi vòng", "nhập vào", "lối ra", "hướng về", "về hướng", "điểm đến",
        "đã đến", "tới nơi", "head ", "continue", "go straight", "keep straight",
        "straight", "proceed", "roundabout", "take exit", "merge", "arrived", "destination"
    )

    private val IGNORE_PATTERNS = listOf(
        "đang tính đường", "đang tìm đường", "calculating route", "searching for gps",
        "hãy đánh giá", "rate this", "chia sẻ ảnh", "share a photo"
    )

    private val STRIP_BEFORE_STREET = listOf(
        Regex("""^.*?\bvào\s+đường\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\bvào\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\btại\s+đường\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\btại\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\bhướng\s+về\s+phía\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\bhướng\s+về\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\btowards?\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\bonto\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\btrên\s+đường\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\btrên\s+""", RegexOption.IGNORE_CASE),
        Regex("""^.*?\bon\s+""", RegexOption.IGNORE_CASE)
    )

    private val STREET_PREFIX_CLEANUP = listOf(
        Regex("""^(đường|phố|ngõ|hẻm|đ\.|p\.)\s+""", RegexOption.IGNORE_CASE) to "",
        Regex("""^đại\s+lộ\s+""", RegexOption.IGNORE_CASE) to "ĐL ",
        Regex("""^quốc\s+lộ\s+""", RegexOption.IGNORE_CASE) to "QL",
        Regex("""^tỉnh\s+lộ\s+""", RegexOption.IGNORE_CASE) to "TL"
    )

    fun parse(title: String?, text: String?, subText: String? = null): NavInstruction? {
        return parse(
            title = title,
            text = text,
            subText = subText,
            extraCandidates = emptyList()
        )
    }

    fun parse(
        title: String?,
        text: String?,
        subText: String? = null,
        extraCandidates: List<String> = emptyList()
    ): NavInstruction? {
        val cleanTitle = normalizeSpaces(title)
        val cleanText = normalizeSpaces(text)
        val cleanSub = normalizeSpaces(subText)
        val cleanExtras = extraCandidates
            .map { normalizeSpaces(it) }
            .filter { it.isNotBlank() }
            .distinct()

        val primaryParts = listOf(cleanTitle, cleanText, cleanSub)
            .filter { it.isNotBlank() }
            .distinct()

        val allParts = (primaryParts + cleanExtras).distinct()
        if (allParts.isEmpty()) return null

        val combined = allParts.joinToString(" · ")
        val lower = combined.lowercase(Locale.ROOT)
        if (IGNORE_PATTERNS.any { lower.contains(it) }) return null

        // Prefer non-ETA lines (like "200 m" or "Rẽ phải vào...") when extracting distance.
        val nonEtaParts = allParts.filterNot { isEtaSummaryLine(it) }
        val distanceSource = (nonEtaParts + allParts).firstOrNull { extractDistance(it) != null }
        val distanceMatch = distanceSource?.let { extractDistance(it) }
        val arrowMatch = detectDirection(lower)

        // Require at least a recognized maneuver or a non-ETA distance so we skip generic Maps notifications.
        val hasNonEtaDistance = nonEtaParts.any { extractDistance(it) != null }
        if (arrowMatch == null && !hasNonEtaDistance) {
            return null
        }

        // Never fabricate "STRAIGHT" when Google Maps didn't expose a turn keyword.
        val arrow = arrowMatch ?: DirectionArrow.UNKNOWN
        val street = extractStreetFromCandidates(
            listOf(cleanText, cleanTitle) + cleanExtras.filterNot { isEtaSummaryLine(it) }
        )

        return NavInstruction(
            arrow = arrow,
            distanceMeters = distanceMatch?.first,
            distanceText = distanceMatch?.second,
            street = street
        )
    }

    private fun isEtaSummaryLine(line: String): Boolean {
        return ETA_LINE_REGEX.containsMatchIn(line) &&
            detectDirection(line.lowercase(Locale.ROOT)) == null
    }

    private fun normalizeSpaces(input: String?): String {
        if (input.isNullOrBlank()) return ""
        return input
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace('\u2009', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    internal fun detectDirection(lowerText: String): DirectionArrow? {
        return when {
            U_TURN_PATTERNS.any { lowerText.contains(it) } -> DirectionArrow.U_TURN
            SLIGHT_LEFT_PATTERNS.any { lowerText.contains(it) } -> DirectionArrow.SLIGHT_LEFT
            SLIGHT_RIGHT_PATTERNS.any { lowerText.contains(it) } -> DirectionArrow.SLIGHT_RIGHT
            LEFT_PATTERNS.any { lowerText.contains(it) } -> DirectionArrow.LEFT
            RIGHT_PATTERNS.any { lowerText.contains(it) } -> DirectionArrow.RIGHT
            STRAIGHT_PATTERNS.any { lowerText.contains(it) } -> DirectionArrow.STRAIGHT
            else -> null
        }
    }

    internal fun extractDistance(input: String): Pair<Int, String>? {
        val match = DISTANCE_REGEX.find(input) ?: return null
        val valueStr = match.groupValues[1].replace(',', '.')
        val value = valueStr.toDoubleOrNull() ?: return null
        val unit = match.groupValues[2].lowercase(Locale.ROOT)

        val meters = when (unit) {
            "km", "kilômét", "kilomet" -> (value * 1000.0).roundToInt()
            "m", "mét", "met" -> value.roundToInt()
            "mi", "mile", "miles" -> (value * 1609.34).roundToInt()
            "yd", "yard", "yards" -> (value * 0.9144).roundToInt()
            "ft", "foot", "feet" -> (value * 0.3048).roundToInt()
            else -> return null
        }

        val formatted = formatDistance(meters)
        return meters to formatted
    }

    fun formatDistance(meters: Int): String {
        return if (meters >= 1000) {
            val km = meters / 1000.0
            if (meters % 1000 == 0) {
                "${meters / 1000}km"
            } else {
                String.format(Locale.US, "%.1fkm", km)
            }
        } else {
            "${meters.coerceAtLeast(0)}m"
        }
    }

    internal fun extractStreet(title: String, text: String): String {
        return extractStreetFromCandidates(listOf(text, title))
    }

    private val GENERIC_LABELS = setOf(
        "google maps", "google maps go", "maps",
        "đang chỉ đường", "chỉ đường", "đang dẫn đường", "dẫn đường",
        "navigating", "navigation", "directions", "in navigation"
    )

    internal fun extractStreetFromCandidates(rawCandidates: List<String>): String {
        // In Google Maps, text usually carries the maneuver + street ("Rẽ phải vào Đường Lê Lợi"),
        // while title often carries the distance or maneuver ("200 m").
        val candidates = rawCandidates
            .map { normalizeSpaces(it) }
            .filter { it.isNotBlank() }
            .filterNot { it.lowercase(Locale.ROOT) in GENERIC_LABELS }
            .distinct()

        // Pass 1: prefer candidates with explicit transition prepositions ("vào", "onto", "trên", ...).
        // Pass 2: accept any remaining candidate after stripping distance & leading maneuver.
        var fallbackStreet = ""
        for (candidate in candidates) {
            var cleaned = candidate
                .replace(DISTANCE_REGEX, "")
                .replace("•", " ")
                .replace("·", " ")
                .replace(Regex("""\s+"""), " ")
                .trim(' ', '-', '–', ',', ':')

            // Prefer text after Vietnamese/English transition prepositions.
            var strippedByPreposition = false
            for (regex in STRIP_BEFORE_STREET) {
                if (regex.containsMatchIn(cleaned)) {
                    cleaned = regex.replace(cleaned, "").trim()
                    strippedByPreposition = true
                    break
                }
            }

            // If no preposition matched, strip leading maneuver phrases.
            if (!strippedByPreposition) {
                cleaned = stripLeadingManeuver(cleaned)
            }

            // Clean redundant prefixes like "Đường", "Phố", "Đại lộ", "Quốc lộ".
            for ((regex, replacement) in STREET_PREFIX_CLEANUP) {
                cleaned = regex.replace(cleaned, replacement)
            }

            // Remove trailing ETA/distance snippets separated by " - " or "(".
            cleaned = cleaned
                .substringBefore(" - ")
                .substringBefore(" (")
                .trim(' ', '-', '–', ',', ':', '.')

            if (cleaned.length >= 2 && cleaned.lowercase(Locale.ROOT) !in GENERIC_LABELS) {
                if (strippedByPreposition) {
                    return cleaned
                }
                if (fallbackStreet.isEmpty()) {
                    fallbackStreet = cleaned
                }
            }
        }
        return fallbackStreet
    }

    private fun stripLeadingManeuver(input: String): String {
        val allPatterns = (U_TURN_PATTERNS + SLIGHT_LEFT_PATTERNS + SLIGHT_RIGHT_PATTERNS +
            LEFT_PATTERNS + RIGHT_PATTERNS + STRAIGHT_PATTERNS)
            .sortedByDescending { it.length }

        var result = input.trim()
        val lower = result.lowercase(Locale.ROOT)
        for (pattern in allPatterns) {
            val trimmedPattern = pattern.trim()
            if (lower.startsWith(trimmedPattern)) {
                result = result.substring(trimmedPattern.length).trim(' ', '-', '–', ',', ':')
                break
            }
        }
        return result
    }
}
