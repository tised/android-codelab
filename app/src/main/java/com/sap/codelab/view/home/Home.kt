package com.sap.codelab.view.home

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import android.view.Menu
import android.view.MenuItem
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.sap.codelab.R
import com.sap.codelab.utils.extensions.applySystemInsets
import com.sap.codelab.reminders.MAX_ACTIVE_REMINDERS
import com.sap.codelab.reminders.ReminderPreferences
import com.sap.codelab.reminders.ReminderReconcileWorker
import com.sap.codelab.reminders.reminderCandidates
import com.sap.codelab.repository.App
import com.sap.codelab.view.create.ReminderPermissionController
import com.sap.codelab.databinding.ActivityHomeBinding
import com.sap.codelab.model.Memo
import com.sap.codelab.view.create.CreateMemo
import com.sap.codelab.view.detail.BUNDLE_MEMO_ID
import com.sap.codelab.view.detail.ViewMemo
import kotlinx.coroutines.launch

/**
 * The main activity of the app. Shows a list of recorded memos and lets the user add new memos.
 */
internal class Home : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private lateinit var model: HomeViewModel
    private lateinit var menuItemShowAll: MenuItem
    private lateinit var menuItemShowOpen: MenuItem
    private var capacityWarningShown = false
    private var shownReminderProblem: Int? = null
    private lateinit var warnings: ReminderPreferences
    private lateinit var permissions: ReminderPermissionController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemInsets()
        setSupportActionBar(binding.toolbar)
        model = ViewModelProvider(this)[HomeViewModel::class.java]
        warnings = ReminderPreferences(this)
        capacityWarningShown = savedInstanceState?.getBoolean("capacityWarningShown") ?: false
        val app = application as App
        permissions = ReminderPermissionController(this, app.capabilities,
            onReady = { ReminderReconcileWorker.enqueue(this) },
            onIncomplete = {
                app.capabilities.missingReason()?.let {
                    Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show()
                }
            })

        // Setup the adapter and the recycler view
        setupRecyclerView(initializeAdapter())

        binding.fab.setOnClickListener {
            // Handles clicks on the FAB button > creates a new Memo
            startActivity(Intent(this@Home, CreateMemo::class.java))
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    model.allMemos.collect {
                        val pending = (reminderCandidates(it).size - MAX_ACTIVE_REMINDERS).coerceAtLeast(0)
                        if (pending == 0) capacityWarningShown = false
                        else if (!capacityWarningShown && !warnings.capacityWarningSuppressed) {
                            capacityWarningShown = true
                            Snackbar.make(binding.root, getString(R.string.reminder_capacity_warning, pending),
                                Snackbar.LENGTH_INDEFINITE)
                                .setAction(R.string.dont_show_again) { warnings.suppressCapacityWarning() }.show()
                        }
                    }
                }
                launch { model.error.collect {
                    if (it) {
                        Snackbar.make(binding.root, R.string.memo_update_error, Snackbar.LENGTH_LONG).show()
                        model.error.value = false
                    }
                } }
                launch { app.reminderStatus.collect { problem ->
                    if (problem != null && problem != shownReminderProblem) {
                        Snackbar.make(binding.root, problem, Snackbar.LENGTH_LONG)
                            .setAction(R.string.fix_permissions) { permissions.fixNext() }.show()
                    }
                    shownReminderProblem = problem
                } }
            }
        }
    }

    /**
     * Initializes the adapter and sets the needed callbacks.
     */
    private fun initializeAdapter() : MemoAdapter {
        val adapter = MemoAdapter(mutableListOf(), { view ->
            // Implementation for when the user selects a row to show the detail view
            showMemo((view.tag as Memo).id)
        }, { checkbox, isChecked ->
            // Implementation for when the user marks a memo as completed
            model.updateMemo(checkbox.tag as Memo, isChecked)
        })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.memos.collect { memos ->
                    adapter.setItems(memos)
                }
            }
        }
        return adapter
    }

    /**
     * Opens the Memo detail view for the given memoId.
     *
     * @param memoId    - the id of the memo to be shown.
     */
    private fun showMemo(memoId: Long) {
        val intent = Intent(this@Home, ViewMemo::class.java)
        intent.putExtra(BUNDLE_MEMO_ID, memoId)
        startActivity(intent)
    }

    override fun onResume() {
        super.onResume()
        ReminderReconcileWorker.enqueue(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("capacityWarningShown", capacityWarningShown)
        super.onSaveInstanceState(outState)
    }

    /**
     * Initializes the recycler view to display the list of memos.
     */
    private fun setupRecyclerView(adapter: MemoAdapter) {
        binding.contentHome.recyclerView.apply {
            layoutManager = LinearLayoutManager(this@Home, LinearLayoutManager.VERTICAL, false)
            this.adapter = adapter
            addItemDecoration(DividerItemDecoration(this@Home, (layoutManager as LinearLayoutManager).orientation))
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_home, menu)
        menuItemShowAll = menu.findItem(R.id.action_show_all)
        menuItemShowOpen = menu.findItem(R.id.action_show_open)
        return true
    }

    /**
     * Handles actionbar interactions.
     */
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_show_all -> {
                model.loadAllMemos()
                //Switch available menu options
                menuItemShowAll.isVisible = false
                menuItemShowOpen.isVisible = true
                true
            }
            R.id.action_show_open -> {
                model.loadOpenMemos()
                //Switch available menu options
                menuItemShowOpen.isVisible = false
                menuItemShowAll.isVisible = true
                true
            }

            else -> super.onOptionsItemSelected(item)
        }
    }
}
