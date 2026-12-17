package com.sap.codelab.di

import com.sap.codelab.reminders.ReminderCapabilities
import com.sap.codelab.reminders.ReminderStatus
import com.sap.codelab.repository.IMemoRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DebugDependencies {
    val repository: IMemoRepository
    val capabilities: ReminderCapabilities
    val reminderStatus: ReminderStatus
}
