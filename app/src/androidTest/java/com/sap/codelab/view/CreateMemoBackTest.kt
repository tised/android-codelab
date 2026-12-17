package com.sap.codelab.view

import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBackUnconditionally
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sap.codelab.R
import com.sap.codelab.location.MemoLocation
import com.sap.codelab.view.create.CreateMemo
import com.sap.codelab.view.create.CreateMemoViewModel
import com.sap.codelab.view.create.SaveState
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CreateMemoBackTest {
    @Test fun toolbarBackLeavesEmptyDraft() {
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            onView(withContentDescription(androidx.appcompat.R.string.abc_action_bar_up_description)).perform(click())
            waitForDestroyed(scenario)
        }
    }

    @Test fun toolbarBackPromptsForEditedDraft() {
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            onView(withId(R.id.memo_title)).perform(replaceText("My draft"))
            closeSoftKeyboard()
            onView(withContentDescription(androidx.appcompat.R.string.abc_action_bar_up_description)).perform(click())
            onView(withText(R.string.discard_memo_confirmation)).check(matches(isDisplayed()))
            onView(withText(android.R.string.cancel)).perform(click())
            onView(withId(R.id.memo_title)).check(matches(withText("My draft")))
            onView(withContentDescription(androidx.appcompat.R.string.abc_action_bar_up_description)).perform(click())
            onView(withText(R.string.discard_memo_action)).perform(click())
            waitForDestroyed(scenario)
        }
    }

    @Test fun emptyDraftAndRadiusOnlyLeaveImmediately() {
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            scenario.onActivity { ViewModelProvider(it)[CreateMemoViewModel::class.java].radius = 500 }
            pressBackUnconditionally()
            waitForDestroyed(scenario)
        }
    }

    @Test fun titlePromptsAndCancelPreservesDraftAcrossRecreation() {
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            onView(withId(R.id.memo_title)).perform(replaceText("My draft"))
            closeSoftKeyboard()
            pressBackUnconditionally()
            onView(withText(R.string.discard_memo_confirmation)).check(matches(isDisplayed()))
            scenario.recreate()
            onView(withText(R.string.discard_memo_confirmation)).check(matches(isDisplayed()))
            onView(withText(android.R.string.cancel)).perform(click())
            onView(withId(R.id.memo_title)).check(matches(withText("My draft")))
            pressBackUnconditionally()
            onView(withText(R.string.discard_memo_action)).perform(click())
            waitForDestroyed(scenario)
        }
    }

    @Test fun descriptionAlonePrompts() {
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            onView(withId(R.id.memo_description)).perform(replaceText("A note"))
            closeSoftKeyboard()
            pressBackUnconditionally()
            onView(withText(R.string.discard_memo_confirmation)).check(matches(isDisplayed()))
            onView(withText(android.R.string.cancel)).perform(click())
            scenario.onActivity { assertFalse(it.isFinishing) }
        }
    }

    @Test fun locationAlonePromptsAndBackDismissesDialog() {
        ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
            scenario.onActivity { ViewModelProvider(it)[CreateMemoViewModel::class.java].location = MemoLocation(0.0, 0.0) }
            pressBackUnconditionally()
            onView(withText(R.string.discard_memo_confirmation)).check(matches(isDisplayed()))
            pressBackUnconditionally()
            scenario.onActivity {
                assertFalse(it.isFinishing)
                assertEquals(MemoLocation(0.0, 0.0), ViewModelProvider(it)[CreateMemoViewModel::class.java].location)
            }
        }
    }

    @Test fun backDuringSaveKeepsScreenOpenUntilCommit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = testDependencies(context).repository
        val title = "saving-back-${UUID.randomUUID()}"
        try {
            ActivityScenario.launch(CreateMemo::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val model = ViewModelProvider(activity)[CreateMemoViewModel::class.java]
                    model.title = title
                    model.description = "Body"
                    model.location = MemoLocation(0.0, 0.0)
                    model.requestSave(true)
                    assertEquals(SaveState.SAVING, model.saveState.value)
                    activity.onBackPressedDispatcher.onBackPressed()
                    assertFalse(activity.isFinishing)
                    activity.onSupportNavigateUp()
                    assertFalse(activity.isFinishing)
                }
                waitForDestroyed(scenario)
                assertTrue(repository.getAll().any { it.title == title })
            }
        } finally {
            repository.getAll().filter { it.title == title }.forEach { repository.delete(it.id) }
        }
    }

    private fun waitForDestroyed(scenario: ActivityScenario<CreateMemo>) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (scenario.state != Lifecycle.State.DESTROYED && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(50)
        }
        assertTrue("Create screen did not close", scenario.state == Lifecycle.State.DESTROYED)
    }
}
