package com.suriya.wellness.data.usage

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Labels, icons and the packages screen time leaves out (spec F0: this app, launchers, system UI). */
@Singleton
class AppInfoProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val pm = context.packageManager
    private val labels = ConcurrentHashMap<String, String>()
    private val icons = LruCache<String, ImageBitmap>(64)

    fun label(packageName: String): String = labels.getOrPut(packageName) {
        try {
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName // Uninstalled since: history keeps the package name.
        }
    }

    fun isInstalled(packageName: String): Boolean = try {
        pm.getApplicationInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Call off the main thread. */
    fun icon(packageName: String, sizePx: Int): ImageBitmap? {
        icons.get(packageName)?.let { return it }
        return try {
            pm.getApplicationIcon(packageName).toBitmap(sizePx, sizePx).asImageBitmap().also { icons.put(packageName, it) }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    fun excludedPackages(): Set<String> = buildSet {
        add(context.packageName)
        add(SYSTEM_UI)
        addAll(launchers())
    }

    /**
     * Apps that are never timed (spec: Edge cases): Vrot, launchers, Settings, the phone app and
     * emergency apps, so a lock can't keep the owner from a call or from turning Vrot off.
     */
    fun neverTimed(): Set<String> = buildSet {
        addAll(excludedPackages())
        addAll(listOf("com.android.settings", "com.android.phone", "com.android.emergency", "com.google.android.apps.safetyhub", "com.android.server.telecom"))
        context.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage?.let(::add)
    }

    /** Every app with a launcher icon. */
    fun launchable(): List<String> {
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return pm.queryIntentActivities(main, 0).map { it.activityInfo.packageName }.distinct()
    }

    fun launchers(): List<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION") // The flags overload needs API 33; this one works everywhere.
        return pm.queryIntentActivities(home, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
    }
}
