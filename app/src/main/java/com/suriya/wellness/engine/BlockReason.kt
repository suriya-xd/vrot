package com.suriya.wellness.engine

import android.content.Intent

/** Why an app was closed; shown on the block screen and passed to it as Intent extras. */
data class BlockReason(
    val kind: Kind,
    val packageName: String,
    /** Surface or app name, e.g. "YouTube Shorts" or "Instagram". */
    val label: String,
    val ruleId: String? = null,
    /** Wall-clock end of a lockout, for "Opens again at HH:mm". */
    val untilWall: Long? = null,
) {
    enum class Kind { SHORTFORM, WATCH_TIME_UP, TIME_UP, LOCKED, TEST }

    fun writeTo(intent: Intent): Intent = intent
        .putExtra(EXTRA_KIND, kind.name)
        .putExtra(EXTRA_PACKAGE, packageName)
        .putExtra(EXTRA_LABEL, label)
        .putExtra(EXTRA_RULE, ruleId)
        .putExtra(EXTRA_UNTIL, untilWall ?: -1L)

    companion object {
        private const val EXTRA_KIND = "block.kind"
        private const val EXTRA_PACKAGE = "block.package"
        private const val EXTRA_LABEL = "block.label"
        private const val EXTRA_RULE = "block.rule"
        private const val EXTRA_UNTIL = "block.until"

        fun from(intent: Intent): BlockReason? {
            val kind = intent.getStringExtra(EXTRA_KIND)?.let { k -> Kind.entries.firstOrNull { it.name == k } } ?: return null
            return BlockReason(
                kind = kind,
                packageName = intent.getStringExtra(EXTRA_PACKAGE).orEmpty(),
                label = intent.getStringExtra(EXTRA_LABEL).orEmpty(),
                ruleId = intent.getStringExtra(EXTRA_RULE),
                untilWall = intent.getLongExtra(EXTRA_UNTIL, -1L).takeIf { it > 0 },
            )
        }
    }
}
