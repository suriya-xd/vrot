package com.suriya.wellness.ui.usage

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.suriya.wellness.data.usage.AppInfoProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Provided by MainActivity so any list row can draw app icons. */
val LocalAppInfo = staticCompositionLocalOf<AppInfoProvider?> { null }

/** Decorative: the row next to it already names the app. */
@Composable
fun AppIcon(packageName: String, size: Dp = 40.dp) {
    val info = LocalAppInfo.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap by produceState<ImageBitmap?>(null, packageName, px) {
        value = withContext(Dispatchers.IO) { info?.icon(packageName, px) }
    }
    val icon = bitmap
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape))
    }
}
