package com.suriya.wellness.engine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.data.shortform.BypassStore
import com.suriya.wellness.data.shortform.ShortformRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BlockViewModel @Inject constructor(
    private val shortform: ShortformRepository,
    private val bypass: BypassStore,
) : ViewModel() {
    /** Pauses left today and the daily limit; null until loaded or when the reason has no surface. */
    private val _allowance = MutableStateFlow<Pair<Int, Int>?>(null)
    val allowance: StateFlow<Pair<Int, Int>?> = _allowance.asStateFlow()

    fun load(reason: BlockReason) {
        val ruleId = reason.ruleId ?: return
        if (reason.kind != BlockReason.Kind.SHORTFORM) return
        viewModelScope.launch { _allowance.value = shortform.bypassAllowance(ruleId) }
    }

    /** Uses one pause and starts it; [onPaused] runs only if one was left. */
    fun pause(reason: BlockReason, onPaused: () -> Unit) {
        val ruleId = reason.ruleId ?: return
        viewModelScope.launch {
            if (shortform.useBypass(ruleId)) {
                bypass.pause(ruleId)
                onPaused()
            } else {
                _allowance.value = shortform.bypassAllowance(ruleId)
            }
        }
    }
}
