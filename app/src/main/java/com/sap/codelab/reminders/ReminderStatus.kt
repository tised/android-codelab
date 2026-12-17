package com.sap.codelab.reminders

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

@Singleton
internal class ReminderStatus @Inject constructor() {
    val flow = MutableStateFlow<Int?>(null)
}
