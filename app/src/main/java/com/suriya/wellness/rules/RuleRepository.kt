package com.suriya.wellness.rules

import android.content.Context
import android.util.Log
import com.suriya.wellness.data.db.ShortformDao
import com.suriya.wellness.data.db.ShortformRuleEntity
import com.suriya.wellness.data.model.RuleSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import javax.inject.Inject
import javax.inject.Singleton

/** Bundled rules from assets, with the owner's edits from Room layered on top (spec: RuleRepository). */
@Singleton
class RuleRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ShortformDao,
) {
    val bundled: List<ShortformRule> by lazy {
        val text = context.assets.open(ASSET).bufferedReader().use { it.readText() }
        when (val result = RuleParser.parse(text)) {
            is RuleParser.Result.Ok -> result.file.rules
            is RuleParser.Result.Invalid -> {
                Log.e(TAG, "Bundled rules are invalid: ${result.errors}")
                emptyList()
            }
        }
    }

    /** The rules in force: enabled only. */
    val rules: Flow<List<ShortformRule>> = dao.observeRules().map { RuleMerge.merge(bundled, it) }

    /** Every rule for the editor, disabled ones included. */
    val entries: Flow<List<RuleEntry>> = dao.observeRules().map { RuleMerge.entries(bundled, it) }

    /** Stores [rule] as the owner's version (replacing a bundled rule with the same id). */
    suspend fun save(rule: ShortformRule, enabled: Boolean = true) = dao.upsertRules(listOf(RuleMerge.toEntity(rule, enabled)))

    /** Drops the owner's version: a bundled rule goes back to the shipped one, a user rule is deleted. */
    suspend fun reset(ruleId: String) = dao.deleteRule(ruleId)

    private companion object {
        const val ASSET = "shortform_rules.json"
        const val TAG = "RuleRepository"
    }
}

/** A rule as the editor sees it. */
data class RuleEntry(val rule: ShortformRule, val origin: Origin, val enabled: Boolean) {
    enum class Origin {
        /** Shipped in the app, unchanged. */
        BUNDLED,

        /** Shipped, but replaced or disabled by the owner. */
        EDITED,

        /** Added by the owner. */
        USER,
    }
}

object RuleMerge {
    private val matchersSerializer = ListSerializer(Matcher.serializer())

    /** A stored row replaces the bundled rule with the same id; disabled rows remove it; new ids are added. */
    fun merge(bundled: List<ShortformRule>, overrides: List<ShortformRuleEntity>): List<ShortformRule> {
        val byId = LinkedHashMap<String, ShortformRule>()
        bundled.forEach { byId[it.id] = it }
        overrides.forEach { row ->
            if (!row.enabled) {
                byId.remove(row.ruleId)
            } else {
                toRule(row)?.let { byId[row.ruleId] = it }
            }
        }
        return byId.values.toList()
    }

    fun entries(bundled: List<ShortformRule>, overrides: List<ShortformRuleEntity>): List<RuleEntry> {
        val rows = overrides.associateBy { it.ruleId }
        val bundledIds = bundled.map { it.id }.toSet()
        val fromBundle = bundled.map { b ->
            val row = rows[b.id]
            if (row == null) RuleEntry(b, RuleEntry.Origin.BUNDLED, true)
            else RuleEntry(toRule(row) ?: b, RuleEntry.Origin.EDITED, row.enabled)
        }
        val added = overrides.filter { it.ruleId !in bundledIds }.mapNotNull { row ->
            toRule(row)?.let { RuleEntry(it, RuleEntry.Origin.USER, row.enabled) }
        }
        return fromBundle + added
    }

    fun toEntity(rule: ShortformRule, enabled: Boolean = true) = ShortformRuleEntity(
        ruleId = rule.id,
        label = rule.label,
        packageName = rule.packageName,
        matchersJson = RuleParser.json.encodeToString(matchersSerializer, rule.matchers),
        advanceSignalJson = rule.advanceSignal?.let { RuleParser.json.encodeToString(AdvanceSignal.serializer(), it) },
        source = RuleSource.USER,
        enabled = enabled,
    )

    private fun toRule(row: ShortformRuleEntity): ShortformRule? = runCatching {
        ShortformRule(
            id = row.ruleId,
            label = row.label,
            packageName = row.packageName,
            matchers = RuleParser.json.decodeFromString(matchersSerializer, row.matchersJson),
            advanceSignal = row.advanceSignalJson?.let { RuleParser.json.decodeFromString(AdvanceSignal.serializer(), it) },
        )
    }.getOrNull()
}
