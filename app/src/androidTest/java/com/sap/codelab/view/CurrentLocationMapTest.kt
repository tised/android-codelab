package com.sap.codelab.view

import android.os.SystemClock
import android.widget.FrameLayout
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sap.codelab.R
import com.sap.codelab.location.PlayServicesCurrentLocationProvider
import com.sap.codelab.repository.App
import com.sap.codelab.view.create.CreateMemo
import com.sap.codelab.view.create.CreateMemoViewModel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.maps.MapView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class CurrentLocationMapTest {
    @Test fun createCentersOnCurrentLocationWithoutSelectingAMemoPoint() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as App
        assumeTrue("Requires precise location permission", app.capabilities.hasPreciseLocation())
        val deviceLocation = runBlocking {
            withTimeoutOrNull(15_000) {
                PlayServicesCurrentLocationProvider(context).getCurrentLocation()
            }
        }
        assumeTrue("Requires an available device location", deviceLocation != null)
        val expected = requireNotNull(deviceLocation)
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            val map = AtomicReference<org.maplibre.android.maps.MapLibreMap>()
            val ready = CountDownLatch(1)
            scenario.onActivity { activity ->
                val container = activity.findViewById<FrameLayout>(R.id.memo_map)
                val mapView = container.getChildAt(0) as MapView
                mapView.getMapAsync { map.set(it); ready.countDown() }
            }
            assertTrue("Map did not become ready", ready.await(15, TimeUnit.SECONDS))
            val deadline = SystemClock.elapsedRealtime() + 15_000
            var centered = false
            while (!centered && SystemClock.elapsedRealtime() < deadline) {
                scenario.onActivity { activity ->
                    val camera = map.get().cameraPosition
                    val target = camera.target
                    centered = target != null &&
                        kotlin.math.abs(target.latitude - expected.latitude) < 0.01 &&
                        kotlin.math.abs(target.longitude - expected.longitude) < 0.01 &&
                        camera.zoom >= 14.0
                    assertNull(ViewModelProvider(activity)[CreateMemoViewModel::class.java].location)
                }
                if (!centered) SystemClock.sleep(100)
            }
            assertTrue("Map did not center near the device location", centered)
        }
    }
}
