package com.suriya.wellness.ui.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.rules.RuleEntry
import com.suriya.wellness.ui.components.DetailScaffold

@Composable
fun RuleEditScreen(onBack: () -> Unit, viewModel: RuleEditorViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val title = if (viewModel.ruleId.isEmpty()) stringResource(R.string.rules_new) else viewModel.ruleId
    DetailScaffold(title = title, onBack = onBack) {
        val current = state ?: return@DetailScaffold
        item(key = "help") {
            Text(stringResource(R.string.rules_edit_help), style = MaterialTheme.typography.bodyMedium)
        }
        item(key = "editor") {
            OutlinedTextField(
                value = current.text,
                onValueChange = viewModel::edit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                label = { Text(stringResource(R.string.rules_json)) },
                isError = current.errors.isNotEmpty(),
                supportingText = if (current.errors.isEmpty()) null else {
                    { Column { current.errors.forEach { Text(it) } } }
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                ),
            )
        }
        item(key = "enabled") {
            ListItem(
                modifier = Modifier.toggleable(value = current.enabled, role = Role.Switch, onValueChange = viewModel::setEnabled),
                supportingContent = { Text(stringResource(R.string.rules_enabled_body)) },
                trailingContent = { Switch(checked = current.enabled, onCheckedChange = null) },
            ) { Text(stringResource(R.string.rules_enabled)) }
        }
        item(key = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.save(onBack) }) { Text(stringResource(R.string.action_save)) }
                when (current.origin) {
                    RuleEntry.Origin.EDITED -> OutlinedButton(onClick = { viewModel.reset(onBack) }) {
                        Text(stringResource(R.string.rules_restore))
                    }
                    RuleEntry.Origin.USER -> OutlinedButton(onClick = { viewModel.reset(onBack) }) {
                        Text(stringResource(R.string.rules_delete))
                    }
                    RuleEntry.Origin.BUNDLED, null -> Unit
                }
            }
        }
    }
}
