package com.sap.codelab.view.create

import android.content.Context
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.util.Log
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.sap.codelab.R
import com.sap.codelab.databinding.ActivityCreateMemoBinding
import com.sap.codelab.location.MapLibreMemoMapController
import com.sap.codelab.location.MemoMapController
import com.sap.codelab.location.CurrentLocationProvider
import com.sap.codelab.reminders.ReminderCapabilities
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import javax.inject.Provider
import com.sap.codelab.utils.extensions.applySystemInsets
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull

internal fun permissionDialogMessage(
    context: Context,
    reason: Int?,
    notificationMissing: Boolean,
    notificationPermissionMissing: Boolean = false
): String {
    if (reason == R.string.reminders_notification_permission) {
        return context.getString(R.string.notification_permission_explanation)
    }
    val message = context.getString(R.string.reminder_permission_explanation,
        context.getString(reason ?: R.string.reminders_registration_error))
    return if (notificationPermissionMissing && reason == R.string.reminders_background_permission) {
        context.getString(R.string.reminder_notification_first_warning, message)
    } else if (notificationMissing) context.getString(R.string.reminder_additional_notification_warning, message)
    else message
}

@AndroidEntryPoint
internal class CreateMemo : AppCompatActivity() {
    @Inject lateinit var capabilities: ReminderCapabilities
    @Inject lateinit var currentLocationProvider: Provider<CurrentLocationProvider>
    private lateinit var binding: ActivityCreateMemoBinding
    private lateinit var model: CreateMemoViewModel
    private var map: MemoMapController? = null
    private lateinit var permissions: ReminderPermissionController
    private var permissionDialog: AlertDialog? = null
    private var discardDialog: AlertDialog? = null
    private var mapState: Bundle? = null
    private var initialCenterAttempted = false
    private var locationRequest: Job? = null
    private var recenterRequest: Job? = null
    private var mapReady = false
    private var initialLocationPending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCreateMemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemInsets()
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        model = ViewModelProvider(this)[CreateMemoViewModel::class.java]
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (model.saveState.value) {
                    SaveState.SAVING -> Snackbar.make(binding.root, R.string.memo_saving, Snackbar.LENGTH_SHORT).show()
                    SaveState.SAVED -> { setResult(RESULT_OK); finish() }
                    else -> if (model.hasPendingData()) showDiscardDialog() else finish()
                }
            }
        })
        if (savedInstanceState?.getBoolean("discard_dialog_showing") == true &&
            model.saveState.value !in setOf(SaveState.SAVING, SaveState.SAVED) && model.hasPendingData()) {
            showDiscardDialog()
        }
        mapState = savedInstanceState
        initialCenterAttempted = savedInstanceState?.getBoolean("initial_center_attempted") ?: false
        permissions = ReminderPermissionController(this, capabilities, model::saveMemo, model::permissionsIncomplete,
            onForegroundLocationResult = { updateMapPermission() }, savedState = savedInstanceState)
        val content = binding.contentCreateMemo
        content.memoTitle.setText(model.title)
        content.memoDescription.setText(model.description)
        content.memoTitle.doAfterTextChanged { model.title = it.toString() }
        content.memoDescription.doAfterTextChanged { model.description = it.toString() }
        content.recenterCurrentLocation.setOnClickListener { recenterOnCurrentLocation() }
        content.radiusSlider.value = model.radius.toFloat()
        content.radiusSlider.setLabelFormatter { getString(R.string.radius_meters, it.toInt()) }
        content.radiusSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                model.radius = value.toInt()
                renderLocation(fit = true)
            }
        }
        content.fixMapPermission.setOnClickListener { permissions.fixForegroundLocation() }
        updateMapPermission()
        renderLocation()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.saveState.collect { state ->
                    invalidateOptionsMenu()
                    val saving = state == SaveState.SAVING || state == SaveState.SAVED
                    content.memoTitle.isEnabled = !saving
                    content.memoDescription.isEnabled = !saving
                    content.radiusSlider.isEnabled = !saving
                    when (state) {
                        SaveState.NEEDS_PERMISSIONS -> showPermissionDialog()
                        SaveState.SAVED -> { setResult(RESULT_OK); finish() }
                        SaveState.ERROR -> Snackbar.make(binding.root, R.string.memo_save_error, Snackbar.LENGTH_LONG).show()
                        else -> Unit
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized && ::permissions.isInitialized) updateMapPermission()
    }

    private fun updateMapPermission() {
        val content = binding.contentCreateMemo
        val granted = capabilities.hasPreciseLocation()
        val shouldLocate = granted && !initialCenterAttempted && model.location == null
        content.recenterCurrentLocation.visibility = if (granted) View.VISIBLE else View.GONE
        if (shouldLocate) initialLocationPending = true
        content.memoMapFrame.visibility = if (granted) View.VISIBLE else View.GONE
        content.mapPermissionMessage.visibility = if (granted) View.GONE else View.VISIBLE
        content.fixMapPermission.visibility = if (granted) View.GONE else View.VISIBLE
        content.locationStatus.visibility = if (granted) View.VISIBLE else View.GONE
        content.radiusLabel.visibility = if (granted) View.VISIBLE else View.GONE
        content.radiusSlider.visibility = if (granted) View.VISIBLE else View.GONE
        if (!granted) {
            if (locationRequest?.isActive == true) initialCenterAttempted = false
            locationRequest?.cancel()
            recenterRequest?.cancel()
            initialLocationPending = false
            updateMapLoading()
            return
        }
        updateMapLoading()
        if (map == null) {
            map = MapLibreMemoMapController(content.memoMap, this, editable = true,
                onLocationSelected = {
                    locationRequest?.cancel()
                    initialCenterAttempted = true
                    model.location = it
                    renderLocation(fit = true)
                },
                onInteraction = {
                    locationRequest?.cancel()
                    recenterRequest?.cancel()
                    initialCenterAttempted = true
                },
                onReady = {
                    mapReady = true
                    updateMapLoading()
                },
                onError = {
                    mapReady = true
                    updateMapLoading()
                    Snackbar.make(binding.root, R.string.map_load_error, Snackbar.LENGTH_LONG).show()
                })
            map?.onCreate(mapState)
            mapState = null
            renderLocation()
        }
        if (shouldLocate) {
            initialCenterAttempted = true
            locationRequest = lifecycleScope.launch {
                val location = try {
                    withTimeoutOrNull(10_000) {
                        currentLocationProvider.get().getCurrentLocation()
                    }
                } catch (failure: SecurityException) {
                    Log.w("CreateMemo", "Location permission changed while locating", failure)
                    updateMapPermission()
                    null
                }
                if (!capabilities.hasPreciseLocation() || model.location != null) return@launch
                if (location == null) {
                    content.locationStatus.setText(R.string.current_location_unavailable)
                } else {
                    map?.centerOn(location)
                }
                initialLocationPending = false
                updateMapLoading()
            }
        }
    }

    private fun recenterOnCurrentLocation() {
        if (recenterRequest?.isActive == true) return
        if (!capabilities.hasPreciseLocation()) {
            updateMapPermission()
            return
        }
        locationRequest?.cancel()
        initialCenterAttempted = true
        val button = binding.contentCreateMemo.recenterCurrentLocation
        button.isEnabled = false
        recenterRequest = lifecycleScope.launch {
            try {
                val provider = currentLocationProvider.get()
                val lastKnownLocation = try {
                    withTimeoutOrNull(500) {
                        provider.getLastKnownLocation()
                    }
                } catch (failure: SecurityException) {
                    Log.w("CreateMemo", "Location permission changed while getting last known location", failure)
                    updateMapPermission()
                    null
                }
                if (!capabilities.hasPreciseLocation()) {
                    updateMapPermission()
                    return@launch
                }
                lastKnownLocation?.let { map?.centerOn(it) }
                val location = try {
                    withTimeoutOrNull(10_000) {
                        provider.getCurrentLocation()
                    }
                } catch (failure: SecurityException) {
                    Log.w("CreateMemo", "Location permission changed while recentering", failure)
                    updateMapPermission()
                    null
                }
                if (!capabilities.hasPreciseLocation()) {
                    updateMapPermission()
                    return@launch
                }
                if (location == null) {
                    if (lastKnownLocation == null) {
                        Snackbar.make(binding.root, R.string.current_location_unavailable, Snackbar.LENGTH_LONG).show()
                    }
                } else if (location != lastKnownLocation) {
                    map?.centerOn(location)
                }
            } finally {
                button.isEnabled = capabilities.hasPreciseLocation()
            }
        }
    }

    private fun updateMapLoading() {
        val content = binding.contentCreateMemo
        val granted = capabilities.hasPreciseLocation()
        val loading = granted && (!mapReady || initialLocationPending)
        content.memoMap.visibility = when {
            !granted -> View.GONE
            loading -> View.INVISIBLE
            else -> View.VISIBLE
        }
        content.mapLoading.visibility = if (loading) View.VISIBLE else View.GONE
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_create_memo, menu)
        return true
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_save)?.isEnabled = model.saveState.value in
            setOf(SaveState.IDLE, SaveState.ERROR)
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != R.id.action_save) return super.onOptionsItemSelected(item)
        val content = binding.contentCreateMemo
        content.memoTitleContainer.error = if (model.title.isBlank()) getString(R.string.memo_title_empty_error) else null
        content.memoDescriptionContainer.error = if (model.description.isBlank()) getString(R.string.memo_text_empty_error) else null
        if (model.location == null) {
            val message = if (capabilities.hasPreciseLocation()) R.string.memo_location_required
                else R.string.map_location_permission_required
            Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
        }
        if (model.isMemoValid()) model.requestSave(capabilities.missingReason() == null)
        return true
    }

    private fun renderLocation(fit: Boolean = false) {
        val content = binding.contentCreateMemo
        content.radiusLabel.text = getString(R.string.radius_meters, model.radius)
        content.locationStatus.text = model.location?.let {
            getString(R.string.location_coordinates, it.latitude, it.longitude)
        } ?: getString(R.string.memo_choose_location)
        map?.show(model.location, model.radius, fit)
    }

    private fun showPermissionDialog() {
        if (permissionDialog?.isShowing == true) return
        permissionDialog = AlertDialog.Builder(this)
            .setTitle(R.string.reminder_inactive_title)
            .setMessage(permissionDialogMessage(this, capabilities.missingReason(),
                capabilities.notificationPermissionMissing(),
                android.os.Build.VERSION.SDK_INT >= 33 &&
                    !capabilities.granted(android.Manifest.permission.POST_NOTIFICATIONS)))
            .setNegativeButton(R.string.save_anyway) { _, _ -> model.saveMemo() }
            .setPositiveButton(R.string.fix_permissions) { _, _ ->
                model.awaitPermissions()
                permissions.fixNext()
            }.setOnCancelListener { model.cancelPermissionSave() }.show()
    }

    private fun showDiscardDialog() {
        if (discardDialog?.isShowing == true) return
        discardDialog = AlertDialog.Builder(this)
            .setTitle(R.string.discard_memo_title)
            .setMessage(R.string.discard_memo_confirmation)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.discard_memo_action) { _, _ ->
                if (model.saveState.value != SaveState.SAVING) finish()
            }.show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        map?.onSaveInstanceState(outState)
        permissions.onSaveInstanceState(outState)
        outState.putBoolean("discard_dialog_showing", discardDialog?.isShowing == true)
        outState.putBoolean("initial_center_attempted", initialCenterAttempted && locationRequest?.isActive != true)
        super.onSaveInstanceState(outState)
    }

    override fun onLowMemory() { super.onLowMemory(); map?.onLowMemory() }
    override fun onDestroy() { discardDialog?.dismiss(); permissionDialog?.dismiss(); super.onDestroy() }
}
