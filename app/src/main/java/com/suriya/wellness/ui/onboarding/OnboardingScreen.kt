package com.suriya.wellness.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.permissions.PermissionIntents
import com.suriya.wellness.permissions.PermissionKind
import com.suriya.wellness.permissions.PermissionStatus
import com.suriya.wellness.rules.DefaultSurfaces
import com.suriya.wellness.ui.permissions.GrantedChip
import com.suriya.wellness.ui.components.GroupList
import com.suriya.wellness.ui.permissions.PermissionRow
import com.suriya.wellness.ui.permissions.rememberPermissionRequester
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel = hiltViewModel()) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val steps = viewModel.steps
    val pager = rememberPagerState { steps.size }
    val scope = rememberCoroutineScope()
    val page = pager.currentPage
    val step = steps[page]
    val isLast = page == steps.lastIndex

    BackHandler(enabled = page > 0) { scope.launch { pager.animateScrollToPage(page - 1) } }

    Scaffold(
        topBar = {
            LinearProgressIndicator(
                progress = { (page + 1f) / steps.size },
                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (page > 0) {
                    TextButton(onClick = { scope.launch { pager.animateScrollToPage(page - 1) } }) {
                        Text(stringResource(R.string.onboarding_back))
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = step.canAdvance(status),
                    onClick = {
                        if (isLast) viewModel.finish() else scope.launch { pager.animateScrollToPage(page + 1) }
                    },
                ) {
                    Text(stringResource(if (isLast) R.string.onboarding_finish else R.string.onboarding_next))
                }
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pager,
            userScrollEnabled = false,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) { index ->
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StepContent(steps[index], status, viewModel)
            }
        }
    }
}

@Composable
internal fun StepContent(step: OnboardingStep, status: PermissionStatus, viewModel: OnboardingViewModel) {
    val context = LocalContext.current
    val request = rememberPermissionRequester()
    when (step) {
        OnboardingStep.WELCOME -> {
            StepHeader(Icons.Outlined.HourglassEmpty, R.string.onboarding_welcome_title, R.string.onboarding_welcome_body)
            Bullets(
                R.string.onboarding_welcome_point_time,
                R.string.onboarding_welcome_point_shorts,
                R.string.onboarding_welcome_point_timers,
            )
        }
        OnboardingStep.RESTRICTED_SETTINGS -> {
            StepHeader(
                Icons.Outlined.AdminPanelSettings,
                R.string.onboarding_restricted_title,
                R.string.onboarding_restricted_body,
            )
            Bullets(
                R.string.onboarding_restricted_step1,
                R.string.onboarding_restricted_step2,
                R.string.onboarding_restricted_step3,
                R.string.onboarding_restricted_step4,
                numbered = true,
            )
            Button(onClick = { context.startActivity(PermissionIntents.appInfo(context)) }) {
                Text(stringResource(R.string.onboarding_restricted_action))
            }
        }
        OnboardingStep.USAGE_ACCESS -> {
            StepHeader(Icons.Outlined.QueryStats, R.string.perm_usage_title, R.string.onboarding_usage_body)
            GrantOrCheck(status.usageAccess, R.string.onboarding_usage_action) { request(PermissionKind.USAGE_ACCESS) }
        }
        OnboardingStep.ACCESSIBILITY -> {
            StepHeader(Icons.Outlined.Accessibility, R.string.perm_accessibility_title, R.string.onboarding_accessibility_body)
            Text(
                stringResource(R.string.onboarding_accessibility_privacy),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            GrantOrCheck(status.accessibility, R.string.onboarding_accessibility_action) {
                request(PermissionKind.ACCESSIBILITY)
            }
        }
        OnboardingStep.EXTRAS -> {
            StepHeader(Icons.Outlined.NotificationsActive, R.string.onboarding_extras_title, R.string.onboarding_extras_body)
            GroupList {
                listOf(PermissionKind.NOTIFICATIONS, PermissionKind.EXACT_ALARMS, PermissionKind.BATTERY).forEach { kind ->
                    PermissionRow(kind, status.isGranted(kind), request)
                }
            }
        }
        OnboardingStep.QUICK_SETUP -> {
            StepHeader(Icons.Outlined.Tune, R.string.onboarding_quick_title, R.string.onboarding_quick_body)
            GroupList {
                DefaultSurfaces.all.forEach { surface ->
                    val on = viewModel.blocked[surface.ruleId] == true
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.toggleable(
                            value = on,
                            role = Role.Switch,
                            onValueChange = { viewModel.setBlocked(surface.ruleId, it) },
                        ),
                        supportingContent = {
                            Text(stringResource(if (on) R.string.surface_mode_block else R.string.surface_mode_off))
                        },
                        trailingContent = { Switch(checked = on, onCheckedChange = null) },
                    ) { Text(stringResource(surface.label)) }
                }
            }
            GroupList {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.toggleable(value = viewModel.strict, role = Role.Switch, onValueChange = { viewModel.strict = it }),
                    supportingContent = { Text(stringResource(R.string.onboarding_strict_body)) },
                    trailingContent = { Switch(checked = viewModel.strict, onCheckedChange = null) },
                ) { Text(stringResource(R.string.settings_strict_mode)) }
            }
            Text(
                stringResource(R.string.onboarding_quick_timers_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StepHeader(icon: ImageVector, title: Int, body: Int) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
    Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
}

@Composable
private fun GrantOrCheck(granted: Boolean, action: Int, onClick: () -> Unit) {
    if (granted) {
        GrantedChip()
    } else {
        Button(onClick = onClick) { Text(stringResource(action)) }
    }
}

@Composable
private fun Bullets(vararg lines: Int, numbered: Boolean = false) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEachIndexed { i, line ->
            Row {
                Text(
                    if (numbered) "${i + 1}." else "•",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 12.dp),
                )
                Text(stringResource(line), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
