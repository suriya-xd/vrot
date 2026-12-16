package com.suriya.wellness.ui.permissions

import android.Manifest
import android.content.ActivityNotFoundException
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.suriya.wellness.R
import com.suriya.wellness.permissions.PermissionIntents
import com.suriya.wellness.permissions.PermissionKind

@get:StringRes
val PermissionKind.titleRes: Int
    get() = when (this) {
        PermissionKind.USAGE_ACCESS -> R.string.perm_usage_title
        PermissionKind.ACCESSIBILITY -> R.string.perm_accessibility_title
        PermissionKind.NOTIFICATIONS -> R.string.perm_notifications_title
        PermissionKind.EXACT_ALARMS -> R.string.perm_exact_alarms_title
        PermissionKind.BATTERY -> R.string.perm_battery_title
    }

@get:StringRes
val PermissionKind.bodyRes: Int
    get() = when (this) {
        PermissionKind.USAGE_ACCESS -> R.string.perm_usage_body
        PermissionKind.ACCESSIBILITY -> R.string.perm_accessibility_body
        PermissionKind.NOTIFICATIONS -> R.string.perm_notifications_body
        PermissionKind.EXACT_ALARMS -> R.string.perm_exact_alarms_body
        PermissionKind.BATTERY -> R.string.perm_battery_body
    }

/**
 * Returns a function that asks for a permission: the runtime dialog for notifications on API 33+
 * (falling back to the settings page once it has been denied), otherwise the system settings screen.
 * Status is re-read in MainActivity.onResume, so no result callback is needed.
 */
@Composable
fun rememberPermissionRequester(): (PermissionKind) -> Unit {
    val context = LocalContext.current
    var notificationsDenied by rememberSaveable { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (!granted) notificationsDenied = true }

    return remember(context, notificationsDenied) {
        { kind ->
            if (kind == PermissionKind.NOTIFICATIONS &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !notificationsDenied
            ) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                try {
                    context.startActivity(PermissionIntents.forKind(context, kind))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(PermissionIntents.appInfo(context))
                }
            }
        }
    }
}

@Composable
fun GrantedChip(modifier: Modifier = Modifier) {
    AssistChip(
        onClick = {},
        label = { Text(stringResource(R.string.perm_granted)) },
        leadingIcon = {
            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier)
        },
        colors = AssistChipDefaults.assistChipColors(
            labelColor = MaterialTheme.colorScheme.primary,
            leadingIconContentColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = modifier,
    )
}

/** One permission with its live status: a check, or a button that opens the grant screen. */
@Composable
fun PermissionRow(
    kind: PermissionKind,
    granted: Boolean,
    onRequest: (PermissionKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val requirement = stringResource(if (kind.required) R.string.perm_required else R.string.perm_optional)
    ListItem(
        modifier = modifier,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        overlineContent = if (granted) null else ({ Text(requirement) }),
        supportingContent = { Text(stringResource(kind.bodyRes)) },
        trailingContent = {
            if (granted) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = stringResource(R.string.perm_granted),
                    tint = MaterialTheme.colorScheme.primary,
                )
            } else {
                FilledTonalButton(onClick = { onRequest(kind) }) { Text(stringResource(R.string.perm_allow)) }
            }
        },
    ) { Text(stringResource(kind.titleRes)) }
}
