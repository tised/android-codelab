package com.sap.codelab.view.create

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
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
import com.sap.codelab.repository.App
import com.sap.codelab.utils.extensions.applySystemInsets
import kotlinx.coroutines.launch

internal class CreateMemo : AppCompatActivity() {
    private lateinit var binding: ActivityCreateMemoBinding
    private lateinit var model: CreateMemoViewModel
    private lateinit var map: MemoMapController
    private lateinit var permissions: ReminderPermissionController
    private var permissionDialog: AlertDialog? = null
    private val app get() = application as App

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCreateMemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemInsets()
        setSupportActionBar(binding.toolbar)
        model = ViewModelProvider(this)[CreateMemoViewModel::class.java]
        permissions = ReminderPermissionController(this, app.capabilities, model::saveMemo, model::permissionsIncomplete)
        val content = binding.contentCreateMemo
        content.memoTitle.setText(model.title)
        content.memoDescription.setText(model.description)
        content.memoTitle.doAfterTextChanged { model.title = it.toString() }
        content.memoDescription.doAfterTextChanged { model.description = it.toString() }
        content.radiusSlider.value = model.radius.toFloat()
        content.radiusSlider.setLabelFormatter { getString(R.string.radius_meters, it.toInt()) }
        content.radiusSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                model.radius = value.toInt()
                renderLocation(fit = true)
            }
        }
        map = MapLibreMemoMapController(content.memoMap, this, editable = true,
            onLocationSelected = {
                model.location = it
                content.locationStatus.error = null
                renderLocation(fit = true)
            },
            onError = { Snackbar.make(binding.root, R.string.map_load_error, Snackbar.LENGTH_LONG).show() })
        map.onCreate(savedInstanceState)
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

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_create_memo, menu)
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
        content.locationStatus.error = if (model.location == null) getString(R.string.memo_location_required) else null
        if (model.isMemoValid()) model.requestSave(app.capabilities.missingReason() == null)
        return true
    }

    private fun renderLocation(fit: Boolean = false) {
        val content = binding.contentCreateMemo
        content.radiusLabel.text = getString(R.string.radius_meters, model.radius)
        content.locationStatus.text = model.location?.let {
            getString(R.string.location_coordinates, it.latitude, it.longitude)
        } ?: getString(R.string.memo_choose_location)
        map.show(model.location, model.radius, fit)
    }

    private fun showPermissionDialog() {
        if (permissionDialog?.isShowing == true) return
        permissionDialog = AlertDialog.Builder(this)
            .setTitle(R.string.reminder_inactive_title)
            .setMessage(getString(R.string.reminder_permission_explanation,
                getString(app.capabilities.missingReason() ?: R.string.reminders_registration_error)))
            .setNegativeButton(R.string.save_anyway) { _, _ -> model.saveMemo() }
            .setPositiveButton(R.string.fix_permissions) { _, _ ->
                model.awaitPermissions()
                permissions.fixNext()
            }.setOnCancelListener { model.cancelPermissionSave() }.show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        map.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onLowMemory() { super.onLowMemory(); if (::map.isInitialized) map.onLowMemory() }
    override fun onDestroy() { permissionDialog?.dismiss(); super.onDestroy() }
}
