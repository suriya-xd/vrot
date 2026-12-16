package com.suriya.wellness.ui.rules

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.suriya.wellness.rules.Matcher
import com.suriya.wellness.rules.MatcherType
import com.suriya.wellness.rules.RuleEntry
import com.suriya.wellness.rules.RuleParser
import com.suriya.wellness.rules.RuleRepository
import com.suriya.wellness.rules.ShortformRule
import com.suriya.wellness.ui.nav.RuleEditRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RuleListViewModel @Inject constructor(repo: RuleRepository) : ViewModel() {
    val entries: StateFlow<List<RuleEntry>?> = repo.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@HiltViewModel
class RuleEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: RuleRepository,
) : ViewModel() {
    /** Empty for a new rule. */
    val ruleId: String = savedState.toRoute<RuleEditRoute>().ruleId

    data class State(
        val text: String,
        val errors: List<String> = emptyList(),
        val origin: RuleEntry.Origin? = null,
        val enabled: Boolean = true,
    )

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val entry = repo.entries.first().firstOrNull { it.rule.id == ruleId }
            _state.value = if (entry == null) {
                State(RuleParser.encodeRule(TEMPLATE))
            } else {
                State(RuleParser.encodeRule(entry.rule), origin = entry.origin, enabled = entry.enabled)
            }
        }
    }

    fun edit(text: String) {
        _state.value = _state.value?.copy(text = text, errors = emptyList())
    }

    /** Validates and stores the rule; [onSaved] runs only when it was valid. */
    fun save(onSaved: () -> Unit) {
        val current = _state.value ?: return
        when (val result = RuleParser.parseRule(current.text)) {
            is RuleParser.RuleResult.Invalid -> _state.value = current.copy(errors = result.errors)
            is RuleParser.RuleResult.Ok -> viewModelScope.launch {
                repo.save(result.rule, current.enabled)
                onSaved()
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        _state.value = _state.value?.copy(enabled = enabled)
    }

    /** Back to the shipped rule (bundled) or deleted (owner's own rule). */
    fun reset(onDone: () -> Unit) {
        viewModelScope.launch {
            repo.reset(ruleId)
            onDone()
        }
    }

    private companion object {
        val TEMPLATE = ShortformRule(
            id = "new_rule",
            label = "New surface",
            packageName = "com.example.app",
            matchers = listOf(Matcher(MatcherType.VIEW_ID, "com.example.app:id/feed_pager")),
        )
    }
}
