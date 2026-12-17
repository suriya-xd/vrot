package com.suriya.wellness.ui.reports

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.core.Clock
import com.suriya.wellness.reports.RepoState
import com.suriya.wellness.reports.ReportSyncWorker
import com.suriya.wellness.reports.ReportsState
import com.suriya.wellness.reports.ReportsStore
import com.suriya.wellness.reports.SignInFlow
import com.suriya.wellness.reports.SignInState
import com.suriya.wellness.reports.WorkspaceSetup
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.suriya.synccore.AuthManager
import dev.suriya.synccore.WorkspaceName
import dev.suriya.synccore.friendlyNetworkMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/** Choosing the notes workspace, once, right after the first sign-in. */
sealed interface WorkspaceStep {
    data object Loading : WorkspaceStep
    /** [existing] are the workspaces (branches) of the notes repository; may be empty. */
    data class Choose(val existing: List<String>, val repoMissing: Boolean) : WorkspaceStep
    data class Failed(val message: String) : WorkspaceStep
}

data class ReportsUi(
    val state: ReportsState = ReportsState(),
    val signedIn: Boolean = false,
    val signIn: SignInState = SignInState.Idle,
    val workspaceStep: WorkspaceStep? = null,
    val busy: Boolean = false,
    val nameError: String? = null,
    val actionError: String? = null,
)

@HiltViewModel
class ReportsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: ReportsStore,
    private val auth: AuthManager,
    private val signIn: SignInFlow,
    private val setup: WorkspaceSetup,
    private val clock: Clock,
) : ViewModel() {
    private val local = MutableStateFlow(ReportsUi())

    val ui: StateFlow<ReportsUi> = combine(store.state, auth.signedIn, signIn.state, local) { state, signedIn, signInState, l ->
        l.copy(state = state, signedIn = signedIn && state.login != null, signIn = signInState)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportsUi())

    fun startSignIn() = signIn.start()

    fun signOut() = viewModelScope.launch {
        auth.signOut()
        local.value = local.value.copy(workspaceStep = null)
    }

    /** Lists the workspaces of the notes repository so one can be chosen. */
    fun loadWorkspaces() {
        if (local.value.workspaceStep != null && local.value.workspaceStep !is WorkspaceStep.Failed) return
        local.value = local.value.copy(workspaceStep = WorkspaceStep.Loading)
        viewModelScope.launch {
            val step = try {
                when (val repo = setup.inspect()) {
                    RepoState.Missing -> WorkspaceStep.Choose(emptyList(), repoMissing = true)
                    RepoState.Empty -> WorkspaceStep.Choose(emptyList(), repoMissing = false)
                    is RepoState.Existing -> WorkspaceStep.Choose(repo.workspaces, repoMissing = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                WorkspaceStep.Failed(friendlyNetworkMessage(e))
            }
            local.value = local.value.copy(workspaceStep = step)
        }
    }

    fun useExisting(branch: String) = act {
        setup.useExisting(branch)
        turnOn()
    }

    fun createWorkspace(name: String, existing: List<String>) {
        when (val v = WorkspaceName.validate(name, existing)) {
            is WorkspaceName.Result.Invalid -> local.value = local.value.copy(nameError = v.message)
            is WorkspaceName.Result.Ok -> act {
                local.value = local.value.copy(nameError = null)
                setup.create(v.branch, existing)
                turnOn()
            }
        }
    }

    fun setEnabled(on: Boolean) = viewModelScope.launch {
        if (on) turnOn() else {
            store.setEnabled(false, today())
            ReportSyncWorker.cancel(context)
        }
    }

    fun syncNow() = ReportSyncWorker.enqueue(context, now = true)

    /** "Workspace missing": recreates the locked workspace. */
    fun setUpAgain() = act {
        setup.setUpAgain()
        store.clearProblem()
        ReportSyncWorker.enqueue(context, now = true)
    }

    private suspend fun turnOn() {
        store.setEnabled(true, today())
        ReportSyncWorker.enqueue(context, now = true)
    }

    private fun act(block: suspend () -> Unit) {
        local.value = local.value.copy(busy = true, actionError = null)
        viewModelScope.launch {
            val error = try {
                block()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                friendlyNetworkMessage(e)
            }
            local.value = local.value.copy(busy = false, actionError = error)
        }
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone()).toLocalDate()
}
