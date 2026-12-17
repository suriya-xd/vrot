package com.suriya.wellness.ui.reports

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.reports.ReportFiles
import com.suriya.wellness.reports.ReportProblem
import com.suriya.wellness.reports.SignInState
import com.suriya.wellness.ui.components.DetailScaffold
import com.suriya.wellness.ui.components.GroupCard
import com.suriya.wellness.ui.components.GroupItem
import com.suriya.wellness.ui.components.GroupList
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.text.DateFormat
import java.util.Date

class ReportsActions(
    val onSignIn: () -> Unit = {},
    val onSignOut: () -> Unit = {},
    val onLoadWorkspaces: () -> Unit = {},
    val onUseExisting: (String) -> Unit = {},
    val onCreate: (name: String, existing: List<String>) -> Unit = { _, _ -> },
    val onSetEnabled: (Boolean) -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onSetUpAgain: () -> Unit = {},
)

/** Settings → GitHub reports: optional, never part of onboarding. */
@Composable
fun ReportsScreen(onBack: () -> Unit, viewModel: ReportsViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    ReportsContent(
        ui = ui,
        onBack = onBack,
        actions = ReportsActions(
            onSignIn = viewModel::startSignIn,
            onSignOut = { viewModel.signOut() },
            onLoadWorkspaces = viewModel::loadWorkspaces,
            onUseExisting = { viewModel.useExisting(it) },
            onCreate = viewModel::createWorkspace,
            onSetEnabled = { viewModel.setEnabled(it) },
            onSyncNow = viewModel::syncNow,
            onSetUpAgain = { viewModel.setUpAgain() },
        ),
    )
}

@Composable
fun ReportsContent(ui: ReportsUi, onBack: () -> Unit, actions: ReportsActions) {
    val s = ui.state
    DetailScaffold(title = stringResource(R.string.reports_title), onBack = onBack) {
        item(key = "intro") {
            GroupCard {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.reports_intro), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.reports_intro_where, ReportFiles.FOLDER, ReportFiles.name(java.time.LocalDate.of(2026, 12, 16))),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        when {
            !ui.signedIn -> item(key = "signin") { SignInCard(ui.signIn, actions.onSignIn) }
            s.workspace == null -> item(key = "workspace") { WorkspaceCard(ui, actions) }
            else -> {
                item(key = "toggle") {
                    GroupList {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.toggleable(value = s.enabled, role = Role.Switch, onValueChange = actions.onSetEnabled),
                            supportingContent = { Text(stringResource(R.string.reports_enabled_body)) },
                            trailingContent = { Switch(checked = s.enabled, onCheckedChange = null) },
                        ) { Text(stringResource(R.string.reports_enabled)) }
                    }
                }
                item(key = "status") { StatusCard(ui, actions) }
            }
        }
        if (ui.signedIn || s.workspace != null) {
            item(key = "account") {
                GroupList {
                    if (s.login != null && ui.signedIn) {
                        GroupItem(
                            headline = stringResource(R.string.reports_account),
                            supporting = { Text(s.login) },
                            trailing = { TextButton(onClick = actions.onSignOut) { Text(stringResource(R.string.reports_sign_out)) } },
                        )
                    }
                    s.workspace?.let { ws ->
                        GroupItem(
                            headline = stringResource(R.string.reports_workspace),
                            supporting = { Text(stringResource(R.string.reports_workspace_locked, ws)) },
                        )
                    }
                }
            }
        }
        ui.actionError?.let { error ->
            item(key = "error") { Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
        }
    }
}

