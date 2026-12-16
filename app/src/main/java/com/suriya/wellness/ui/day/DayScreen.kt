package com.suriya.wellness.ui.day

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.toRoute
import com.suriya.wellness.R
import com.suriya.wellness.core.DispatcherProvider
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.data.usage.UsageRepository
import com.suriya.wellness.ui.components.DetailScaffold
import com.suriya.wellness.ui.components.EmptyStateCard
import com.suriya.wellness.ui.format.fullDate
import com.suriya.wellness.ui.nav.DayRoute
import com.suriya.wellness.ui.today.DayUiState
import com.suriya.wellness.ui.usage.AppUsageList
import com.suriya.wellness.ui.usage.SectionTitle
import com.suriya.wellness.ui.usage.UsageHeroCard
import com.suriya.wellness.ui.usage.toRows
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class DayViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: UsageRepository,
    private val appInfo: AppInfoProvider,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    val date: LocalDate = LocalDate.parse(savedState.toRoute<DayRoute>().date)
    private val _state = MutableStateFlow<DayUiState?>(null)
    val state: StateFlow<DayUiState?> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val day = repo.day(date)
            _state.value = DayUiState(day, withContext(dispatchers.io) { day.toRows(appInfo) })
        }
    }
}

/** One past (or current) day: total and ranked apps. Opened by tapping a bar in Stats. */
@Composable
fun DayScreen(onBack: () -> Unit, onOpenApp: (String, LocalDate) -> Unit, viewModel: DayViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }

    DetailScaffold(title = viewModel.date.fullDate(), onBack = onBack) {
        val current = state ?: return@DetailScaffold
        item(key = "hero") {
            UsageHeroCard(
                caption = stringResource(R.string.day_caption),
                totalMs = current.day.totalMs,
                secondary = current.day.unlocks?.let { n -> { Text(pluralStringResource(R.plurals.unlocks, n, n)) } },
            )
        }
        if (current.rows.isEmpty()) {
            item(key = "empty") {
                EmptyStateCard(
                    icon = Icons.Outlined.HourglassEmpty,
                    title = stringResource(R.string.day_empty_title),
                    body = stringResource(R.string.day_empty_body),
                )
            }
        } else {
            item(key = "apps_title") { SectionTitle(stringResource(R.string.section_apps)) }
            item(key = "apps") { AppUsageList(current.rows, onClick = { onOpenApp(it.packageName, viewModel.date) }) }
        }
    }
}
