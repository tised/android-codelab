package com.sap.codelab.view

import android.content.Context
import com.sap.codelab.di.DebugDependencies
import dagger.hilt.android.EntryPointAccessors

internal fun testDependencies(context: Context): DebugDependencies =
    EntryPointAccessors.fromApplication(context.applicationContext, DebugDependencies::class.java)
