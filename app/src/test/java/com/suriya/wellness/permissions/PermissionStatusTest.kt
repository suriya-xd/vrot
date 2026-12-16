package com.suriya.wellness.permissions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PermissionStatusTest {
    private val pkg = "com.suriya.wellness"
    private val cls = "com.suriya.wellness.engine.GuardService"

    @Test
    fun `accessibility check accepts short and full component forms`() {
        assertTrue(isAccessibilityServiceEnabled("$pkg/.engine.GuardService", pkg, cls))
        assertTrue(isAccessibilityServiceEnabled("$pkg/$cls", pkg, cls))
        assertTrue(isAccessibilityServiceEnabled("com.other/.Svc:$pkg/.engine.GuardService", pkg, cls))
    }

    @Test
    fun `accessibility check rejects missing, empty and other services`() {
        assertFalse(isAccessibilityServiceEnabled(null, pkg, cls))
        assertFalse(isAccessibilityServiceEnabled("", pkg, cls))
        assertFalse(isAccessibilityServiceEnabled("com.other/.Svc", pkg, cls))
        assertFalse(isAccessibilityServiceEnabled("$pkg/.engine.OtherService", pkg, cls))
        assertFalse(isAccessibilityServiceEnabled("garbage", pkg, cls))
    }

    @Test
    fun `missing required ignores optional permissions`() {
        val status = PermissionStatus(usageAccess = true, accessibility = false, notifications = true, exactAlarms = false)
        assertEquals(listOf(PermissionKind.ACCESSIBILITY, PermissionKind.EXACT_ALARMS), status.missingRequired)
        assertFalse(status.allRequiredGranted)
    }

    @Test
    fun `all required granted without battery or overlay`() {
        val status = PermissionStatus(usageAccess = true, accessibility = true, notifications = true, exactAlarms = true)
        assertTrue(status.allRequiredGranted)
    }
}
