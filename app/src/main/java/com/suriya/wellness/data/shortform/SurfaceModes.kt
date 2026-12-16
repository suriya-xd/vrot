package com.suriya.wellness.data.shortform

import com.suriya.wellness.data.db.ShortformSurfaceSettingEntity
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.rules.DefaultSurfaces
import com.suriya.wellness.rules.ShortformRule
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A surface's effective settings. */
data class SurfaceSetting(val mode: SurfaceMode, val dailyBypassLimit: Int)

object SurfaceModes {
    const val MAX_BYPASSES_PER_DAY = 5

    /**
     * Effective setting for every rule: the stored row, else the spec default for the bundled
     * surfaces, else Off (rules the owner adds start off until a mode is chosen).
     */
    fun resolve(rules: List<ShortformRule>, rows: List<ShortformSurfaceSettingEntity>): Map<String, SurfaceSetting> {
        val stored = rows.associateBy { it.ruleId }
        return rules.associate { rule ->
            val row = stored[rule.id]
            rule.id to (row?.let(::current) ?: default(rule.id))
        }
    }

    fun current(row: ShortformSurfaceSettingEntity) =
        SurfaceSetting(row.mode, row.dailyBypassLimit.coerceIn(0, MAX_BYPASSES_PER_DAY))

    fun default(ruleId: String) =
        SurfaceSetting(DefaultSurfaces.all.firstOrNull { it.ruleId == ruleId }?.defaultMode ?: SurfaceMode.OFF, 0)

    private val json = Json { ignoreUnknownKeys = true }

    fun pending(row: ShortformSurfaceSettingEntity?): PendingSurface? =
        row?.pendingJson?.let { runCatching { json.decodeFromString(PendingSurface.serializer(), it) }.getOrNull() }

    fun encode(pending: PendingSurface?): String? = pending?.let { json.encodeToString(PendingSurface.serializer(), it) }
}

/** A loosening surface edit waiting for [effectiveFrom] (`yyyy-MM-dd`) under strict mode. */
@Serializable
data class PendingSurface(val mode: SurfaceMode, val dailyBypassLimit: Int, val effectiveFrom: String) {
    val setting get() = SurfaceSetting(mode, dailyBypassLimit)
}
