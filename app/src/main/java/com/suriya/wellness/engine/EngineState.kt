package com.suriya.wellness.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Live engine status, written by GuardService and shown in the Rule Inspector. */
@Singleton
class EngineState @Inject constructor() {
    data class Detection(val ruleId: String, val label: String, val packageName: String, val entered: Boolean, val atWall: Long)

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _foreground = MutableStateFlow<String?>(null)
    val foreground: StateFlow<String?> = _foreground.asStateFlow()

    private val _lastDetection = MutableStateFlow<Detection?>(null)
    val lastDetection: StateFlow<Detection?> = _lastDetection.asStateFlow()

    fun setConnected(value: Boolean) { _connected.value = value }
    fun setForeground(pkg: String?) { _foreground.value = pkg }
    fun report(detection: Detection) { _lastDetection.value = detection }
}
