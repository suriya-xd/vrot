package com.suriya.wellness.ui.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.BuildConfig
import com.suriya.wellness.R
import com.suriya.wellness.data.model.ThemeMode
import com.suriya.wellness.permissions.PermissionKind
import com.suriya.wellness.ui.components.GroupList
import com.suriya.wellness.ui.components.GroupItem
import com.suriya.wellness.ui.permissions.PermissionRow
import com.suriya.wellness.ui.permissions.rememberPermissionRequester
import com.suriya.wellness.ui.theme.supportsDynamicColor
import kotlinx.coroutines.launch

private const val TAPS_TO_UNLOCK = 7

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenInspector: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenReports: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val request = rememberPermissionRequester()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var versionTaps by remember { mutableIntStateOf(0) }
    val unlockedMsg = stringResource(R.string.settings_inspector_unlocked)
    val alreadyMsg = stringResource(R.string.settings_inspector_already)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val direction = LocalLayoutDirection.current
        LazyColumn(
            contentPadding = PaddingValues(
                start = padding.calculateStartPadding(direction) + 16.dp,
                end = padding.calculateEndPadding(direction) + 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            section(R.string.settings_section_protection) {
                val today = viewModel.today()
                SwitchRow(
                    title = stringResource(R.string.settings_strict_mode),
                    body = stringResource(
                        if (settings.strictTurningOff(today)) R.string.settings_strict_mode_turning_off else R.string.settings_strict_mode_body,
                    ),
                    // A pending switch-off shows as off; switching it on again cancels it.
                    checked = settings.strictOn(today) && !settings.strictTurningOff(today),
                    onChange = viewModel::setStrictMode,
                )
            }
            section(R.string.settings_section_permissions) {
                // What needs attention comes first.
                PermissionKind.entries.sortedBy { status.isGranted(it) }.forEach { kind -> PermissionRow(kind, status.isGranted(kind), request) }
            }
            section(R.string.settings_section_countdown) {
                SwitchRow(
                    title = stringResource(R.string.settings_overlay_chip),
                    body = stringResource(R.string.settings_overlay_chip_body),
                    checked = settings.overlayChipEnabled,
                    onChange = viewModel::setOverlayChip,
                )
                if (settings.overlayChipEnabled) {
                    SwitchRow(
                        title = stringResource(R.string.settings_overlay_near_end),
                        body = stringResource(R.string.settings_overlay_near_end_body),
                        checked = settings.overlayOnlyNearEnd,
                        onChange = viewModel::setOverlayOnlyNearEnd,
                    )
                }
            }
            section(R.string.settings_section_appearance) {
                GroupItem(
                    headline = stringResource(R.string.settings_theme),
                    supporting = {
                        val options = listOf(
                            ThemeMode.SYSTEM to R.string.settings_theme_system,
                            ThemeMode.LIGHT to R.string.settings_theme_light,
                            ThemeMode.DARK to R.string.settings_theme_dark,
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            options.forEachIndexed { i, (mode, label) ->
                                SegmentedButton(
                                    selected = settings.theme == mode,
                                    onClick = { viewModel.setTheme(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                                ) { Text(stringResource(label)) }
                            }
                        }
                    },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_dynamic_color),
                    body = stringResource(
                        if (supportsDynamicColor) R.string.settings_dynamic_color_body
                        else R.string.settings_dynamic_color_unsupported,
                    ),
                    checked = settings.dynamicColor && supportsDynamicColor,
                    enabled = supportsDynamicColor,
                    onChange = viewModel::setDynamicColor,
                )
            }
            section(R.string.settings_section_reports) {
                GroupItem(
                    headline = stringResource(R.string.settings_reports),
                    onClick = onOpenReports,
                    supporting = {
                        val ws = reports.workspace
                        Text(
                            if (reports.enabled && ws != null) stringResource(R.string.settings_reports_on, ws)
                            else stringResource(R.string.settings_reports_off),
                        )
                    },
                )
            }
            if (settings.inspectorUnlocked) {
                section(R.string.settings_section_developer) {
                    GroupItem(
                        headline = stringResource(R.string.inspector_title),
                        onClick = onOpenInspector,
                        supporting = { Text(stringResource(R.string.settings_inspector_body)) },
                    )
                    GroupItem(
                        headline = stringResource(R.string.rules_title),
                        onClick = onOpenRules,
                        supporting = { Text(stringResource(R.string.settings_rules_body)) },
                    )
                }
            }
            section(R.string.settings_section_about) {
                GroupItem(
                    headline = stringResource(R.string.settings_version),
                    onClick = {
                        section(R.string.settings_section_reports) {
                GroupItem(
                    headline = stringResource(R.string.settings_reports),
                    onClick = onOpenReports,
                    supporting = {
                        val ws = reports.workspace
                        Text(
                            if (reports.enabled && ws != null) stringResource(R.string.settings_reports_on, ws)
                            else stringResource(R.string.settings_reports_off),
                        )
                    },
                )
            }
            if (settings.inspectorUnlocked) {
                            scope.launch { snackbar.showSnackbar(alreadyMsg) }
                        } else if (++versionTaps >= TAPS_TO_UNLOCK) {
                            viewModel.unlockInspector()
                            scope.launch { snackbar.showSnackbar(unlockedMsg) }
                        }
                    },
                    supporting = { Text(BuildConfig.VERSION_NAME) },
                )
            }
        }
    }
}

private fun LazyListScope.section(title: Int, content: @Composable ColumnScope.() -> Unit) {
    item(key = "section_$title") {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
        )
    }
    item(key = "card_$title") { GroupList(content = content) }
}

@Composable
private fun SwitchRow(
    title: String,
    body: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        supportingContent = { Text(body) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    ) { Text(title) }
}
