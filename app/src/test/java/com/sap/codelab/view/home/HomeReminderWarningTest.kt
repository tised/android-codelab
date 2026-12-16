package com.sap.codelab.view.home

import com.sap.codelab.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeReminderWarningTest {
    @Test fun noEligibleMemosNeverShowPermissionWarning() {
        assertNull(reminderWarning(false, false, true, R.string.reminders_precise_permission))
        assertNull(reminderWarning(false, true, false, R.string.reminders_registration_error))
    }

    @Test fun eligibleMemosShowPreciseOrBackgroundPermissionWarning() {
        assertEquals(R.string.reminders_precise_permission, reminderWarning(true, false, true, null))
        assertEquals(R.string.reminders_background_permission, reminderWarning(true, true, true, null))
    }

    @Test fun restoredPermissionsIgnoreStaleLocationStatusButKeepOtherErrors() {
        assertNull(reminderWarning(true, true, false, R.string.reminders_precise_permission))
        assertNull(reminderWarning(true, true, false, R.string.reminders_background_permission))
        assertEquals(R.string.reminders_registration_error,
            reminderWarning(true, true, false, R.string.reminders_registration_error))
    }
}
