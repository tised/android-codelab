package com.sap.codelab.view

import android.content.Intent
import android.os.SystemClock
import android.widget.FrameLayout
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sap.codelab.R
import com.sap.codelab.location.MemoLocation
import com.sap.codelab.location.geographicCircle
import com.sap.codelab.model.Memo
import com.sap.codelab.repository.App
import com.sap.codelab.repository.Repository
import com.sap.codelab.view.create.CreateMemo
import com.sap.codelab.view.create.CreateMemoViewModel
import com.sap.codelab.view.detail.BUNDLE_MEMO_ID
import com.sap.codelab.view.detail.ViewMemo
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import kotlin.math.abs
import kotlin.math.min

@RunWith(AndroidJUnit4::class)
class CircleFitMapTest {
    @Test fun createFitsTenMeterCircle() = assertCreateFits(MemoLocation(52.52, 13.4), 10)

    @Test fun createFitsCircleAcrossAntimeridian() = assertCreateFits(MemoLocation(0.0, 179.9999), 200)

    @Test fun createFitsCircleAtHighLatitude() = assertCreateFits(MemoLocation(80.0, -30.0), 1000)

    private fun assertCreateFits(location: MemoLocation, radius: Int) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App
        assumeTrue("Requires precise location permission", app.capabilities.hasPreciseLocation())
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            scenario.onActivity {
                ViewModelProvider(it)[CreateMemoViewModel::class.java].apply {
                    this.location = location
                    this.radius = radius
                }
            }
            scenario.recreate()
            assertFits(scenario, location, radius)
        }
    }

    @Test fun detailFitsSavedCircle() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val location = MemoLocation(52.52, 13.4)
        val id = Repository.saveMemo(Memo(0, "Fit test", "Circle", 0,
            location.latitude, location.longitude, radiusMeters = 1000))
        try {
            ActivityScenario.launch<ViewMemo>(
                Intent(context, ViewMemo::class.java).putExtra(BUNDLE_MEMO_ID, id)
            ).use { assertFits(it, location, 1000) }
        } finally {
            Repository.delete(id)
        }
    }

    private fun <T : androidx.appcompat.app.AppCompatActivity> assertFits(
        scenario: ActivityScenario<T>, location: MemoLocation, radius: Int
    ) {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        var result = "map not ready"
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity { activity ->
                val container = activity.findViewById<FrameLayout>(R.id.memo_map)
                val view = container.getChildAt(0) as? MapView ?: return@onActivity
                view.getMapAsync { map ->
                    val target = map.cameraPosition.target
                    if (target == null || abs(target.latitude - location.latitude) > 0.1 ||
                        abs(((target.longitude - location.longitude + 540) % 360) - 180) > 0.1 ||
                        view.width <= 0 || view.height <= 0) return@getMapAsync
                    val points = geographicCircle(location, radius).map {
                        val longitude = location.longitude +
                            ((it.longitude - location.longitude + 540) % 360) - 180
                        map.projection.toScreenLocation(LatLng(it.latitude.coerceIn(-85.051128, 85.051128), longitude))
                    }
                    val left = points.minOf { it.x }
                    val right = points.maxOf { it.x }
                    val top = points.minOf { it.y }
                    val bottom = points.maxOf { it.y }
                    val padding = min(view.width, view.height) * 0.1f
                    result = "circle=[$left,$top,$right,$bottom] view=${view.width}x${view.height} padding=$padding"
                    if (left >= padding - 2 && top >= padding - 2 &&
                        right <= view.width - padding + 2 && bottom <= view.height - padding + 2 &&
                        maxOf(right - left, bottom - top) >= min(view.width, view.height) * 0.5f) {
                        result = "fits"
                    }
                }
            }
            if (result == "fits") return
            SystemClock.sleep(100)
        }
        fail("Circle did not fit for $location radius $radius: $result")
    }
}
