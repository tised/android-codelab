package com.sap.codelab.location

import kotlin.math.*

internal const val EARTH_RADIUS_METERS = 6371008.8

internal fun geographicCircle(center: MemoLocation, radiusMeters: Int): List<MemoLocation> {
    require(center.isValid)
    require(radiusMeters in ReminderRadius.MIN..ReminderRadius.MAX)
    val latitude = Math.toRadians(center.latitude)
    val longitude = Math.toRadians(center.longitude)
    val distance = radiusMeters / EARTH_RADIUS_METERS
    val points = (0 until 96).map { index ->
        val bearing = 2 * PI * index / 96
        val lat = asin((sin(latitude) * cos(distance) +
            cos(latitude) * sin(distance) * cos(bearing)).coerceIn(-1.0, 1.0))
        val lon = longitude + atan2(
            sin(bearing) * sin(distance) * cos(latitude),
            cos(distance) - sin(latitude) * sin(lat)
        )
        // Keep longitudes near the center, rather than wrapping across the whole world at 180 degrees.
        MemoLocation(Math.toDegrees(lat), Math.toDegrees(lon))
    }
    return points + points.first()
}
