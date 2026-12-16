package com.suriya.wellness.rules

import androidx.annotation.StringRes
import com.suriya.wellness.R
import com.suriya.wellness.data.model.SurfaceMode

/** The short-form surfaces the bundled rules cover, with the spec's default modes. */
data class Surface(
    val ruleId: String,
    @StringRes val label: Int,
    val packageName: String,
    val defaultMode: SurfaceMode,
)

object DefaultSurfaces {
    val all = listOf(
        Surface("yt_shorts", R.string.surface_yt_shorts, "com.google.android.youtube", SurfaceMode.BLOCK),
        Surface("ig_reels", R.string.surface_ig_reels, "com.instagram.android", SurfaceMode.BLOCK),
        Surface("fb_reels", R.string.surface_fb_reels, "com.facebook.katana", SurfaceMode.BLOCK),
        Surface("snap_spotlight", R.string.surface_snap_spotlight, "com.snapchat.android", SurfaceMode.OFF),
    )
}
