package com.suriya.wellness.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** One visible node the Inspector saw. */
data class CapturedNode(
    val packageName: String,
    val viewId: String?,
    val className: String?,
    val contentDescription: String?,
)

/**
 * The Rule Inspector's recording session (spec F1): a countdown so the owner can switch to the
 * app, then a short window in which GuardService logs every visible node of the app in front.
 */
@Singleton
class InspectorSession @Inject constructor() {
    enum class Phase { IDLE, COUNTDOWN, RECORDING, DONE }

    data class State(
        val phase: Phase = Phase.IDLE,
        val secondsLeft: Int = 0,
        val captured: List<CapturedNode> = emptyList(),
        val testExitSecondsLeft: Int = 0,
    ) {
        /** While true, GuardService listens to every package, so it knows which app is in front. */
        val listeningToAll: Boolean
            get() = phase == Phase.COUNTDOWN || phase == Phase.RECORDING || testExitSecondsLeft > 0
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val _testExits = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val testExits: SharedFlow<Unit> = _testExits.asSharedFlow()
    private var session: Job? = null
    private var testExit: Job? = null

    val recording: Boolean get() = _state.value.phase == Phase.RECORDING

    fun start() {
        session?.cancel()
        session = scope.launch {
            _state.update { it.copy(phase = Phase.COUNTDOWN, captured = emptyList()) }
            countDown(COUNTDOWN_S) { s -> _state.update { it.copy(secondsLeft = s) } }
            _state.update { it.copy(phase = Phase.RECORDING) }
            countDown(RECORD_S) { s -> _state.update { it.copy(secondsLeft = s) } }
            _state.update { it.copy(phase = Phase.DONE, secondsLeft = 0) }
        }
    }

    fun cancel() {
        session?.cancel()
        _state.update { it.copy(phase = Phase.IDLE, secondsLeft = 0) }
    }

    fun capture(nodes: Collection<CapturedNode>) {
        if (!recording) return
        _state.update { s ->
            val merged = LinkedHashSet(s.captured).apply { addAll(nodes) }
            s.copy(captured = merged.take(MAX_NODES))
        }
    }

    /** Asks GuardService to exit whatever app is in front after a countdown, to test the exit path. */
    fun requestTestExit() {
        testExit?.cancel()
        testExit = scope.launch {
            countDown(COUNTDOWN_S) { s -> _state.update { it.copy(testExitSecondsLeft = s) } }
            _testExits.emit(Unit)
            _state.update { it.copy(testExitSecondsLeft = 0) }
        }
    }

    private suspend fun countDown(seconds: Int, onTick: (Int) -> Unit) {
        for (s in seconds downTo 1) {
            onTick(s)
            delay(1_000)
        }
    }

    private companion object {
        const val COUNTDOWN_S = 5
        const val RECORD_S = 10
        const val MAX_NODES = 600
    }
}
