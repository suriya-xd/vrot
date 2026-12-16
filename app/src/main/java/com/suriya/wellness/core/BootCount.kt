package com.suriya.wellness.core

import android.content.Context
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** How many times the phone has booted; a change means elapsed-realtime values are stale. */
fun interface BootCount {
    fun current(): Int
}

class SystemBootCount @Inject constructor(@ApplicationContext private val context: Context) : BootCount {
    override fun current(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
}
