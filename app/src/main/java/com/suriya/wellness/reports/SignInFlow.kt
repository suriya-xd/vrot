package com.suriya.wellness.reports

import dev.suriya.synccore.AuthManager
import dev.suriya.synccore.DeviceCode
import dev.suriya.synccore.PollResult
import dev.suriya.synccore.friendlyNetworkMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface SignInState {
    data object Idle : SignInState
    data object Starting : SignInState
    data class Code(val code: DeviceCode) : SignInState
    data class Error(val message: String) : SignInState
}

/**
 * The device-flow poll runs in the app scope, not the screen's: the user leaves for the browser to
 * enter the code, and the screen may go away meanwhile (app lock, process trim of the UI).
 */
class SignInFlow(
    private val auth: AuthManager,
    /** Called after a successful sign-in, e.g. to clear a "Sign in needed" status. */
    private val onSignedIn: suspend () -> Unit,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<SignInState>(SignInState.Idle)
    val state: StateFlow<SignInState> = _state
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = SignInState.Starting
            try {
                val dc = auth.deviceFlow.start()
                _state.value = SignInState.Code(dc)
                var interval = dc.intervalSec
                val deadline = System.currentTimeMillis() + dc.expiresInSec * 1000
                while (System.currentTimeMillis() < deadline) {
                    delay(interval * 1000)
                    when (val r = auth.deviceFlow.poll(dc.deviceCode)) {
                        is PollResult.Approved -> {
                            auth.completeSignIn(r.tokens)
                            onSignedIn()
                            _state.value = SignInState.Idle
                            return@launch
                        }
                        is PollResult.Pending -> interval = r.intervalSec
                        is PollResult.SlowDown -> interval = r.intervalSec
                        PollResult.Expired -> { _state.value = SignInState.Error("The code expired. Try again."); return@launch }
                        PollResult.Denied -> { _state.value = SignInState.Error("Access was denied on GitHub."); return@launch }
                        is PollResult.Failed -> { _state.value = SignInState.Error(r.message); return@launch }
                    }
                }
                _state.value = SignInState.Error("The code expired. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = SignInState.Error(friendlyNetworkMessage(e))
            }
        }
    }
}
