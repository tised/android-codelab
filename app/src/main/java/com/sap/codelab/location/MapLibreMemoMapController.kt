package com.sap.codelab.location

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.TextView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.core.view.doOnLayout
import com.sap.codelab.R
import okhttp3.Cache
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import java.io.File
import kotlin.math.min

internal class MapLibreMemoMapController(
    private val container: FrameLayout,
    private val owner: LifecycleOwner,
    private val editable: Boolean,
    private val onLocationSelected: (MemoLocation) -> Unit = {},
    private val onInteraction: () -> Unit = {},
    private val onReady: () -> Unit = {},
    private val onError: () -> Unit
) : MemoMapController, DefaultLifecycleObserver {
    private lateinit var view: MapView
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var location: MemoLocation? = null
    private var radius = ReminderRadius.DEFAULT
    private var pendingCenter: MemoLocation? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(state: Bundle?) {
        val context = container.context
        MapLibre.getInstance(context.applicationContext)
        configureHttp(context.applicationContext)
        view = MapView(context)
        view.contentDescription = context.getString(R.string.map_accessibility_label)
        container.addView(view, FrameLayout.LayoutParams(-1, -1))
        val attribution = TextView(context).apply {
            setText(R.string.map_attribution)
            setTextColor(Color.BLACK)
            setBackgroundColor(0xDDFFFFFF.toInt())
            setPadding(8, 4, 8, 4)
            setOnClickListener {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright")))
            }
        }
        container.addView(attribution, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))
        view.onCreate(state?.getBundle("memo_map"))
        view.addOnDidFailLoadingMapListener { onError() }
        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) onInteraction()
            container.parent.requestDisallowInterceptTouchEvent(
                event.action != MotionEvent.ACTION_UP && event.action != MotionEvent.ACTION_CANCEL
            )
            false
        }
        view.getMapAsync { loadedMap ->
            map = loadedMap
            loadedMap.setPrefetchZoomDelta(0)
            loadedMap.uiSettings.isAttributionEnabled = false
            loadedMap.setStyle(Style.Builder().fromJson(STYLE)) { loadedStyle ->
                style = loadedStyle
                loadedStyle.addSource(GeoJsonSource("memo-circle", emptyFeatures()))
                loadedStyle.addSource(GeoJsonSource("memo-point", emptyFeatures()))
                loadedStyle.addLayer(FillLayer("memo-radius", "memo-circle").withProperties(
                    fillColor(Color.rgb(33, 100, 220)), fillOpacity(0.25f),
                    fillOutlineColor(Color.rgb(33, 100, 220))
                ))
                loadedStyle.addLayer(CircleLayer("memo-marker", "memo-point").withProperties(
                    circleRadius(7f), circleColor(Color.rgb(33, 100, 220)),
                    circleStrokeWidth(2f), circleStrokeColor(Color.WHITE)
                ))
                show(location, radius, fit = location != null)
                view.doOnLayout { if (style != null) onReady() }
            }
            if (state == null && location == null) {
                loadedMap.cameraPosition = CameraPosition.Builder().target(LatLng(0.0, 0.0)).zoom(1.0).build()
            }
            pendingCenter?.let { centerOn(it) }
            if (editable) loadedMap.addOnMapClickListener {
                onLocationSelected(MemoLocation(it.latitude, it.longitude))
                true
            }
        }
        owner.lifecycle.addObserver(this)
    }

    override fun centerOn(location: MemoLocation) {
        pendingCenter = location
        val loadedMap = map ?: return
        pendingCenter = null
        loadedMap.cameraPosition = CameraPosition.Builder()
            .target(LatLng(location.latitude.coerceIn(-MAX_MERCATOR_LATITUDE, MAX_MERCATOR_LATITUDE), location.longitude))
            .zoom(15.0).build()
    }

    override fun show(location: MemoLocation?, radiusMeters: Int, fit: Boolean) {
        this.location = location
        radius = radiusMeters
        val currentStyle = style ?: return
        val circle = if (location == null) emptyFeatures() else JSONObject()
            .put("type", "Feature")
            .put("geometry", JSONObject().put("type", "Polygon").put("coordinates",
                JSONArray().put(JSONArray().apply {
                    geographicCircle(location, radiusMeters).forEach {
                        put(JSONArray().put(longitudeNear(it.longitude, location.longitude))
                            .put(it.latitude.coerceIn(-MAX_MERCATOR_LATITUDE, MAX_MERCATOR_LATITUDE)))
                    }
                }))).toString()
        val point = if (location == null) emptyFeatures() else JSONObject()
            .put("type", "Feature").put("geometry", JSONObject().put("type", "Point")
                .put("coordinates", JSONArray().put(location.longitude)
                    .put(location.latitude.coerceIn(-MAX_MERCATOR_LATITUDE, MAX_MERCATOR_LATITUDE)))).toString()
        currentStyle.getSourceAs<GeoJsonSource>("memo-circle")?.setGeoJson(circle)
        currentStyle.getSourceAs<GeoJsonSource>("memo-point")?.setGeoJson(point)
        if (fit && location != null) view.doOnLayout {
            if (this.location != location || radius != radiusMeters) return@doOnLayout
            val points = geographicCircle(location, radiusMeters).map {
                LatLng(it.latitude.coerceIn(-MAX_MERCATOR_LATITUDE, MAX_MERCATOR_LATITUDE),
                    longitudeNear(it.longitude, location.longitude))
            }
            val bounds = LatLngBounds.Builder().includes(points).build()
            val padding = (min(view.width, view.height) * 0.1).toInt()
            map?.getCameraForLatLngBounds(bounds, intArrayOf(padding, padding, padding, padding),
                0.0, 0.0)?.let { camera -> map?.cameraPosition = camera }
        }
    }

    override fun onStart(owner: LifecycleOwner) = view.onStart()
    override fun onResume(owner: LifecycleOwner) = view.onResume()
    override fun onPause(owner: LifecycleOwner) = view.onPause()
    override fun onStop(owner: LifecycleOwner) = view.onStop()
    override fun onDestroy(owner: LifecycleOwner) {
        style = null
        map = null
        view.onDestroy()
        owner.lifecycle.removeObserver(this)
    }
    override fun onLowMemory() = view.onLowMemory()
    override fun onSaveInstanceState(state: Bundle) {
        state.putBundle("memo_map", Bundle().also(view::onSaveInstanceState))
    }

    companion object {
        private const val MAX_MERCATOR_LATITUDE = 85.051128

        private fun longitudeNear(longitude: Double, center: Double): Double =
            center + ((longitude - center + 540.0) % 360.0) - 180.0
        private var httpConfigured = false
        @Synchronized
        private fun configureHttp(context: android.content.Context) {
            if (httpConfigured) return
            HttpRequestUtil.setOkHttpClient(OkHttpClient.Builder()
                .cache(Cache(File(context.cacheDir, "osm-tiles"), 50L * 1024 * 1024))
                .addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder()
                        .header("User-Agent", "SAP-Codelab/1.0 (Android; com.sap.codelab)").build())
                }.build())
            httpConfigured = true
        }
        private fun emptyFeatures() = """{"type":"FeatureCollection","features":[]}"""
        private const val STYLE = """{
            "version":8,"sources":{"osm":{"type":"raster","tiles":[
            "https://tile.openstreetmap.org/{z}/{x}/{y}.png"],"tileSize":256,"maxzoom":19}},
            "layers":[{"id":"osm","type":"raster","source":"osm"}]
        }"""
    }
}
