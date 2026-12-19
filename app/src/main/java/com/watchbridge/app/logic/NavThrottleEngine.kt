package com.watchbridge.app.logic

import com.watchbridge.app.parser.NavInstruction

/**
 * Anti-spam gate for Google Maps notifications forwarded to the watch.
 *
 * Rules:
 * - Always enforce a minimum cooldown (default 5s) between consecutive emissions.
 * - Emit immediately on first instruction.
 * - Thereafter, emit only when:
 *   1. Direction arrow changed (e.g. ↑ -> →), OR
 *   2. Street changed (when both non-empty), OR
 *   3. Remaining distance dropped by at least [distanceThresholdMeters] (default 100m).
 */
class NavThrottleEngine(
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private var lastEmitted: NavInstruction? = null
    private var lastEmitTimeMs: Long = 0L

    fun shouldEmit(
        instruction: NavInstruction,
        distanceThresholdMeters: Int,
        cooldownSeconds: Int
    ): Boolean {
        val now = nowMs()
        val prev = lastEmitted

        if (prev == null) {
            record(instruction, now)
            return true
        }

        val cooldownMs = cooldownSeconds.coerceAtLeast(1) * 1000L
        if (now - lastEmitTimeMs < cooldownMs) {
            return false
        }

        val directionChanged = instruction.arrow != prev.arrow
        val streetChanged = instruction.street.isNotBlank() &&
            prev.street.isNotBlank() &&
            !instruction.street.equals(prev.street, ignoreCase = true)

        val distanceDroppedEnough = isDistanceDropSignificant(
            previousMeters = prev.distanceMeters,
            currentMeters = instruction.distanceMeters,
            thresholdMeters = distanceThresholdMeters
        )

        return if (directionChanged || streetChanged || distanceDroppedEnough) {
            record(instruction, now)
            true
        } else {
            false
        }
    }

    private fun isDistanceDropSignificant(
        previousMeters: Int?,
        currentMeters: Int?,
        thresholdMeters: Int
    ): Boolean {
        if (previousMeters == null || currentMeters == null) return false
        val threshold = thresholdMeters.coerceAtLeast(1)
        return (previousMeters - currentMeters) >= threshold
    }

    private fun record(instruction: NavInstruction, timeMs: Long) {
        lastEmitted = instruction
        lastEmitTimeMs = timeMs
    }

    fun reset() {
        lastEmitted = null
        lastEmitTimeMs = 0L
    }
}
