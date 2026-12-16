package com.suriya.wellness.data.shortform

import com.suriya.wellness.data.db.ShortformSurfaceSettingEntity
import com.suriya.wellness.data.model.SurfaceMode
import com.suriya.wellness.rules.DefaultSurfaces
import com.suriya.wellness.rules.ShortformRule
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A surface's effective settings. */
data class SurfaceSetting(val mode: SurfaceMode)

object SurfaceModes {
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

    fun current(row: ShortformSurfaceSettingEntity) = SurfaceSetting(row.mode)

    fun default(ruleId: String) =
        SurfaceSetting(DefaultSurfaces.all.firstOrNull { it.ruleId == ruleId }?.defaultMode ?: SurfaceMode.OFF)

    private val json = Json { ignoreUnknownKeys = true }

    /** The waiting edit, unless it changes nothing (older builds also queued pause limits here). */
    fun pending(row: ShortformSurfaceSettingEntity?): PendingSurface? =
        row?.pendingJson?.let { runCatching { json.decodeFromString(PendingSurface.serializer(), it) }.getOrNull() }
            ?.takeIf { it.mode != row.mode }

    fun encode(pending: PendingSurface?): String? = pending?.let { json.encodeToString(PendingSurface.serializer(), it) }
}

/** A loosening surface edit waiting for [effectiveFrom] (`yyyy-MM-dd`) under strict mode. */
@Serializable
data class PendingSurface(val mode: SurfaceMode, val effectiveFrom: String) {
    val setting get() = SurfaceSetting(mode)
}
