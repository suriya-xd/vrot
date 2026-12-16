package com.suriya.wellness.permissions

/** Which special permissions the app has right now. Pure data so the gating logic is testable. */
data class PermissionStatus(
    val usageAccess: Boolean = false,
    val accessibility: Boolean = false,
    val notifications: Boolean = false,
    val exactAlarms: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val overlay: Boolean = false,
) {
    fun isGranted(kind: PermissionKind): Boolean = when (kind) {
        PermissionKind.USAGE_ACCESS -> usageAccess
        PermissionKind.ACCESSIBILITY -> accessibility
        PermissionKind.NOTIFICATIONS -> notifications
        PermissionKind.EXACT_ALARMS -> exactAlarms
        PermissionKind.BATTERY -> batteryUnrestricted
        PermissionKind.OVERLAY -> overlay
    }

    val missingRequired: List<PermissionKind>
        get() = PermissionKind.entries.filter { it.required && !isGranted(it) }

    val allRequiredGranted: Boolean get() = missingRequired.isEmpty()
}

enum class PermissionKind(val required: Boolean) {
    USAGE_ACCESS(true),
    ACCESSIBILITY(true),
    NOTIFICATIONS(true),
    EXACT_ALARMS(true),
    BATTERY(false),
    OVERLAY(false),
}

/**
 * True if [enabledServices] (the colon-separated `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`
 * value) contains our service. Entries may use the short `pkg/.Cls` or full `pkg/pkg.Cls` form.
 */
fun isAccessibilityServiceEnabled(enabledServices: String?, packageName: String, className: String): Boolean {
    if (enabledServices.isNullOrBlank()) return false
    return enabledServices.split(':').any { entry ->
        val parts = entry.trim().split('/')
        if (parts.size != 2) return@any false
        val (pkg, cls) = parts
        val fullCls = if (cls.startsWith('.')) pkg + cls else cls
        pkg.equals(packageName, ignoreCase = true) && fullCls.equals(className, ignoreCase = true)
    }
}
