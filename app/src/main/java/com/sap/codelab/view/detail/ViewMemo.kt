package com.sap.codelab.view.detail

import android.os.Bundle
import android.view.View
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.sap.codelab.R
import com.sap.codelab.databinding.ActivityViewMemoBinding
import com.sap.codelab.location.MapLibreMemoMapController
import com.sap.codelab.location.MemoMapController
import com.sap.codelab.model.Memo
import com.sap.codelab.reminders.MAX_ACTIVE_REMINDERS
import com.sap.codelab.reminders.ReminderReconcileWorker
import com.sap.codelab.reminders.reminderCandidates
import com.sap.codelab.reminders.ReminderCapabilities
import com.sap.codelab.reminders.ReminderStatus
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.sap.codelab.utils.extensions.applySystemInsets
import com.sap.codelab.view.create.ReminderPermissionController
import kotlinx.coroutines.launch

internal const val BUNDLE_MEMO_ID = "memoId"

@AndroidEntryPoint
internal class ViewMemo : AppCompatActivity() {
    @Inject lateinit var capabilities: ReminderCapabilities
    @Inject lateinit var reminderStatus: ReminderStatus
    private lateinit var binding: ActivityViewMemoBinding
    private lateinit var model: ViewMemoViewModel
    private lateinit var map: MemoMapController
    private lateinit var permissions: ReminderPermissionController
    private var fitted = false
    private var current: Memo? = null
    private val memoId get() = intent.getLongExtra(BUNDLE_MEMO_ID, -1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityViewMemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemInsets()
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        model = ViewModelProvider(this)[ViewMemoViewModel::class.java]
        permissions = ReminderPermissionController(this, capabilities,
            onReady = { ReminderReconcileWorker.enqueue(this); renderStatus() },
            onIncomplete = { renderStatus() })
        val content = binding.contentCreateMemo
        content.memoTitle.isEnabled = false
        content.memoDescription.isEnabled = false
        content.radiusSlider.visibility = View.GONE
        content.fixReminder.setOnClickListener { permissions.fixNext() }
        map = MapLibreMemoMapController(content.memoMap, this, editable = false,
            onError = { Snackbar.make(binding.root, R.string.map_load_error, Snackbar.LENGTH_LONG).show() })
        map.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    model.memos.collect { memos ->
                        if (memos == null) return@collect
                        val memo = memos.find { it.id == memoId }
                        if (memo == null) {
                            if (model.deleteState.value == DeleteState.IDLE ||
                                model.deleteState.value == DeleteState.ERROR) {
                                Toast.makeText(this@ViewMemo, R.string.memo_missing, Toast.LENGTH_LONG).show()
                            }
                            finish()
                        } else render(memo)
                    }
                }
                launch { reminderStatus.flow.collect { renderStatus() } }
                launch { model.loadError.collect {
                    if (it) Snackbar.make(binding.root, R.string.memo_load_error, Snackbar.LENGTH_LONG).show()
                } }
                launch { model.deleteState.collect {
                    invalidateOptionsMenu()
                    when (it) {
                        DeleteState.DELETED -> { setResult(RESULT_OK); finish() }
                        DeleteState.ERROR -> Snackbar.make(binding.root, R.string.memo_delete_error, Snackbar.LENGTH_LONG).show()
                        else -> Unit
                    }
                } }
            }

        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_view_memo, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_delete)?.isEnabled = current != null &&
            model.deleteState.value !in setOf(DeleteState.DELETING, DeleteState.DELETED)
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != R.id.action_delete) return super.onOptionsItemSelected(item)
        AlertDialog.Builder(this).setTitle(R.string.delete_memo)
            .setMessage(R.string.delete_memo_confirmation)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.delete_memo) { _, _ -> model.delete(memoId) }.show()
        return true
    }

    override fun onResume() {
        super.onResume()
        ReminderReconcileWorker.enqueue(this)
        renderStatus()
    }

    private fun render(memo: Memo) {
        current = memo
        invalidateOptionsMenu()
        val content = binding.contentCreateMemo
        content.memoTitle.setText(memo.title)
        content.memoDescription.setText(memo.description)
        content.locationStatus.text = memo.location?.let {
            getString(R.string.location_coordinates, it.latitude, it.longitude)
        } ?: getString(R.string.reminder_no_location)
        content.memoMap.visibility = if (memo.location == null) View.GONE else View.VISIBLE
        content.memoMapFrame.visibility = if (memo.location == null) View.GONE else View.VISIBLE
        content.radiusLabel.text = getString(R.string.radius_meters, memo.radiusMeters)
        map.show(memo.location, memo.radiusMeters, fit = !fitted)
        fitted = true
        renderStatus()
    }

    private fun renderStatus() {
        val memo = current ?: return
        val missing = capabilities.missingReason()
        val candidates = reminderCandidates(model.memos.value.orEmpty())
        val message = when {
            memo.isDone -> R.string.reminder_completed
            memo.location == null -> R.string.reminder_no_location
            missing != null -> missing
            candidates.indexOfFirst { it.id == memo.id } >= MAX_ACTIVE_REMINDERS -> R.string.reminder_pending
            reminderStatus.flow.value != null -> requireNotNull(reminderStatus.flow.value)
            else -> R.string.reminder_ready
        }
        binding.contentCreateMemo.reminderStatus.setText(message)
        binding.contentCreateMemo.fixReminder.visibility =
            if (memo.isReminderEligible && missing != null) View.VISIBLE else View.GONE
    }

    override fun onSaveInstanceState(outState: Bundle) {
        map.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }
    override fun onLowMemory() { super.onLowMemory(); if (::map.isInitialized) map.onLowMemory() }
}
