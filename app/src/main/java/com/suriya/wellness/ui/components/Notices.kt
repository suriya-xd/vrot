package com.suriya.wellness.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.suriya.wellness.R
import com.suriya.wellness.permissions.PermissionKind
import com.suriya.wellness.ui.permissions.rememberPermissionRequester
import com.suriya.wellness.ui.permissions.titleRes

/** Says what doesn't work without [missing] and opens the screen that grants the first of them. */
@Composable
fun MissingPermissionsCard(missing: List<PermissionKind>, modifier: Modifier = Modifier) {
    val first = missing.firstOrNull() ?: return
    val request = rememberPermissionRequester()
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer),
    ) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Outlined.Warning, contentDescription = null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val off = PermissionKind.ACCESSIBILITY in missing
                Text(
                    stringResource(if (off) R.string.warning_protection_off else R.string.warning_permission),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    if (off) stringResource(R.string.warning_protection_off_body)
                    else stringResource(R.string.warning_permission_body, missing.map { stringResource(it.titleRes) }.joinToString()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = { request(if (off) PermissionKind.ACCESSIBILITY else first) },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.onErrorContainer, contentColor = colors.errorContainer),
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text(stringResource(R.string.warning_turn_on)) }
            }
        }
    }
}

/** Strict mode changes how both the Shorts and Apps tabs behave, so each says so and links to it. */
@Composable
fun StrictModeNote(onOpenSettings: () -> Unit) {
    GroupCard(onClick = onOpenSettings) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.strict_note_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.strict_note_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
