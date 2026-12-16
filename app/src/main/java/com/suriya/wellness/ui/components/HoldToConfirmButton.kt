package com.suriya.wellness.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * An outlined button that only fires after being held for [holdMillis] (spec F1: bypass is
 * gated behind a 10-second hold). Letting go early resets it. With TalkBack, double-tap and hold.
 */
@Composable
fun HoldToConfirmButton(
    text: String,
    holdingText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    holdMillis: Int = 10_000,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val holding = progress.value > 0f
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .border(1.dp, if (enabled) colors.outline else colors.outline.copy(alpha = 0.38f), CircleShape)
            .semantics {
                role = Role.Button
                if (holding) stateDescription = holdingText
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        val run = scope.launch {
                            progress.animateTo(1f, tween(holdMillis, easing = LinearEasing))
                            onConfirm()
                        }
                        tryAwaitRelease()
                        if (progress.value < 1f) {
                            run.cancel()
                            scope.launch { progress.snapTo(0f) }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (holding) {
            LinearProgressIndicator(
                progress = { progress.value },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )
        }
        Text(
            if (holding) holdingText else text,
            color = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = if (holding) 18.dp else 12.dp),
        )
    }
}
