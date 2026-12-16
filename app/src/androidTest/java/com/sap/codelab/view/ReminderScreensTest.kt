package com.sap.codelab.view

import android.view.View
import android.widget.TextView
import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.sap.codelab.R
import com.sap.codelab.location.MemoLocation
import com.sap.codelab.model.Memo
import com.sap.codelab.repository.App
import com.sap.codelab.repository.Repository
import com.sap.codelab.view.detail.ViewMemo
import com.sap.codelab.view.detail.BUNDLE_MEMO_ID
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assume.assumeTrue
import com.sap.codelab.view.create.CreateMemo
import com.sap.codelab.view.create.CreateMemoViewModel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderScreensTest {
    @Test fun createRestoresDraftLocationAndRadiusAfterRecreation() {
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            onView(withId(R.id.memo_title)).perform(replaceText("Restored title"))
            onView(withId(R.id.memo_description)).perform(replaceText("Restored note"))
            scenario.onActivity { activity ->
                val model = ViewModelProvider(activity)[CreateMemoViewModel::class.java]
                model.location = MemoLocation(52.520008, 13.404954)
                model.radius = 1000
            }
            scenario.recreate()
            onView(withId(R.id.memo_title)).check(matches(withText("Restored title")))
            onView(withId(R.id.memo_description)).check(matches(withText("Restored note")))
            scenario.onActivity { activity ->
                val model = ViewModelProvider(activity)[CreateMemoViewModel::class.java]
                assertEquals(MemoLocation(52.520008, 13.404954), model.location)
                assertEquals(1000f, activity.findViewById<Slider>(R.id.radius_slider).value, 0f)
                assertEquals(activity.getString(R.string.radius_meters, 1000),
                    activity.findViewById<TextView>(R.id.radius_label).text.toString())
                val permitted = (activity.application as App).capabilities.hasPreciseLocation()
                assertEquals(if (permitted) View.VISIBLE else View.GONE,
                    activity.findViewById<View>(R.id.memo_map).visibility)
            }
        }
    }

    @Test fun missingLocationPermissionReplacesCreateMapWithExplanation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as App
        assumeTrue("Requires denied precise location", !app.capabilities.hasPreciseLocation())
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(View.GONE, activity.findViewById<View>(R.id.memo_map).visibility)
                assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.map_permission_message).visibility)
                assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.fix_map_permission).visibility)
            }
        }
    }

    @Test fun notificationPermissionExplanationIsShownOnSave() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as App
        assumeTrue("Requires blocked notifications", app.capabilities.notificationPermissionMissing())
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            onView(withId(R.id.memo_title)).perform(replaceText("Notification warning"))
            onView(withId(R.id.memo_description)).perform(replaceText("Body"))
            scenario.onActivity {
                ViewModelProvider(it)[CreateMemoViewModel::class.java].location = MemoLocation(52.52, 13.4)
            }
            onView(withId(R.id.action_save)).perform(click())
            onView(withText(R.string.notification_permission_explanation)).check(matches(isDisplayed()))
            onView(withText(R.string.save_anyway)).check(matches(isDisplayed()))
            onView(withText(R.string.fix_permissions)).check(matches(isDisplayed()))
        }
    }

    @Test fun saveWithoutLocationShowsValidationAndKeepsTheForm() {
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            onView(withId(R.id.memo_title)).perform(replaceText("No location"))
            onView(withId(R.id.memo_description)).perform(replaceText("Still not a reminder"))
            onView(withId(R.id.action_save)).perform(click())
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<TextView>(R.id.location_status).error)
                assertFalse(activity.isFinishing)
                assertEquals("No location",
                    activity.findViewById<TextInputEditText>(R.id.memo_title).text.toString())
            }
        }

    }

    @Test fun saveAnywayPersistsAnInactiveMemoAndFinishesAfterCommit() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val app = context.applicationContext as App
            assumeTrue("Requires at least one unavailable reminder capability", app.capabilities.missingReason() != null)
            val title = "save-anyway-${UUID.randomUUID()}"
            try {
                ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
                    onView(withId(R.id.memo_title)).perform(replaceText(title))
                    onView(withId(R.id.memo_description)).perform(replaceText("Saved without permissions"))
                    scenario.onActivity {
                        ViewModelProvider(it)[CreateMemoViewModel::class.java].location = MemoLocation(52.52, 13.4)
                    }
                    onView(withId(R.id.action_save)).perform(click())
                    onView(withText(R.string.save_anyway)).perform(click())
                    waitFor { Repository.getAll().any { it.title == title } }
                    val saved = Repository.getAll().single { it.title == title }
                    assertNull(saved.notifiedAt)
                    assertFalse(saved.isDone)
                    assertEquals(52.52, requireNotNull(saved.reminderLatitude), 0.0)
                }
            } finally {
                Repository.getAll().filter { it.title == title }.forEach { Repository.delete(it.id) }
            }
        }

        @Test fun detailIsReadOnlyAndDeletionRequiresConfirmation() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val id = Repository.saveMemo(Memo(0, "Delete test", "Read only note", 0, 52.52, 13.4, radiusMeters = 1000))
            try {
                ActivityScenario.launch<ViewMemo>(
                    Intent(context, ViewMemo::class.java).putExtra(BUNDLE_MEMO_ID, id)
                ).use { scenario ->
                    waitFor {
                        var loaded = false
                        scenario.onActivity {
                            loaded = it.findViewById<TextInputEditText>(R.id.memo_title).text.toString() == "Delete test"
                        }
                        loaded
                    }
                    scenario.onActivity {
                        assertFalse(it.findViewById<TextInputEditText>(R.id.memo_title).isEnabled)
                        assertFalse(it.findViewById<TextInputEditText>(R.id.memo_description).isEnabled)
                        assertEquals(View.GONE, it.findViewById<Slider>(R.id.radius_slider).visibility)
                        assertEquals(it.getString(R.string.radius_meters, 1000),
                            it.findViewById<TextView>(R.id.radius_label).text.toString())
                    }
                    openActionBarOverflowOrOptionsMenu(context)
                    onView(withText(R.string.delete_memo)).perform(click())
                    onView(withText(android.R.string.cancel)).perform(click())
                    assertNotNull(Repository.getMemoById(id))
                    openActionBarOverflowOrOptionsMenu(context)
                    onView(withText(R.string.delete_memo)).perform(click())
                    onView(withId(android.R.id.button1)).perform(click())
                    waitFor { Repository.getMemoById(id) == null }
                }
            } finally {
                Repository.delete(id)
            }
        }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (!condition()) {
            if (SystemClock.elapsedRealtime() >= deadline) fail("Timed out waiting for memo state")
            SystemClock.sleep(50)
        }
    }
}
