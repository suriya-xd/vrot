package com.suriya.wellness.engine

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.R
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.ui.components.HoldToConfirmButton
import com.suriya.wellness.ui.format.shortTime
import com.suriya.wellness.ui.theme.VrotTheme
import com.suriya.wellness.ui.theme.isDark
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import java.time.ZoneId
import javax.inject.Inject

/**
 * Full-screen explanation shown after an exit (spec: BlockActivity). It lives in its own task,
 * out of recents, so leaving it goes home rather than into Vrot.
 */
@AndroidEntryPoint
class BlockActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        render(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render(intent)
    }

    private fun render(intent: Intent) {
        val reason = BlockReason.from(intent) ?: run {
            finish()
            return
        }
        setContent {
            val appSettings by settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val loaded = appSettings ?: return@setContent
            VrotTheme(darkTheme = loaded.theme.isDark(), dynamicColor = loaded.dynamicColor) {
                BackHandler { goHome() }
                val viewModel: BlockViewModel = hiltViewModel()
                LaunchedEffect(reason) { viewModel.load(reason) }
                val allowance by viewModel.allowance.collectAsStateWithLifecycle()
                BlockContent(
                    reason,
                    allowance = allowance,
                    onGoHome = ::goHome,
                    onPause = { viewModel.pause(reason) { reopen(reason.packageName) } },
                )
            }
        }
    }

    /** After a pause is granted, go back to the app the user was sent away from. */
    private fun reopen(packageName: String) {
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

@Composable
private fun BlockContent(reason: BlockReason, allowance: Pair<Int, Int>?, onGoHome: () -> Unit, onPause: () -> Unit) {
    val (icon, headline, body) = when (reason.kind) {
        BlockReason.Kind.SHORTFORM -> Triple(
            Icons.Outlined.Block,
            stringResource(R.string.block_shortform_title, reason.label),
            stringResource(R.string.block_shortform_body),
        )
        BlockReason.Kind.TIME_UP -> Triple(
            Icons.Outlined.Timer,
            stringResource(R.string.block_time_up_title, reason.label),
            stringResource(R.string.block_time_up_body),
        )
        BlockReason.Kind.LOCKED -> Triple(
            Icons.Outlined.Lock,
            stringResource(R.string.block_locked_title, reason.label),
            stringResource(R.string.block_locked_body),
        )
        BlockReason.Kind.TEST -> Triple(
            Icons.Outlined.CheckCircle,
            stringResource(R.string.block_test_title),
            stringResource(R.string.block_test_body, reason.label),
        )
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(96.dp), tint = MaterialTheme.colorScheme.primary)
        Text(headline, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        reason.untilWall?.let { until -> LockCountdown(until) }
        Button(onClick = onGoHome, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Text(stringResource(R.string.block_go_home))
        }
        // Spec F1 step 5: optional pause, only shown when the owner allowed some for this surface.
        if (allowance != null && allowance.second > 0) {
            val (left, _) = allowance
            HoldToConfirmButton(
                text = if (left > 0) pluralStringResource(R.plurals.block_pause, left, left) else stringResource(R.string.block_pause_none),
                holdingText = stringResource(R.string.block_pause_holding),
                enabled = left > 0,
                onConfirm = onPause,
            )
        }
    }
}

/** "Opens again at 21:40" with a live mm:ss countdown. */
@Composable
private fun LockCountdown(untilWall: Long) {
    val remaining by produceState(untilWall - System.currentTimeMillis(), untilWall) {
        while (value > 0) {
            delay(1_000)
            value = untilWall - System.currentTimeMillis()
        }
    }
    Text(
        stringResource(R.string.block_opens_at, untilWall.shortTime(ZoneId.systemDefault())),
        style = MaterialTheme.typography.titleMedium,
    )
    val totalSeconds = (remaining.coerceAtLeast(0) / 1000)
    Text(
        stringResource(R.string.block_countdown, totalSeconds / 3600, (totalSeconds / 60) % 60, totalSeconds % 60),
        style = MaterialTheme.typography.displaySmall,
    )
}
