package com.suriya.wellness.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.R
import com.suriya.wellness.core.BootCount
import com.suriya.wellness.core.Clock
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.strict.EditResult
import com.suriya.wellness.data.timers.TimedApp
import com.suriya.wellness.data.timers.TimerStatus
import com.suriya.wellness.data.timers.TimersRepository
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.permissions.PermissionKind
import com.suriya.wellness.permissions.PermissionStatus
import com.suriya.wellness.ui.components.GroupCard
import com.suriya.wellness.ui.components.GroupList
import com.suriya.wellness.ui.components.GroupItem
import com.suriya.wellness.ui.components.MissingPermissionsCard
import com.suriya.wellness.ui.components.StrictModeNote
import com.suriya.wellness.ui.components.TabScaffold
import com.suriya.wellness.ui.format.shortTime
import com.suriya.wellness.ui.timers.TimerConfigSheet
import com.suriya.wellness.ui.timers.leftText
import com.suriya.wellness.ui.timers.pendingText
import com.suriya.wellness.ui.timers.timerSummary
import com.suriya.wellness.ui.usage.AppIcon
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Collator
import java.time.ZoneId
import javax.inject.Inject

data class TimedRow(val app: TimedApp, val label: String, val status: TimerStatus) {
    val packageName: String get() = app.config.packageName
}

data class AppsState(val rows: List<TimedRow>, val strict: Boolean)

@HiltViewModel
class AppsViewModel @Inject constructor(
    private val timers: TimersRepository,
    settings: SettingsRepository,
    private val appInfo: AppInfoProvider,
    private val clock: Clock,
    private val bootCount: BootCount,
) : ViewModel() {
    init {
        // Strict-mode edits whose day has come show as applied even if the service is off.
        viewModelScope.launch { timers.applyDuePending() }
    }

    val state: StateFlow<AppsState?> = combine(timers.apps, timers.states, settings.settings) { apps, states, s ->
        val byPackage = states.associateBy { it.packageName }
        val collator = Collator.getInstance()
        val rows = apps.map { app ->
            val pkg = app.config.packageName
            TimedRow(app, appInfo.label(pkg), TimerStatus.of(byPackage[pkg], app.config, clock.nowMillis(), clock.elapsedRealtime(), bootCount.current()))
        }
        // Locked and running apps first: they are what the owner came to check.
        AppsState(rows.sortedWith(compareBy<TimedRow> { order(it.status) }.thenComparing({ it.label }, collator)), s.strictOn(timers.today()))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _queued = Channel<TimedRow>(Channel.CONFLATED)

    /** Turning a timer off under strict mode was queued: offered as a snackbar with Undo. */
    val queued: Flow<TimedRow> = _queued.receiveAsFlow()

    fun setEnabled(row: TimedRow, enabled: Boolean) {
        viewModelScope.launch {
            if (timers.setEnabled(row.packageName, enabled) == EditResult.DEFERRED) _queued.send(row)
        }
    }

    fun cancelPending(row: TimedRow) {
        viewModelScope.launch { timers.cancelPending(row.packageName) }
    }

    private fun order(status: TimerStatus) = when (status) {
        is TimerStatus.Locked -> 0
        is TimerStatus.InSession -> 1
        TimerStatus.None -> 2
    }
}

/** App timers: how long each app may stay open and how long it is locked afterwards. */
@Composable
fun AppsScreen(status: PermissionStatus, onOpenSettings: () -> Unit, onAddApp: () -> Unit, viewModel: AppsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.queued.collect { row ->
            val result = snackbar.showSnackbar(
                message = resources.getString(R.string.strict_queued_timer, row.label),
                actionLabel = resources.getString(R.string.action_undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.cancelPending(row)
        }
    }
    AppsContent(status, state, snackbar, onOpenSettings, onAddApp, onEdit = { editing = it.packageName }, onEnabled = viewModel::setEnabled)
    editing?.let { pkg -> TimerConfigSheet(pkg, onDismiss = { editing = null }) }
}

@Composable
internal fun AppsContent(
    status: PermissionStatus,
    state: AppsState?,
    snackbar: SnackbarHostState,
    onOpenSettings: () -> Unit,
    onAddApp: () -> Unit,
    onEdit: (TimedRow) -> Unit,
    onEnabled: (TimedRow, Boolean) -> Unit,
) {
    val rows = state?.rows.orEmpty()
    TabScaffold(
        title = stringResource(R.string.apps_title),
        onOpenSettings = onOpenSettings,
        snackbar = snackbar,
        // The empty state has its own button.
        floatingActionButton = if (rows.isEmpty()) null else {
            {
                ExtendedFloatingActionButton(
                    onClick = onAddApp,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.apps_add)) },
                )
            }
        },
    ) {
        if (!status.accessibility) {
            item(key = "warning") { MissingPermissionsCard(listOf(PermissionKind.ACCESSIBILITY)) }
        }
        val s = state ?: return@TabScaffold
        if (rows.isEmpty()) {
            item(key = "empty") { EmptyApps(onAddApp) }
        } else {
            item(key = "apps") {
                GroupList { rows.forEach { row -> TimedItem(row, onClick = { onEdit(row) }, onEnabled = { onEnabled(row, it) }) } }
            }
        }
        if (s.strict) item(key = "strict") { StrictModeNote(onOpenSettings) }
    }
}

@Composable
private fun EmptyApps(onAdd: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    GroupCard(containerColor = colors.primaryContainer) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Timer, contentDescription = null, modifier = Modifier.size(40.dp), tint = colors.onPrimaryContainer)
            Text(stringResource(R.string.apps_empty_title), style = MaterialTheme.typography.headlineSmall, color = colors.onPrimaryContainer)
            Text(stringResource(R.string.apps_empty_body), style = MaterialTheme.typography.bodyLarge, color = colors.onPrimaryContainer)
            Button(onClick = onAdd, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.apps_empty_action)) }
        }
    }
}

@Composable
private fun TimedItem(row: TimedRow, onClick: () -> Unit, onEnabled: (Boolean) -> Unit) {
    val config = row.app.config
    val pending = row.app.pending
    val summary = timerSummary(config)
    val now = when (val s = row.status) {
        is TimerStatus.Locked -> stringResource(R.string.timer_locked_until, s.untilWall.shortTime(ZoneId.systemDefault()))
        is TimerStatus.InSession -> leftText(s.remainingMs).visual
        TimerStatus.None -> null
    }
    GroupItem(
        headline = row.label,
        onClick = onClick,
        leading = { AppIcon(row.packageName) },
        trailing = {
            // Shows where the switch is heading: a queued "off" reads as off, and turning it back on cancels it.
            Switch(
                checked = (pending?.config ?: config).enabled,
                onCheckedChange = onEnabled,
                modifier = Modifier.semantics { contentDescription = row.label },
            )
        },
        supporting = {
            Column {
                now?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                Text(summary.visual, Modifier.semantics { contentDescription = summary.spoken })
                pending?.let { Text(pendingText(it)) }
            }
        },
    )
}
