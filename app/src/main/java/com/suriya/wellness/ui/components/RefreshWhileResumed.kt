package com.suriya.wellness.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Runs [action] whenever the screen resumes, then every [intervalMs] while it stays resumed. */
@Composable
fun RefreshWhileResumed(vararg keys: Any?, intervalMs: Long = 60_000, action: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(action)
    LaunchedEffect(owner, *keys) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                current()
                delay(intervalMs)
            }
        }
    }
}
