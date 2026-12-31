package com.watchbridge.app

import com.watchbridge.app.logic.NavThrottleEngine
import com.watchbridge.app.parser.DirectionArrow
import com.watchbridge.app.parser.MapsArrowBitmapClassifier
import com.watchbridge.app.parser.MapsNotificationParser
import com.watchbridge.app.update.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchBridgeLogicTest {

    @Test
    fun parseVietnameseTurnRightWithDistance() {
        val result = MapsNotificationParser.parse(
            title = "150 m",
            text = "Rẽ phải vào Đường Nguyễn Trãi"
        )
        assertNotNull(result)
        assertEquals(DirectionArrow.RIGHT, result!!.arrow)
        assertEquals(150, result.distanceMeters)
        assertEquals("150m", result.distanceText)
        assertEquals("Nguyễn Trãi", result.street)
        assertEquals("→ 150m Nguyễn Trãi", result.toShortWatchText())
    }

    @Test
    fun parseVietnameseSlightLeftAndKmComma() {
        val result = MapsNotificationParser.parse(
            title = "1,2 km",
            text = "Chếch sang trái vào Đại lộ Võ Văn Kiệt"
        )
        assertNotNull(result)
        assertEquals(DirectionArrow.SLIGHT_LEFT, result!!.arrow)
        assertEquals(1200, result.distanceMeters)
        assertEquals("1.2km", result.distanceText)
        assertEquals("↖ 1.2km ĐL Võ Văn Kiệt", result.toShortWatchText())
    }

    @Test
    fun parseVietnameseUTurn() {
        val result = MapsNotificationParser.parse(
            title = "50 m",
            text = "Quay đầu tại Phố Lê Lợi"
        )
        assertNotNull(result)
        assertEquals(DirectionArrow.U_TURN, result!!.arrow)
        assertEquals(50, result.distanceMeters)
    }

    @Test
    fun parseEnglishNavigation() {
        val result = MapsNotificationParser.parse(
            title = "Slight right onto Main St",
            text = "250 m"
        )
        assertNotNull(result)
        assertEquals(DirectionArrow.SLIGHT_RIGHT, result!!.arrow)
        assertEquals(250, result.distanceMeters)
        assertEquals("Main St", result.street)
    }

    @Test
    fun ignoreNonNavigationMapsNotification() {
        val result = MapsNotificationParser.parse(
            title = "Google Maps",
            text = "Hãy đánh giá quán cà phê bạn vừa ghé"
        )
        assertNull(result)
    }

    @Test
    fun throttleRespectsCooldownAndDistanceThreshold() {
        var now = 1_000L
        val engine = NavThrottleEngine { now }

        val first = MapsNotificationParser.parse("500 m", "Đi thẳng trên Đường Lê Lợi")!!
        assertTrue(engine.shouldEmit(first, distanceThresholdMeters = 100, cooldownSeconds = 5))

        // Inside 5s cooldown: even direction change is blocked
        now += 3_000L
        val turnTooSoon = MapsNotificationParser.parse("400 m", "Rẽ trái vào Đường Pasteur")!!
        assertFalse(engine.shouldEmit(turnTooSoon, distanceThresholdMeters = 100, cooldownSeconds = 5))

        // Past 5s cooldown, small distance drop (50m < 100m), same direction & street -> blocked
        now += 3_000L // total +6s
        val smallDrop = MapsNotificationParser.parse("450 m", "Đi thẳng trên Đường Lê Lợi")!!
        assertFalse(engine.shouldEmit(smallDrop, distanceThresholdMeters = 100, cooldownSeconds = 5))

        // Past cooldown, distance dropped 120m >= 100m -> allowed
        now += 6_000L
        val bigDrop = MapsNotificationParser.parse("380 m", "Đi thẳng trên Đường Lê Lợi")!!
        assertTrue(engine.shouldEmit(bigDrop, distanceThresholdMeters = 100, cooldownSeconds = 5))

        // Past cooldown, direction changed -> allowed even if distance barely changed
        now += 6_000L
        val turnNow = MapsNotificationParser.parse("360 m", "Rẽ phải vào Đường Lê Lợi")!!
        assertTrue(engine.shouldEmit(turnNow, distanceThresholdMeters = 100, cooldownSeconds = 5))
    }

    @Test
    fun parseFromRemoteViewsExtraCandidatesWhenPrimaryGeneric() {
        val result = MapsNotificationParser.parse(
            title = "Google Maps",
            text = "Đang chỉ đường",
            subText = "12 phút · 4,5 km · 15:40",
            extraCandidates = listOf("300 m", "Quẹo phải vào Đường Cách Mạng Tháng 8")
        )
        assertNotNull(result)
        assertEquals(DirectionArrow.RIGHT, result!!.arrow)
        assertEquals(300, result.distanceMeters)
        assertEquals("300m", result.distanceText)
        assertTrue(result.street.contains("Cách Mạng Tháng 8"))
    }

    @Test
    fun ignoreEtaOnlySummaryWithoutManeuver() {
        val result = MapsNotificationParser.parse(
            title = "Google Maps",
            text = "15 phút (3,4 km) · 15:42"
        )
        assertNull(result)
    }

    @Test
    fun parseRoundaboutAndArrivedInVietnamese() {
        val roundabout = MapsNotificationParser.parse(
            title = "100m",
            text = "Đi vào vòng xoay ngã sáu Phù Đổng"
        )
        assertNotNull(roundabout)
        assertEquals(DirectionArrow.STRAIGHT, roundabout!!.arrow)
        assertEquals(100, roundabout.distanceMeters)

        val arrived = MapsNotificationParser.parse(
            title = "Đã đến nơi",
            text = "Điểm đến ở bên phải"
        )
        assertNotNull(arrived)
    }

    @Test
    fun unknownDirectionDoesNotFakeStraight() {
        val result = MapsNotificationParser.parse(
            title = "50 m",
            text = "Đường Nguyễn Trãi"
        )
        assertNotNull(result)
        assertEquals(DirectionArrow.UNKNOWN, result!!.arrow)
        assertEquals(50, result.distanceMeters)
        assertEquals("• 50m Nguyễn Trãi", result.toShortWatchText(useText = false))
        assertEquals("50m Nguyễn Trãi", result.toShortWatchText(useText = true))
        assertEquals("50m Nguyễn Trãi", result.toShortWatchText(useText = true, useEnglish = true))
    }

    @Test
    fun parseDirectionFromIconContentDescription() {
        val result = MapsNotificationParser.parse(
            title = "50 m",
            text = "Đường Nguyễn Trãi",
            extraCandidates = listOf("Rẽ phải")
        )
        assertNotNull(result)
        assertEquals(DirectionArrow.RIGHT, result!!.arrow)
        assertEquals("→ 50m Nguyễn Trãi", result.toShortWatchText())
    }

    @Test
    fun parseAdditionalVietnameseTurnPhrases() {
        val laneLeft = MapsNotificationParser.parse("200 m", "Đi vào làn trái")
        assertNotNull(laneLeft)
        assertEquals(DirectionArrow.LEFT, laneLeft!!.arrow)

        val branchRight = MapsNotificationParser.parse("80 m", "Nhánh phải hướng về Cầu Giấy")
        assertNotNull(branchRight)
        assertEquals(DirectionArrow.RIGHT, branchRight!!.arrow)

        val bearLeft = MapsNotificationParser.parse("120 m", "Lệch trái vào Phố Huế")
        assertNotNull(bearLeft)
        assertEquals(DirectionArrow.SLIGHT_LEFT, bearLeft!!.arrow)
    }

    @Test
    fun throttleEmitsWhenDistanceResetsUpward() {
        var now = 1_000L
        val engine = NavThrottleEngine { now }

        val atTurn = MapsNotificationParser.parse("0 m", "P. Đào Tấn")!!
        assertTrue(engine.shouldEmit(atTurn, distanceThresholdMeters = 100, cooldownSeconds = 5))

        now += 6_000L
        val nextTurn = MapsNotificationParser.parse("80 m", "P. Đào Tấn")!!
        assertTrue(engine.shouldEmit(nextTurn, distanceThresholdMeters = 100, cooldownSeconds = 5))
    }

    @Test
    fun classifyRightLeftStraightAndUTurnBitmaps() {
        val size = 32

        // Right-turn arrow: vertical stem on left (x=8..11, y=10..27), top bar right (x=8..25, y=8..12)
        val rightArrow = MapsArrowBitmapClassifier.classifyMask(size, size) { x, y ->
            (x in 8..11 && y in 10..27) ||
                (x in 8..24 && y in 9..12) ||
                (x in 20..26 && y in 6..15 && (x - 20) <= 6 - kotlin.math.abs(y - 10))
        }
        assertEquals(DirectionArrow.RIGHT, rightArrow)

        // Left-turn arrow: mirror of right-turn arrow
        val leftArrow = MapsArrowBitmapClassifier.classifyMask(size, size) { x, y ->
            val mx = size - 1 - x
            (mx in 8..11 && y in 10..27) ||
                (mx in 8..24 && y in 9..12) ||
                (mx in 20..26 && y in 6..15 && (mx - 20) <= 6 - kotlin.math.abs(y - 10))
        }
        assertEquals(DirectionArrow.LEFT, leftArrow)

        // Straight arrow: centered stem + symmetric arrowhead
        val straightArrow = MapsArrowBitmapClassifier.classifyMask(size, size) { x, y ->
            (x in 14..17 && y in 10..27) ||
                (y in 4..12 && kotlin.math.abs(x - 15.5) <= (y - 3) * 0.9)
        }
        assertEquals(DirectionArrow.STRAIGHT, straightArrow)

        // U-turn arrow: two separated stems + top arch
        val uTurnArrow = MapsArrowBitmapClassifier.classifyMask(size, size) { x, y ->
            (x in 8..11 && y in 8..25) ||
                (x in 20..23 && y in 8..26) ||
                (x in 8..23 && y in 6..9)
        }
        assertEquals(DirectionArrow.U_TURN, uTurnArrow)
    }

    @Test
    fun rightTurnWithLowArrowheadWingNotMisclassifiedAsUTurn() {
        val size = 32
        // Mimics the exact Google Maps rounded right-turn icon where the arrowhead's
        // bottom wing hangs down into the 55%..70% vertical band beside the left stem.
        val mapsRight = MapsArrowBitmapClassifier.classifyMask(size, size) { x, y ->
            (x in 4..7 && y in 12..27) || // left vertical stem
                (x in 6..24 && y in 9..13) || // top turn bar
                (x in 19..28 && y in 4..20 && (x - 19) <= 9 - kotlin.math.abs(y - 11)) // large right arrowhead
        }
        assertEquals(DirectionArrow.RIGHT, mapsRight)
    }

    @Test
    fun updateVersionComparisonWorks() {
        assertTrue(UpdateChecker.isNewerVersion("1.0.28", "1.0.27"))
        assertTrue(UpdateChecker.isNewerVersion("v1.1.0", "1.0.99"))
        assertFalse(UpdateChecker.isNewerVersion("1.0.27", "1.0.27"))
        assertFalse(UpdateChecker.isNewerVersion("1.0.26", "1.0.27"))
    }
}
