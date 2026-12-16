package com.suriya.wellness.ui.inspector

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.engine.CapturedNode
import com.suriya.wellness.engine.InspectorSession.Phase
import com.suriya.wellness.ui.components.DetailScaffold
import com.suriya.wellness.ui.format.shortTime
import com.suriya.wellness.ui.usage.SectionTitle
import java.time.ZoneId

/** Hidden developer screen (spec F1: Rule Inspector) for finding the view IDs rules need. */
@Composable
fun RuleInspectorScreen(onBack: () -> Unit, viewModel: RuleInspectorViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val connected by viewModel.connected.collectAsStateWithLifecycle()
    val foreground by viewModel.foreground.collectAsStateWithLifecycle()
    val detection by viewModel.lastDetection.collectAsStateWithLifecycle()
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val context = LocalContext.current

    DetailScaffold(title = stringResource(R.string.inspector_title), onBack = onBack) {
        item(key = "status") {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(if (connected) R.string.inspector_service_on else R.string.inspector_service_off),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(stringResource(R.string.inspector_foreground, foreground ?: stringResource(R.string.inspector_none)))
                    val last = detection
                    Text(
                        if (last == null) {
                            stringResource(R.string.inspector_no_detection)
                        } else {
                            stringResource(
                                if (last.entered) R.string.inspector_detected_entered else R.string.inspector_detected_exited,
                                last.label, last.ruleId, last.atWall.shortTime(ZoneId.systemDefault()),
                            )
                        },
                    )
                }
            }
        }
        item(key = "record") {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.inspector_record_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.inspector_record_body), style = MaterialTheme.typography.bodyMedium)
                    when (state.phase) {
                        Phase.COUNTDOWN -> Text(stringResource(R.string.inspector_countdown, state.secondsLeft), style = MaterialTheme.typography.titleLarge)
                        Phase.RECORDING -> Text(stringResource(R.string.inspector_recording, state.secondsLeft), style = MaterialTheme.typography.titleLarge)
                        Phase.DONE -> Text(pluralStringResource(R.plurals.inspector_done, state.captured.size, state.captured.size))
                        Phase.IDLE -> Unit
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.phase == Phase.COUNTDOWN || state.phase == Phase.RECORDING) {
                            OutlinedButton(onClick = viewModel::cancel) { Text(stringResource(R.string.inspector_cancel)) }
                        } else {
                            Button(onClick = viewModel::start, enabled = connected) { Text(stringResource(R.string.inspector_start)) }
                        }
                        if (state.captured.isNotEmpty()) {
                            FilledTonalButton(onClick = { copy(context, dump(state.captured)) }) {
                                Text(stringResource(R.string.inspector_copy_all))
                            }
                        }
                    }
                }
            }
        }
        item(key = "test") {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.inspector_test_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.inspector_test_body), style = MaterialTheme.typography.bodyMedium)
                    if (state.testExitSecondsLeft > 0) {
                        Text(stringResource(R.string.inspector_countdown, state.testExitSecondsLeft), style = MaterialTheme.typography.titleLarge)
                    } else {
                        Button(onClick = viewModel::testExit, enabled = connected) { Text(stringResource(R.string.inspector_test_action)) }
                    }
                }
            }
        }
        if (state.captured.isNotEmpty()) {
            item(key = "captured_title") { SectionTitle(stringResource(R.string.inspector_captured)) }
            items(state.captured, key = { "${it.packageName}|${it.viewId}|${it.className}|${it.contentDescription}" }) { node ->
                ListItem(
                    modifier = Modifier.clickable { copy(context, node.viewId ?: node.contentDescription.orEmpty()) },
                    overlineContent = { Text(node.packageName) },
                    supportingContent = {
                        Text(listOfNotNull(node.className, node.contentDescription?.let { "\"$it\"" }).joinToString("  "))
                    },
                ) {
                    Text(node.viewId ?: stringResource(R.string.inspector_no_id), fontFamily = FontFamily.Monospace)
                }
            }
        }
        item(key = "rules_title") { SectionTitle(stringResource(R.string.inspector_rules)) }
        item(key = "rules") {
            OutlinedCard(Modifier.fillMaxWidth()) {
                rules.forEach { rule ->
                    ListItem(
                        overlineContent = { Text(rule.packageName) },
                        supportingContent = {
                            Text(
                                rule.matchers.joinToString("\n") { "${it.type}: ${it.value}" },
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                    ) { Text("${rule.label} (${rule.id})") }
                }
            }
        }
    }
}

private fun dump(nodes: List<CapturedNode>): String = nodes.joinToString("\n") { n ->
    listOf(n.packageName, n.viewId.orEmpty(), n.className.orEmpty(), n.contentDescription.orEmpty()).joinToString("\t")
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Vrot inspector", text))
    Toast.makeText(context, R.string.inspector_copied, Toast.LENGTH_SHORT).show()
}
