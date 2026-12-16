package com.sap.codelab.location

import com.sap.codelab.testMemo
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class GeographicCircleTest {
    @Test fun coordinatesAndRadiusKeepTheirPrecisionAndBoundaries() {
        assertTrue(MemoLocation(0.0, 0.0).isValid)
        assertTrue(MemoLocation(-90.0, 180.0).isValid)
        assertFalse(MemoLocation(Double.NaN, 0.0).isValid)
        assertFalse(MemoLocation(0.0, Double.POSITIVE_INFINITY).isValid)
        assertFalse(MemoLocation(90.001, 0.0).isValid)
        assertFalse(MemoLocation(0.0, -180.001).isValid)
        for (radius in listOf(10, 200, 1000)) assertTrue(testMemo().copy(radiusMeters = radius).isReminderEligible)
        for (radius in listOf(9, 1001)) assertFalse(testMemo().copy(radiusMeters = radius).isReminderEligible)
        assertFalse(testMemo().copy(reminderLatitude = null).isReminderEligible)
        assertFalse(testMemo().copy(isDone = true).isReminderEligible)
        assertFalse(testMemo().copy(notifiedAt = 123).isReminderEligible)
    }

    @Test fun circlesUseMetersIncludingAtDatelineAndNearPoles() {
        for (center in listOf(MemoLocation(0.0, 0.0), MemoLocation(52.52, 13.4),
            MemoLocation(0.0, 179.9999), MemoLocation(89.999, -179.999))) {
            for (radius in listOf(10, 200, 1000)) {
                val points = geographicCircle(center, radius)
                assertEquals(97, points.size)
                assertEquals(points.first(), points.last())
                for (point in points) {
                    val dLat = Math.toRadians(point.latitude - center.latitude)
                    val dLon = Math.toRadians(point.longitude - center.longitude)
                    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(center.latitude)) *
                        cos(Math.toRadians(point.latitude)) * sin(dLon / 2).pow(2)
                    val meters = 2 * EARTH_RADIUS_METERS * asin(sqrt(a.coerceIn(0.0, 1.0)))
                    assertEquals(radius.toDouble(), meters, 0.1)
                    assertTrue(point.latitude.isFinite() && point.longitude.isFinite())
                }
            }
        }
        val dateline = geographicCircle(MemoLocation(0.0, 179.9999), 1000)
        assertTrue(dateline.maxOf { it.longitude } - dateline.minOf { it.longitude } < 1)
    }
}
