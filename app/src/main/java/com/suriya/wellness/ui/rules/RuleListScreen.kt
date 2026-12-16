package com.suriya.wellness.ui.rules

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.rules.RuleEntry
import com.suriya.wellness.ui.components.DetailScaffold

@Composable
fun RuleListScreen(onBack: () -> Unit, onEdit: (String) -> Unit, viewModel: RuleListViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    DetailScaffold(title = stringResource(R.string.rules_title), onBack = onBack) {
        item(key = "body") { Text(stringResource(R.string.rules_body)) }
        item(key = "add") {
            FilledTonalButton(onClick = { onEdit("") }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text(stringResource(R.string.rules_add))
            }
        }
        val list = entries ?: return@DetailScaffold
        item(key = "list") {
            OutlinedCard(Modifier.fillMaxWidth()) {
                list.forEach { entry ->
                    val origin = stringResource(
                        when (entry.origin) {
                            RuleEntry.Origin.BUNDLED -> R.string.rules_origin_bundled
                            RuleEntry.Origin.EDITED -> R.string.rules_origin_edited
                            RuleEntry.Origin.USER -> R.string.rules_origin_user
                        },
                    )
                    val status = if (entry.enabled) origin else stringResource(R.string.rules_disabled, origin)
                    ListItem(
                        modifier = Modifier.clickable { onEdit(entry.rule.id) },
                        overlineContent = { Text(entry.rule.packageName) },
                        supportingContent = { Text(status) },
                    ) { Text(entry.rule.label) }
                }
            }
        }
    }
}
