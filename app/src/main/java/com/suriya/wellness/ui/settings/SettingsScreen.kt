package com.suriya.wellness.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.BuildConfig
import com.suriya.wellness.R
import com.suriya.wellness.data.model.ThemeMode
import com.suriya.wellness.permissions.PermissionKind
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
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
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
        LazyColumn(contentPadding = padding) {
            section(R.string.settings_section_appearance)
            item {
                ListItem(
                    supportingContent = {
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
                ) { Text(stringResource(R.string.settings_theme)) }
            }
            item {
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

            section(R.string.settings_section_protection)
            item {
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
            item {
                SwitchRow(
                    title = stringResource(R.string.settings_overlay_chip),
                    body = stringResource(R.string.settings_overlay_chip_body),
                    checked = settings.overlayChipEnabled,
                    onChange = viewModel::setOverlayChip,
                )
            }
            item {
                SwitchRow(
                    title = stringResource(R.string.settings_overlay_near_end),
                    body = stringResource(R.string.settings_overlay_near_end_body),
                    checked = settings.overlayOnlyNearEnd,
                    enabled = settings.overlayChipEnabled,
                    onChange = viewModel::setOverlayOnlyNearEnd,
                )
            }

            section(R.string.settings_section_permissions)
            items(PermissionKind.entries, key = { it.name }) { kind ->
                PermissionRow(kind, status.isGranted(kind), request)
            }

            if (settings.inspectorUnlocked) {
                section(R.string.settings_section_developer)
                item {
                    ListItem(
                        modifier = Modifier.clickable(onClick = onOpenInspector),
                        supportingContent = { Text(stringResource(R.string.settings_inspector_body)) },
                    ) { Text(stringResource(R.string.inspector_title)) }
                }
                item {
                    ListItem(
                        modifier = Modifier.clickable(onClick = onOpenRules),
                        supportingContent = { Text(stringResource(R.string.settings_rules_body)) },
                    ) { Text(stringResource(R.string.rules_title)) }
                }
            }

            section(R.string.settings_section_about)
            item {
                ListItem(
                    modifier = Modifier.clickable {
                        if (settings.inspectorUnlocked) {
                            scope.launch { snackbar.showSnackbar(alreadyMsg) }
                        } else if (++versionTaps >= TAPS_TO_UNLOCK) {
                            viewModel.unlockInspector()
                            scope.launch { snackbar.showSnackbar(unlockedMsg) }
                        }
                    },
                    supportingContent = { Text(BuildConfig.VERSION_NAME) },
                ) { Text(stringResource(R.string.settings_version)) }
            }
        }
    }
}

private fun LazyListScope.section(title: Int) {
    item(key = "section_$title") {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
        )
    }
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
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        supportingContent = { Text(body) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    ) { Text(title) }
}
