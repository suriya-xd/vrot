package com.suriya.wellness.ui.inspector

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.engine.EngineState
import com.suriya.wellness.engine.InspectorSession
import com.suriya.wellness.rules.RuleRepository
import com.suriya.wellness.rules.ShortformRule
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class RuleInspectorViewModel @Inject constructor(
    private val session: InspectorSession,
    engine: EngineState,
    rules: RuleRepository,
) : ViewModel() {
    val state = session.state
    val connected = engine.connected
    val foreground = engine.foreground
    val lastDetection = engine.lastDetection
    val rules: StateFlow<List<ShortformRule>> =
        rules.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun start() = session.start()
    fun cancel() = session.cancel()
    fun testExit() = session.requestTestExit()
}
