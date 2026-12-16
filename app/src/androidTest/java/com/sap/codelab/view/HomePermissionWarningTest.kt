package com.sap.codelab.view

import android.os.SystemClock
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sap.codelab.R
import com.sap.codelab.model.Memo
import com.sap.codelab.repository.App
import com.sap.codelab.repository.Repository
import com.sap.codelab.view.home.Home
import org.junit.Assume.assumeTrue
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomePermissionWarningTest {
    @Test fun backgroundLocationWarningShowsCompleteInstructions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as App
        assumeTrue("Requires precise location without background location",
            app.capabilities.hasPreciseLocation() && app.capabilities.locationPermissionMissing())
        val id = Repository.saveMemo(Memo(0, "Background warning", "Body", 0, 52.52, 13.4))
        try {
            ActivityScenario.launch(Home::class.java).use { scenario ->
                val deadline = SystemClock.elapsedRealtime() + 10_000
                while (app.reminderStatus.value == null && SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(50)
                }
                onView(withText(R.string.reminders_background_permission)).check(matches(isDisplayed()))
                onView(withText(R.string.fix_permissions)).check(matches(isDisplayed()))
                scenario.onActivity { activity ->
                    val text = activity.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)
                    val layout = requireNotNull(text.layout)
                    for (line in 0 until layout.lineCount) assertEquals(0, layout.getEllipsisCount(line))
                }
            }
        } finally {
            Repository.delete(id)
        }
    }

    @Test fun activeMemoShowsPersistentLocationWarning() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as App
        assumeTrue("Requires denied precise location", !app.capabilities.hasPreciseLocation())
        val id = Repository.saveMemo(Memo(0, "Home warning", "Body", 0, 52.52, 13.4))
        try {
            ActivityScenario.launch(Home::class.java).use {
                val deadline = SystemClock.elapsedRealtime() + 10_000
                while (app.reminderStatus.value == null && SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(50)
                }
                onView(withText(R.string.reminders_precise_permission)).check(matches(isDisplayed()))
                SystemClock.sleep(4_000)
                onView(withText(R.string.reminders_precise_permission)).check(matches(isDisplayed()))
                onView(withText(R.string.fix_permissions)).check(matches(isDisplayed()))
            }
        } finally {
            Repository.delete(id)
        }
    }
}
