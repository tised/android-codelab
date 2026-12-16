package com.sap.codelab.location

import android.os.Bundle

internal interface MemoMapController {
    fun onCreate(state: Bundle?)
    fun onSaveInstanceState(state: Bundle)
    fun onLowMemory()
    fun show(location: MemoLocation?, radiusMeters: Int, fit: Boolean = false)
    fun centerOn(location: MemoLocation)
}
