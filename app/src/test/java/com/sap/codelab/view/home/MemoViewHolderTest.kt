package com.sap.codelab.view.home

import android.app.Application
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.FrameLayout
import com.sap.codelab.R
import com.sap.codelab.databinding.RecyclerviewMemoBinding
import com.sap.codelab.testMemo
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class MemoViewHolderTest {
    @Test fun completedCheckboxCanBeUncheckedWithoutEmittingDuringBinding() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppTheme)
        val binding = RecyclerviewMemoBinding.inflate(LayoutInflater.from(context), FrameLayout(context), false)
        val holder = MemoViewHolder(binding)
        val changes = mutableListOf<Boolean>()
        val listener = android.widget.CompoundButton.OnCheckedChangeListener { _, checked -> changes.add(checked) }

        holder.update(testMemo(), {}, listener)
        holder.update(testMemo().copy(isDone = true), {}, listener)
        assertTrue(changes.isEmpty())
        assertTrue(binding.checkBox.isEnabled)
        assertTrue(binding.checkBox.isChecked)
        binding.checkBox.performClick()
        assertEquals(listOf(false), changes)
    }
}