@Composable
private fun SignInCard(state: SignInState, onSignIn: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    GroupCard {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (state) {
                is SignInState.Code -> {
                    Text(stringResource(R.string.reports_code_hint), style = MaterialTheme.typography.bodyMedium)
                    Text(state.code.userCode, style = MaterialTheme.typography.displaySmall, fontFamily = FontFamily.Monospace)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("GitHub code", state.code.userCode))) }
                        }) { Text(stringResource(R.string.reports_copy_code)) }
                        Button(onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(state.code.verificationUri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }) { Text(stringResource(R.string.reports_open_github)) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.reports_waiting), style = MaterialTheme.typography.bodySmall)
                    }
                }
                SignInState.Starting -> CircularProgressIndicator()
                is SignInState.Error, SignInState.Idle -> {
                    Text(stringResource(R.string.reports_sign_in_body), style = MaterialTheme.typography.bodyMedium)
                    if (state is SignInState.Error) Text(state.message, color = MaterialTheme.colorScheme.error)
                    Button(onClick = onSignIn) { Text(stringResource(R.string.reports_sign_in)) }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceCard(ui: ReportsUi, actions: ReportsActions) {
    LaunchedEffect(Unit) { actions.onLoadWorkspaces() }
    var name by rememberSaveable { mutableStateOf("") }
    GroupCard {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.reports_choose_workspace), style = MaterialTheme.typography.titleMedium)
            when (val step = ui.workspaceStep) {
                null, WorkspaceStep.Loading -> CircularProgressIndicator()
                is WorkspaceStep.Failed -> {
                    Text(step.message, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = actions.onLoadWorkspaces) { Text(stringResource(R.string.reports_try_again)) }
                }
                is WorkspaceStep.Choose -> {
                    Text(
                        stringResource(if (step.repoMissing) R.string.reports_repo_missing else R.string.reports_choose_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    step.existing.forEach { ws ->
                        OutlinedButton(onClick = { actions.onUseExisting(ws) }, enabled = !ui.busy, modifier = Modifier.fillMaxWidth()) { Text(ws) }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.reports_new_workspace)) },
                        isError = ui.nameError != null,
                        supportingText = if (ui.nameError != null) { { Text(ui.nameError.orEmpty()) } } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { actions.onCreate(name, step.existing) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(onClick = { actions.onCreate(name, step.existing) }, enabled = !ui.busy && name.isNotBlank()) {
                        Text(stringResource(R.string.reports_create_workspace))
                    }
                    Text(stringResource(R.string.reports_workspace_once), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun StatusCard(ui: ReportsUi, actions: ReportsActions) {
    val s = ui.state
    val status = when (s.problem) {
        ReportProblem.SIGN_IN_NEEDED -> stringResource(R.string.reports_problem_sign_in)
        ReportProblem.WORKSPACE_MISSING -> stringResource(R.string.reports_problem_workspace, s.workspace.orEmpty())
        ReportProblem.UPDATE_NEEDED -> stringResource(R.string.reports_problem_update)
        ReportProblem.REPO_PUBLIC -> stringResource(R.string.reports_problem_public)
        ReportProblem.USAGE_ACCESS -> stringResource(R.string.reports_problem_usage)
        ReportProblem.RETRYING -> stringResource(R.string.reports_problem_retrying, s.problemDetail.orEmpty())
        null -> when {
            !s.enabled -> stringResource(R.string.reports_status_off)
            s.uploadedThrough != null -> stringResource(R.string.reports_status_through, ReportFiles.name(s.uploadedThrough))
            else -> stringResource(R.string.reports_status_first)
        }
    }
    val isError = s.problem != null && s.problem != ReportProblem.RETRYING
    GroupList {
        GroupItem(
            headline = stringResource(R.string.reports_status),
            supporting = {
                Column {
                    Text(status, color = if (isError) MaterialTheme.colorScheme.error else Color.Unspecified)
                    s.lastSyncAt?.let {
                        Text(stringResource(R.string.reports_last_sync, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))))
                    }
                }
            },
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.enabled) OutlinedButton(onClick = actions.onSyncNow) { Text(stringResource(R.string.reports_sync_now)) }
            if (s.problem == ReportProblem.WORKSPACE_MISSING) {
                Button(onClick = actions.onSetUpAgain, enabled = !ui.busy) { Text(stringResource(R.string.reports_set_up_again)) }
            }
        }
    }
}
