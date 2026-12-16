package com.suriya.wellness.rules

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Parses and validates rule JSON. Used for the bundled file and for rules the owner edits. */
object RuleParser {
    val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = false
    }

    sealed interface Result {
        data class Ok(val file: RuleFile) : Result
        data class Invalid(val errors: List<String>) : Result
    }

    fun parse(text: String): Result {
        val file = try {
            json.decodeFromString(RuleFile.serializer(), text)
        } catch (e: SerializationException) {
            return Result.Invalid(listOf(e.message ?: "Invalid JSON"))
        } catch (e: IllegalArgumentException) {
            return Result.Invalid(listOf(e.message ?: "Invalid JSON"))
        }
        val errors = validate(file.rules)
        return if (errors.isEmpty()) Result.Ok(file) else Result.Invalid(errors)
    }

    sealed interface RuleResult {
        data class Ok(val rule: ShortformRule) : RuleResult
        data class Invalid(val errors: List<String>) : RuleResult
    }

    /** One rule, as edited in the in-app rule editor. */
    fun parseRule(text: String): RuleResult {
        val rule = try {
            json.decodeFromString(ShortformRule.serializer(), text)
        } catch (e: SerializationException) {
            return RuleResult.Invalid(listOf(e.message ?: "Invalid JSON"))
        } catch (e: IllegalArgumentException) {
            return RuleResult.Invalid(listOf(e.message ?: "Invalid JSON"))
        }
        val errors = validate(listOf(rule))
        return if (errors.isEmpty()) RuleResult.Ok(rule) else RuleResult.Invalid(errors)
    }

    fun encodeRule(rule: ShortformRule): String = json.encodeToString(ShortformRule.serializer(), rule)

    fun encode(file: RuleFile): String = json.encodeToString(RuleFile.serializer(), file)

    fun validate(rules: List<ShortformRule>): List<String> = buildList {
        rules.groupBy { it.id }.filter { it.value.size > 1 }.keys.forEach { add("Duplicate rule id: $it") }
        rules.forEach { rule ->
            val where = "Rule \"${rule.id}\""
            if (rule.id.isBlank()) add("A rule has an empty id")
            if (rule.packageName.isBlank()) add("$where: package is empty")
            if (rule.matchers.isEmpty()) add("$where: needs at least one matcher")
            rule.matchers.forEach { m ->
                if (m.type != MatcherType.PACKAGE_ONLY && m.value.isBlank()) add("$where: ${m.type} matcher has no value")
            }
            if (rule.advanceSignal != null && rule.advanceSignal.viewId.isBlank()) add("$where: advanceSignal has no viewId")
        }
    }
}
