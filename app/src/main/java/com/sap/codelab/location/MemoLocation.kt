package com.sap.codelab.location

internal data class MemoLocation(val latitude: Double, val longitude: Double) {
    val isValid: Boolean
        get() = latitude.isFinite() && longitude.isFinite() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0
}

internal object ReminderRadius {
    const val MIN = 10
    const val MAX = 1000
    const val DEFAULT = 200
}
