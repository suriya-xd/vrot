package com.suriya.wellness.rules

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The rule file format (assets/shortform_rules.json, and the in-app editor). */
@Serializable
data class RuleFile(
    val version: Int = 1,
    val rules: List<ShortformRule>,
)

/**
 * One short-form surface. It matches when the event's package is [packageName] and any matcher
 * is found in the active window's node tree (spec F1: Detection rules).
 */
@Serializable
data class ShortformRule(
    val id: String,
    val label: String,
    @SerialName("package") val packageName: String,
    val matchers: List<Matcher>,
    val advanceSignal: AdvanceSignal? = null,
    val note: String? = null,
) {
    val isWholeApp: Boolean get() = matchers.any { it.type == MatcherType.PACKAGE_ONLY }
}

@Serializable
data class Matcher(
    val type: MatcherType,
    val value: String = "",
)

@Serializable
enum class MatcherType {
    /** Exact `viewIdResourceName`. Preferred: it doesn't change with the phone's language. */
    @SerialName("viewId") VIEW_ID,

    /** Case-insensitive "contains" on contentDescription. Fallback only: it is localised. */
    @SerialName("contentDesc") CONTENT_DESC,

    /** Exact className. */
    @SerialName("className") CLASS_NAME,

    /** Opening the app at all counts as entering short-form. */
    @SerialName("packageOnly") PACKAGE_ONLY,
}

/** How F3 detects moving to the next video (used from M5). */
@Serializable
data class AdvanceSignal(
    val type: String,
    val viewId: String,
)
